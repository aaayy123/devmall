package dev.devmall.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.mapper.StockArrivalMapper;
import dev.devmall.runtime.mapper.StockRestockCatalogMapper;
import dev.devmall.runtime.mapper.StockRestockMapper;
import dev.devmall.runtime.mapper.StockRestockMapper.Balance;
import dev.devmall.runtime.mapper.StockRestockMapper.Recorded;
import dev.devmall.runtime.service.StockRestockService.Entry;
import dev.devmall.runtime.service.StorePolicy;
import dev.devmall.runtime.service.impl.StockRestockServiceImpl;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

class StockRestockServiceTest {
    private static final long CAPACITY_LIMIT = 9_000_000_000_000_000L;
    private final StorePolicy policy = mock(StorePolicy.class);
    private final StockRestockCatalogMapper catalog = mock(StockRestockCatalogMapper.class);
    private final StockRestockMapper stock = mock(StockRestockMapper.class);
    private final TransactionTemplate tx = mock(TransactionTemplate.class);
    private final Ids ids = mock(Ids.class);
    private final StockArrivalMapper arrivals = mock(StockArrivalMapper.class);
    private final StockRestockServiceImpl service = new StockRestockServiceImpl(policy, catalog, stock, tx, ids, arrivals);

    @BeforeEach void setup() {
        when(policy.requiredShop()).thenReturn(11L);
        when(catalog.managesPublishedSku(11, 21, 31)).thenReturn(true);
        when(tx.execute(any())).thenAnswer(call ->
            call.<TransactionCallback<?>>getArgument(0).doInTransaction(new SimpleTransactionStatus()));
        when(ids.next()).thenReturn(51L);
    }

    @Test void unscopedProductAndSkuNeverReachTheStockDomain() {
        assertEquals(404, assertThrows(Fault.class, () -> service.inventory(22, 0, null)).status);
        assertEquals(404, assertThrows(Fault.class, () -> service.history(21, 32, null)).status);
        assertEquals(404, assertThrows(Fault.class, () -> service.restock(41, 21, 32, "key", "nonce", 5, "补货")).status);
        verifyNoInteractions(stock, tx);
    }

    @Test void exposesOnlyBalancesOnTheCurrentCatalogPageAndKeepsMissingStockDistinct() {
        when(catalog.managesPublishedProduct(11, 21)).thenReturn(true);
        when(catalog.inventoryPage(11, 21, 30, null, 31)).thenReturn(LongStream.rangeClosed(31, 61)
            .mapToObj(id -> new StockRestockCatalogMapper.Variant(id, "规格" + id)).toList());
        when(stock.balances(LongStream.rangeClosed(31, 60).boxed().toList()))
            .thenReturn(List.of(new Balance(31, 20, 5, 4, 11)));
        var page = service.inventory(21, 30, null);
        assertEquals(30, page.variants().size());
        assertEquals("60", page.nextSku());
        assertEquals(4L, page.variants().getFirst().reservedQty());
        assertNull(page.variants().get(1).availableQty());
    }

    @Test void lowStockFillsPagesAcrossExcludedBatchesAndResumesAtLastVisibleSku() {
        var excluded = LongStream.rangeClosed(1, 100).mapToObj(id -> new Balance(id, 2, 0, 2, 0)).toList();
        var eligible = LongStream.rangeClosed(101, 131).mapToObj(id -> new Balance(id, 5, 2, 3, 0)).toList();
        when(stock.lowStockCandidates(2, 0, 100)).thenReturn(excluded);
        when(stock.lowStockCandidates(2, 100, 100)).thenReturn(eligible);
        when(stock.lowStockCandidates(2, 130, 100)).thenReturn(List.of(eligible.getLast()));
        var visible = LongStream.iterate(131, id -> id - 1).limit(31)
            .mapToObj(id -> new StockRestockCatalogMapper.LiveVariant(id, 21, "商品", "规格" + id)).toList();
        when(catalog.liveVariants(11, eligible.stream().map(Balance::sku).toList())).thenReturn(visible);
        when(catalog.liveVariants(11, List.of(131L))).thenReturn(List.of(visible.getFirst()));
        when(arrivals.waitingCounts(11, eligible.stream().map(Balance::sku).toList()))
            .thenReturn(List.of(new StockArrivalMapper.WaitingCount(101, 4)));

        var page = service.lowStock(2, 0);
        assertEquals(30, page.items().size());
        assertEquals("101", page.items().getFirst().skuId());
        assertEquals(2, page.items().getFirst().availableQty());
        assertEquals(3, page.items().getFirst().reservedQty());
        assertEquals(4, page.items().getFirst().waitingCount());
        assertEquals(0, page.items().getLast().waitingCount());
        assertEquals("130", page.nextSku());
        var last = service.lowStock(2, Long.parseLong(page.nextSku()));
        assertEquals(1, last.items().size());
        assertEquals("规格131", last.items().getFirst().spec());
        assertNull(last.nextSku());
    }

    @Test void lowStockRejectsOutOfRangeThresholdsBeforeReadingBalances() {
        assertEquals(400, assertThrows(Fault.class, () -> service.lowStock(-1, 0)).status);
        assertEquals(400, assertThrows(Fault.class, () -> service.lowStock(CAPACITY_LIMIT + 1, 0)).status);
        verifyNoInteractions(stock, catalog);
    }

    @Test void historyIsScopedAndUsesLastReturnedEntryAsCursor() {
        when(stock.history(11, 21, 31, 71L, 21)).thenReturn(LongStream.iterate(70, id -> id - 1).limit(21)
            .mapToObj(id -> new Recorded(id, 21, 31, 41, 5, "补货", new Timestamp(1234))).toList());
        var page = service.history(21, 31, 71L);
        assertEquals(new Entry("70", 5, "补货", 1234, "41"), page.entries().getFirst());
        assertEquals(20, page.entries().size());
        assertEquals("51", page.nextCursor());
    }

    @Test void claimsThenLocksAndUpdatesWithTheCapacityLimit() {
        when(stock.find(11, 41, "key")).thenReturn(Optional.empty()).thenReturn(Optional.of(recorded()));
        when(stock.record(any())).thenReturn(1);
        when(stock.lockCapacity(31)).thenReturn(Optional.of(CAPACITY_LIMIT - 5));
        when(stock.addToStock(31, 5, CAPACITY_LIMIT)).thenReturn(1);
        assertEquals(new Entry("51", 5, "补货", 1234, "41"), service.restock(41, 21, 31, "key", "nonce", 5, " 补货 "));
        var sequence = inOrder(stock, arrivals);
        sequence.verify(stock).find(11, 41, "key");
        sequence.verify(stock).record(any());
        sequence.verify(stock).lockCapacity(31);
        sequence.verify(stock).addToStock(31, 5, CAPACITY_LIMIT);
        sequence.verify(arrivals).notifyAvailable(31);
        sequence.verify(stock).find(11, 41, "key");
    }

    @Test void replayAndConcurrentWinningRequestReturnTheOriginalReceiptWithoutAnotherStockWrite() {
        when(stock.find(11, 41, "key")).thenReturn(Optional.of(recorded()));
        var receipt = new Entry("51", 5, "补货", 1234, "41");
        assertEquals(receipt, service.restock(41, 21, 31, "key", "other", 5, " 补货 "));
        when(stock.find(11, 41, "key")).thenReturn(Optional.empty()).thenReturn(Optional.of(recorded()));
        when(stock.record(any())).thenThrow(new DuplicateKeyException("race"));
        assertEquals(receipt, service.restock(41, 21, 31, "key", "nonce", 5, "补货"));
        assertEquals("STOCK_RESTOCK_CONFLICT", assertThrows(Fault.class,
            () -> service.restock(41, 21, 31, "key", "nonce", 6, "补货")).code);
        verify(stock, never()).lockCapacity(anyLong());
        verifyNoInteractions(arrivals);
        verify(stock, never()).addToStock(anyLong(), anyLong(), anyLong());
    }

    @Test void absentStockAndCapacityOverflowAreExplicitFailures() {
        when(stock.record(any())).thenReturn(1);
        assertEquals("STOCK_NOT_INITIALIZED", assertThrows(Fault.class,
            () -> service.restock(41, 21, 31, "key", "nonce", 5, "补货")).code);
        when(stock.lockCapacity(31)).thenReturn(Optional.of(CAPACITY_LIMIT - 4));
        assertEquals("STOCK_CAPACITY_LIMIT", assertThrows(Fault.class,
            () -> service.restock(41, 21, 31, "key", "nonce", 5, "补货")).code);
        verify(stock, never()).addToStock(anyLong(), anyLong(), anyLong());
    }

    private static Recorded recorded() {
        return new Recorded(51, 21, 31, 41, 5, "补货", new Timestamp(1234));
    }
}
