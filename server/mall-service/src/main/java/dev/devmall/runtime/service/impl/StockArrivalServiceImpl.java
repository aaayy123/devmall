package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.mapper.StockArrivalMapper;
import dev.devmall.runtime.mapper.StockRestockCatalogMapper;
import dev.devmall.runtime.mapper.StockRestockCatalogMapper.LiveVariant;
import dev.devmall.runtime.mapper.StockRestockMapper;
import dev.devmall.runtime.service.StockArrivalService;
import dev.devmall.runtime.service.StorePolicy;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class StockArrivalServiceImpl implements StockArrivalService {
    private static final int PAGE_SIZE = 20;
    private final StorePolicy policy;
    private final StockRestockCatalogMapper catalog;
    private final StockRestockMapper stock;
    private final StockArrivalMapper arrivals;
    private final TransactionTemplate transactions;
    private final Ids ids;

    public StockArrivalServiceImpl(StorePolicy policy, StockRestockCatalogMapper catalog, StockRestockMapper stock,
            StockArrivalMapper arrivals, @Qualifier("stockTx") TransactionTemplate transactions, Ids ids) {
        this.policy = policy;
        this.catalog = catalog;
        this.stock = stock;
        this.arrivals = arrivals;
        this.transactions = transactions;
        this.ids = ids;
    }

    private long shop() {
        if (policy.legacy()) throw Fault.missing();
        return policy.requiredShop();
    }

    private Optional<LiveVariant> live(long shop, long product, long sku) {
        return catalog.liveVariants(shop, List.of(sku)).stream()
                .filter(row -> row.product() == product && row.sku() == sku).findFirst();
    }

    private State current(long shop, long user, long sku) {
        var state = arrivals.state(shop, user, sku).orElseThrow(Fault::missing);
        return new State(state.subscribed(), state.available());
    }

    @Override
    public State state(long user, long product, long sku) {
        long shop = shop();
        live(shop, product, sku).orElseThrow(Fault::missing);
        return current(shop, user, sku);
    }

    @Override
    public State subscribe(long user, long product, long sku) {
        long shop = shop();
        var variant = live(shop, product, sku).orElseThrow(Fault::missing);
        return transactions.execute(tx -> {
            // Use the same SKU lock as replenishment and reservation release. A waiter can only
            // exist while available is zero, so the first increase consumes the whole waiting set.
            var balance = stock.lockBalance(sku).orElseThrow(Fault::missing);
            if (balance.available() > 0) return new State(false, true);
            var state = current(shop, user, sku);
            if (state.subscribed()) return state;
            var row = new StockArrivalMapper.Subscription(ids.next(), shop, product, sku, user, variant.name(), variant.spec());
            if (arrivals.subscribe(row) != 1) throw Fault.unavailable();
            return new State(true, false);
        });
    }

    @Override
    public State cancel(long user, long product, long sku, Long subscription) {
        long shop = shop();
        if (live(shop, product, sku).isEmpty()) {
            // A saved subscription can be removed even after delisting, without disclosing current stock.
            if (subscription == null) throw Fault.missing();
            arrivals.cancel(shop, user, product, sku, subscription);
            return new State(false, false);
        }
        return transactions.execute(tx -> {
            stock.lockBalance(sku).orElseThrow(Fault::missing);
            arrivals.cancel(shop, user, product, sku, subscription);
            return current(shop, user, sku);
        });
    }

    @Override
    public Page waiting(long user, Long before) {
        if (policy.legacy()) return new Page(List.of(), null);
        var rows = arrivals.waiting(policy.requiredShop(), user, before, PAGE_SIZE + 1);
        var items = rows.stream().limit(PAGE_SIZE).map(row -> new Waiting(Long.toString(row.id()),
                Long.toString(row.product()), Long.toString(row.sku()), row.name(), row.spec())).toList();
        return new Page(items, rows.size() > PAGE_SIZE ? items.getLast().id() : null);
    }
}
