package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.common.Secrets;
import dev.devmall.runtime.mapper.StockArrivalMapper;
import dev.devmall.runtime.mapper.StockArrivalMapper.WaitingCount;
import dev.devmall.runtime.mapper.StockRestockCatalogMapper;
import dev.devmall.runtime.mapper.StockRestockMapper;
import dev.devmall.runtime.mapper.StockRestockMapper.Adjustment;
import dev.devmall.runtime.mapper.StockRestockMapper.AdjustmentCommand;
import dev.devmall.runtime.mapper.StockRestockMapper.Balance;
import dev.devmall.runtime.mapper.StockRestockMapper.Command;
import dev.devmall.runtime.mapper.StockRestockMapper.Recorded;
import dev.devmall.runtime.service.StockRestockService;
import dev.devmall.runtime.service.StorePolicy;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class StockRestockServiceImpl implements StockRestockService {
    private static final int INVENTORY_PAGE_SIZE = 30;
    private static final int LOW_STOCK_BATCH_SIZE = 100;
    private static final int HISTORY_PAGE_SIZE = 20;

    private final StorePolicy policy;
    private final StockRestockCatalogMapper catalog;
    private final StockRestockMapper stock;
    private final StockArrivalMapper arrivals;
    private final TransactionTemplate transactions;
    private final Ids ids;

    public StockRestockServiceImpl(StorePolicy policy, StockRestockCatalogMapper catalog, StockRestockMapper stock,
            @Qualifier("stockTx") TransactionTemplate transactions, Ids ids, StockArrivalMapper arrivals) {
        this.policy = policy;
        this.catalog = catalog;
        this.stock = stock;
        this.arrivals = arrivals;
        this.transactions = transactions;
        this.ids = ids;
    }

    @Override
    public Inventory inventory(long product, long afterSku, Long sku) {
        long shop = policy.requiredShop();
        if (!catalog.managesPublishedProduct(shop, product)) throw Fault.missing();
        var rows = catalog.inventoryPage(shop, product, afterSku, sku, INVENTORY_PAGE_SIZE + 1);
        var page = rows.stream().limit(INVENTORY_PAGE_SIZE).toList();
        if (page.isEmpty()) return new Inventory(List.of(), null);
        var balances = stock.balances(page.stream().map(StockRestockCatalogMapper.Variant::sku).toList()).stream()
            .collect(Collectors.toMap(Balance::sku, Function.identity()));
        var variants = page.stream().map(row -> variant(row, balances.get(row.sku()))).toList();
        return new Inventory(variants, rows.size() > INVENTORY_PAGE_SIZE ? variants.getLast().id() : null);
    }

    @Override
    public LowStockPage lowStock(long threshold, long afterSku) {
        if (threshold < 0 || threshold > MAX_CAPACITY) throw Fault.bad("INVALID_INPUT");
        long shop = policy.requiredShop();
        var items = new ArrayList<LowStockItem>(INVENTORY_PAGE_SIZE);
        // Inventory and catalog use separate databases. Only a live, in-scope SKU counts toward the page.
        while (true) {
            var balances = stock.lowStockCandidates(threshold, afterSku, LOW_STOCK_BATCH_SIZE);
            if (balances.isEmpty()) break;
            var skus = balances.stream().map(Balance::sku).toList();
            var live = catalog.liveVariants(shop, skus).stream()
                .collect(Collectors.toMap(StockRestockCatalogMapper.LiveVariant::sku, Function.identity()));
            var waiting = arrivals.waitingCounts(shop, skus.stream().filter(live::containsKey).toList()).stream()
                .collect(Collectors.toMap(WaitingCount::sku, WaitingCount::count));
            for (var balance : balances) {
                var row = live.get(balance.sku());
                if (row == null) continue;
                if (items.size() == INVENTORY_PAGE_SIZE) {
                    return new LowStockPage(items, items.getLast().skuId());
                }
                items.add(new LowStockItem(Long.toString(row.product()), row.name(), Long.toString(row.sku()),
                    row.spec(), balance.available(), balance.reserved(), waiting.getOrDefault(row.sku(), 0L)));
            }
            if (balances.size() < LOW_STOCK_BATCH_SIZE) break;
            afterSku = balances.getLast().sku();
        }
        return new LowStockPage(items, null);
    }

    @Override
    public History history(long product, long sku, Long before) {
        long shop = managedShop(product, sku);
        var rows = stock.history(shop, product, sku, before, HISTORY_PAGE_SIZE + 1);
        var entries = rows.stream().limit(HISTORY_PAGE_SIZE).map(StockRestockServiceImpl::entry).toList();
        return new History(entries, rows.size() > HISTORY_PAGE_SIZE ? entries.getLast().id() : null);
    }

    @Override
    public List<Entry> exportHistory(long product, long sku) {
        long shop = managedShop(product, sku);
        return stock.history(shop, product, sku, null, EXPORT_LIMIT).stream().map(StockRestockServiceImpl::entry).toList();
    }

    @Override
    public Entry restock(long actor, long product, long sku, String key, String nonce, long quantity, String reason) {
        if (quantity < 1 || quantity > MAX_QUANTITY) throw Fault.bad("INVALID_INPUT");
        String cleanReason = normalizedReason(reason);
        long shop = managedShop(product, sku);
        try {
            return Objects.requireNonNull(transactions.execute(status -> {
                var recorded = stock.find(shop, actor, key);
                if (recorded.isPresent()) return replay(recorded.get(), product, sku, quantity, cleanReason);

                // Claim the request before locking inventory. A replay can return the latest receipt even after stock reaches capacity.
                var command = new Command(ids.next(), shop, product, sku, actor, key, Secrets.digest(nonce), quantity, cleanReason);
                try {
                    if (stock.record(command) != 1) throw Fault.unavailable();
                } catch (DuplicateKeyException collision) {
                    throw new DuplicateClaim(collision);
                }
                long capacity = stock.lockCapacity(sku).orElseThrow(() -> Fault.conflict("STOCK_NOT_INITIALIZED"));
                if (capacity > MAX_CAPACITY - quantity) throw Fault.conflict("STOCK_CAPACITY_LIMIT");
                if (stock.addToStock(sku, quantity, MAX_CAPACITY) != 1) throw Fault.unavailable();
                arrivals.notifyAvailable(sku);
                return stock.find(shop, actor, key).map(StockRestockServiceImpl::entry).orElseThrow(Fault::unavailable);
            }));
        } catch (DuplicateClaim collision) {
            // Read after rolling back the concurrent transaction's stale snapshot.
            return stock.find(shop, actor, key).map(row -> replay(row, product, sku, quantity, cleanReason))
                .orElseThrow(() -> Fault.conflict("STOCK_RESTOCK_CONFLICT"));
        }
    }

    @Override
    public AdjustmentHistory adjustmentHistory(long product, long sku, Long before) {
        long shop = managedShop(product, sku);
        var rows = stock.adjustmentHistory(shop, product, sku, before, HISTORY_PAGE_SIZE + 1);
        var entries = rows.stream().limit(HISTORY_PAGE_SIZE).map(StockRestockServiceImpl::adjustmentEntry).toList();
        return new AdjustmentHistory(entries, rows.size() > HISTORY_PAGE_SIZE ? entries.getLast().id() : null);
    }

    @Override
    public List<AdjustmentEntry> exportAdjustments(long product, long sku) {
        long shop = managedShop(product, sku);
        return stock.adjustmentHistory(shop, product, sku, null, EXPORT_LIMIT).stream()
            .map(StockRestockServiceImpl::adjustmentEntry).toList();
    }

    @Override
    public AdjustmentEntry adjust(long actor, long product, long sku, String key, String nonce, long quantity,
            long availableBefore, String reason) {
        if (quantity == 0 || quantity < -MAX_QUANTITY || quantity > MAX_QUANTITY
                || availableBefore < 0 || availableBefore > MAX_CAPACITY) throw Fault.bad("INVALID_INPUT");
        String cleanReason = normalizedReason(reason);
        long shop = managedShop(product, sku);
        try {
            return Objects.requireNonNull(transactions.execute(status -> {
                var recorded = stock.findAdjustment(shop, actor, key);
                if (recorded.isPresent()) return replayAdjustment(recorded.get(), product, sku, quantity, availableBefore, cleanReason);
                if (availableBefore + quantity < 0) throw Fault.conflict("STOCK_AVAILABLE_LIMIT");
                if (availableBefore + quantity > MAX_CAPACITY) throw Fault.conflict("STOCK_CAPACITY_LIMIT");
                var command = new AdjustmentCommand(ids.next(), shop, product, sku, actor, key, Secrets.digest(nonce),
                    quantity, availableBefore, cleanReason);
                try {
                    if (stock.recordAdjustment(command) != 1) throw Fault.unavailable();
                } catch (DuplicateKeyException collision) {
                    throw new DuplicateClaim(collision);
                }
                var balance = stock.lockBalance(sku).orElseThrow(() -> Fault.conflict("STOCK_NOT_INITIALIZED"));
                if (balance.available() != availableBefore) throw Fault.conflict("STOCK_ADJUSTMENT_STALE");
                if (balance.capacity() + quantity > MAX_CAPACITY) throw Fault.conflict("STOCK_CAPACITY_LIMIT");
                if (stock.adjustStock(sku, quantity, availableBefore) != 1) throw Fault.unavailable();
                if (quantity > 0 && availableBefore == 0) arrivals.notifyAvailable(sku);
                return stock.findAdjustment(shop, actor, key).map(StockRestockServiceImpl::adjustmentEntry)
                    .orElseThrow(Fault::unavailable);
            }));
        } catch (DuplicateClaim collision) {
            return stock.findAdjustment(shop, actor, key)
                .map(row -> replayAdjustment(row, product, sku, quantity, availableBefore, cleanReason))
                .orElseThrow(() -> Fault.conflict("STOCK_ADJUSTMENT_CONFLICT"));
        }
    }

    private long managedShop(long product, long sku) {
        long shop = policy.requiredShop();
        if (!catalog.managesPublishedSku(shop, product, sku)) throw Fault.missing();
        return shop;
    }

    private static Variant variant(StockRestockCatalogMapper.Variant row, Balance balance) {
        String id = Long.toString(row.sku());
        if (balance == null) return new Variant(id, row.spec(), null, null, null, null);
        return new Variant(id, row.spec(), balance.capacity(), balance.available(), balance.reserved(), balance.sold());
    }

    private static Entry entry(Recorded row) {
        return new Entry(Long.toString(row.id()), row.quantity(), row.reason(), row.created().getTime(), Long.toString(row.actor()));
    }

    private static Entry replay(Recorded row, long product, long sku, long quantity, String reason) {
        if (row.product() != product || row.sku() != sku || row.quantity() != quantity || !row.reason().equals(reason)) {
            throw Fault.conflict("STOCK_RESTOCK_CONFLICT");
        }
        return entry(row);
    }

    private static AdjustmentEntry adjustmentEntry(Adjustment row) {
        return new AdjustmentEntry(Long.toString(row.id()), row.quantity(), row.availableBefore(),
            row.availableBefore() + row.quantity(), row.reason(), row.created().getTime(), Long.toString(row.actor()));
    }

    private static AdjustmentEntry replayAdjustment(Adjustment row, long product, long sku, long quantity,
            long availableBefore, String reason) {
        if (row.product() != product || row.sku() != sku || row.quantity() != quantity
                || row.availableBefore() != availableBefore || !row.reason().equals(reason)) {
            throw Fault.conflict("STOCK_ADJUSTMENT_CONFLICT");
        }
        return adjustmentEntry(row);
    }

    private static String normalizedReason(String reason) {
        if (reason == null || reason.codePoints().anyMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.SURROGATE)) {
            throw Fault.bad("INVALID_INPUT");
        }
        String clean = Normalizer.normalize(reason, Normalizer.Form.NFC).strip();
        if (clean.length() < 2 || clean.length() > MAX_REASON_LENGTH || clean.codePoints().allMatch(c -> Character.isSpaceChar(c)
                || Character.isWhitespace(c) || Character.getType(c) == Character.FORMAT)) {
            throw Fault.bad("INVALID_INPUT");
        }
        return clean;
    }

    private static final class DuplicateClaim extends RuntimeException {
        private DuplicateClaim(DuplicateKeyException cause) { super(cause); }
    }
}
