package dev.devmall.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.service.OrderPickingService.Excluded;
import dev.devmall.runtime.service.OrderPickingService.Reason;
import dev.devmall.runtime.service.OrderPickingService.Summary;
import dev.devmall.runtime.service.OrderService;
import dev.devmall.runtime.service.impl.OrderPickingServiceImpl;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

class OrderPickingServiceTest {
    private final OrderService orders = mock(OrderService.class);
    private final TransactionTemplate reads = mock(TransactionTemplate.class);
    private final OrderPickingServiceImpl service = new OrderPickingServiceImpl(orders, reads);

    @BeforeEach void setup() {
        when(reads.execute(any())).thenAnswer(call ->
            call.<TransactionCallback<?>>getArgument(0).doInTransaction(new SimpleTransactionStatus()));
    }

    private static OrderService.View order(int id, int status, int phase, OrderService.Item... items) {
        return new OrderService.View(Integer.toString(id), "22", "25", status, phase, null, 100, 150, 999, List.of(items));
    }

    private static OrderService.Item item(int sku, int quantity) {
        return new OrderService.Item("10", Integer.toString(sku), "杯子", "白色", 1199, quantity);
    }

    @Test void deduplicatesOrdersAndGroupsBySkuWithoutMergingIdenticalLabels() {
        when(orders.staffOrder(1L)).thenReturn(order(1, 20, 4, item(81, 3), item(82, 2)));
        when(orders.staffOrder(2L)).thenReturn(order(2, 20, 4, item(81, 99)));
        var result = service.preview(List.of(2L, 1L, 2L));
        assertEquals(104, result.totalQuantity());
        assertEquals(1, result.duplicates());
        assertTrue(result.excluded().isEmpty());
        assertEquals(List.of(new Summary("81", "杯子", "白色", 102, 2),
            new Summary("82", "杯子", "白色", 2, 1)), result.summary());
        assertEquals("2", result.packs().getFirst().orderId());
        assertEquals(5, result.packs().getLast().quantity());
        verify(orders).staffOrder(1L);
        verify(orders).staffOrder(2L);
        verifyNoMoreInteractions(orders);
    }

    @Test void excludesNonPayableOrOutOfScopeOrdersAndRejectsMalformedPacksAsAWhole() {
        when(orders.staffOrder(1L)).thenThrow(Fault.missing());
        when(orders.staffOrder(2L)).thenReturn(order(2, 30, 4, item(81, 3)));
        when(orders.staffOrder(3L)).thenReturn(order(3, 20, 2, item(81, 3)));
        when(orders.staffOrder(4L)).thenReturn(order(4, 20, 4, item(81, 1), item(82, 100)));
        when(orders.staffOrder(5L)).thenReturn(order(5, 20, 4, item(81, 1), item(81, 1)));
        when(orders.staffOrder(6L)).thenReturn(order(6, 20, 4));
        var result = service.preview(List.of(1L, 2L, 3L, 4L, 5L, 6L));
        assertEquals(List.of(new Excluded("1", Reason.UNAVAILABLE), new Excluded("2", Reason.STATUS_CHANGED),
            new Excluded("3", Reason.STATUS_CHANGED), new Excluded("4", Reason.INVALID_ITEMS),
            new Excluded("5", Reason.INVALID_ITEMS), new Excluded("6", Reason.INVALID_ITEMS)), result.excluded());
        assertEquals(0, result.totalQuantity());
        assertTrue(result.summary().isEmpty() && result.packs().isEmpty());
    }

    @Test void neverReturnsPartialResultsOnInfrastructureErrorsOrAcceptsUnboundedReads() {
        assertEquals(400, assertThrows(Fault.class, () -> service.preview(List.of())).status);
        assertEquals(400, assertThrows(Fault.class, () -> service.preview(Collections.nCopies(21, 1L))).status);
        verifyNoInteractions(orders);
        when(orders.staffOrder(1L)).thenReturn(order(1, 20, 4, item(81, 3)));
        when(orders.staffOrder(2L)).thenThrow(Fault.unavailable());
        assertEquals(503, assertThrows(Fault.class, () -> service.preview(List.of(1L, 2L))).status);
    }
}
