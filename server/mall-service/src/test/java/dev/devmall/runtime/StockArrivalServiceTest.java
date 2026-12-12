package dev.devmall.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.mapper.StockArrivalMapper;
import dev.devmall.runtime.mapper.StockMapper;
import dev.devmall.runtime.mapper.StockRestockCatalogMapper;
import dev.devmall.runtime.mapper.StockRestockMapper;
import dev.devmall.runtime.service.StockArrivalService.State;
import dev.devmall.runtime.service.StockService;
import dev.devmall.runtime.service.StorePolicy;
import dev.devmall.runtime.service.impl.StockArrivalServiceImpl;
import dev.devmall.runtime.service.impl.StockServiceImpl;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

class StockArrivalServiceTest {
    private final StorePolicy policy = mock(StorePolicy.class);
    private final StockRestockCatalogMapper catalog = mock(StockRestockCatalogMapper.class);
    private final StockRestockMapper stock = mock(StockRestockMapper.class);
    private final StockArrivalMapper arrivals = mock(StockArrivalMapper.class);
    private final TransactionTemplate tx = mock(TransactionTemplate.class);
    private final Ids ids = mock(Ids.class);
    private final StockArrivalServiceImpl service = new StockArrivalServiceImpl(policy, catalog, stock, arrivals, tx, ids);

    @BeforeEach void setup() {
        when(policy.requiredShop()).thenReturn(11L);
        when(catalog.liveVariants(11, List.of(31L))).thenReturn(List.of(
            new StockRestockCatalogMapper.LiveVariant(31, 21, "测试商品", "标准")));
        when(tx.execute(any())).thenAnswer(call ->
            call.<TransactionCallback<?>>getArgument(0).doInTransaction(new SimpleTransactionStatus()));
    }

    @Test void wrongProductOrUnavailableSkuCannotReachInventory() {
        assertEquals(404, assertThrows(Fault.class, () -> service.subscribe(41, 22, 31)).status);
        assertEquals(404, assertThrows(Fault.class, () -> service.state(41, 21, 32)).status);
        when(policy.legacy()).thenReturn(true);
        assertEquals(404, assertThrows(Fault.class, () -> service.subscribe(41, 21, 31)).status);
        verifyNoInteractions(tx, stock, arrivals);
    }

    @Test void subscribesOnlyOnceAfterObtainingTheSkuLock() {
        var row = new StockArrivalMapper.Subscription(51, 11, 21, 31, 41, "测试商品", "标准");
        when(ids.next()).thenReturn(51L);
        when(stock.lockBalance(31)).thenReturn(Optional.of(new StockRestockMapper.Balance(31, 3, 0, 3, 0)));
        when(arrivals.state(11, 41, 31)).thenReturn(Optional.of(new StockArrivalMapper.State(false, false)))
            .thenReturn(Optional.of(new StockArrivalMapper.State(true, false)));
        when(arrivals.subscribe(row)).thenReturn(1);
        assertEquals(new State(true, false), service.subscribe(41, 21, 31));
        assertEquals(new State(true, false), service.subscribe(41, 21, 31));
        var calls = inOrder(stock, arrivals);
        calls.verify(stock).lockBalance(31);
        calls.verify(arrivals).state(11, 41, 31);
        calls.verify(arrivals).subscribe(row);
        verify(arrivals).subscribe(any());
    }

    @Test void alreadyAvailableSkuReturnsTheLatestStateWithoutCreatingAnAlert() {
        when(stock.lockBalance(31)).thenReturn(Optional.of(new StockRestockMapper.Balance(31, 3, 1, 2, 0)));
        assertEquals(new State(false, true), service.subscribe(41, 21, 31));
        verifyNoInteractions(arrivals, ids);
    }

    @Test void delistedCancellationRequiresAnOwnedRoundAndDoesNotReadItsBalance() {
        assertEquals(404, assertThrows(Fault.class, () -> service.cancel(41, 21, 32, null)).status);
        assertEquals(new State(false, false), service.cancel(41, 21, 32, 51L));
        verify(arrivals).cancel(11, 41, 21, 32, 51L);
        verifyNoInteractions(stock);
    }

    @Test void onlyAnActualReleaseTriggersNotification() {
        var inventory = mock(StockMapper.class);
        var orders = new StockServiceImpl(inventory, tx, ids, arrivals);
        var items = List.of(new StockService.Item(31, 1));
        when(inventory.lockOrder(71)).thenReturn(1, 3);
        when(inventory.lockOrder(72)).thenReturn(1);
        when(inventory.lockReservation(71, 31)).thenReturn(Optional.of(new StockMapper.Reservation(0, 1)));
        when(inventory.lockReservation(72, 31)).thenReturn(Optional.of(new StockMapper.Reservation(0, 1)));
        when(inventory.moveFromReserved(31, 1, true)).thenReturn(1);
        when(inventory.moveFromReserved(31, 1, false)).thenReturn(1);
        orders.finish(72, items, true);
        verify(arrivals, never()).notifyAvailable(31);
        orders.finish(71, items, false);
        orders.finish(71, items, false);
        verify(arrivals).notifyAvailable(31);
    }
}
