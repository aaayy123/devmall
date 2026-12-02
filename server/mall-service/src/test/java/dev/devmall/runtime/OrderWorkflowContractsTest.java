package dev.devmall.runtime;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.common.Secrets;
import dev.devmall.runtime.mapper.OrderReadMapper;
import dev.devmall.runtime.mapper.OrderWriteMapper;
import dev.devmall.runtime.service.AddressService;
import dev.devmall.runtime.service.CartCleanupService;
import dev.devmall.runtime.service.CatalogService;
import dev.devmall.runtime.service.OrderService;
import dev.devmall.runtime.service.SandboxPaymentService;
import dev.devmall.runtime.service.StockService;
import dev.devmall.runtime.service.StorePolicy;
import dev.devmall.runtime.service.impl.OrderServiceImpl;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OrderWorkflowContractsTest {
    private static final long USER=17L, ORDER=91L, ADDRESS=21L, SKU=33L;
    private static final int SHARD=3;
    private static final int READY=1, CANCELLING=3, PAID=4, CLOSED=5;
    private static final Timestamp DUE=Timestamp.valueOf("2026-01-01 12:00:00");

    private final OrderWriteMapper writes=mock(OrderWriteMapper.class);
    private final OrderReadMapper reads=mock(OrderReadMapper.class);
    private final TransactionTemplate transactions=mock(TransactionTemplate.class);
    private final AddressService addresses=mock(AddressService.class);
    private final CatalogService catalog=mock(CatalogService.class);
    private final StockService stock=mock(StockService.class);
    private final SandboxPaymentService payments=mock(SandboxPaymentService.class);
    private final CartCleanupService cleanup=mock(CartCleanupService.class);
    private final OrderService service=new OrderServiceImpl(writes,transactions,reads,mock(Ids.class),
        addresses,catalog,stock,payments,cleanup,mock(StorePolicy.class));

    private static OrderService.Key key(String body) {
        return new OrderService.Key(Secrets.digest("request-key"),Secrets.digest("request-nonce"),Secrets.digest(body));
    }

    private static Optional<OrderWriteMapper.Flow> flow(int phase,boolean expired) {
        return Optional.of(new OrderWriteMapper.Flow(ORDER,USER,phase,DUE,expired));
    }

    private void ownerView(int phase,int status) {
        when(reads.belongsTo(ORDER,USER)).thenReturn(true);
        when(reads.headerForOwner(ORDER,SHARD,USER)).thenReturn(Optional.of(new OrderReadMapper.Header(
            Long.toString(ORDER),"2",Long.toString(USER),status,phase,null,DUE,DUE,1200L)));
    }

    @Test void replayOfSameRequestReadsOriginalWithoutNewWrites() {
        var request=key("checkout-v1");
        when(writes.findSubmission(USER,request.id()))
            .thenReturn(Optional.of(new OrderWriteMapper.Existing(ORDER,request.body().clone())));
        when(writes.flow(ORDER,USER)).thenReturn(flow(CLOSED,true));
        ownerView(CLOSED,60);

        var result=service.submit(USER,ADDRESS,List.of(new OrderService.Request(SKU,1)),Map.of(),request);

        assertEquals(Long.toString(ORDER),result.id());
        assertEquals(60,result.status());
        verify(writes).findSubmission(USER,request.id());
        verify(writes).flow(ORDER,USER);
        verifyNoMoreInteractions(writes);
        verifyNoInteractions(transactions,addresses,catalog,stock,payments,cleanup);
    }

    @Test void sameKeyWithDifferentBodyDoesNotCreateAnotherOrder() {
        var changed=key("checkout-v2");
        when(writes.findSubmission(USER,changed.id()))
            .thenReturn(Optional.of(new OrderWriteMapper.Existing(ORDER,key("checkout-v1").body())));

        var fault=assertThrows(Fault.class,()->service.submit(
            USER,ADDRESS,List.of(new OrderService.Request(SKU,1)),Map.of(),changed));

        assertEquals(409,fault.status);
        assertEquals("IDEMPOTENCY_CONFLICT",fault.code);
        verify(writes).findSubmission(USER,changed.id());
        verifyNoMoreInteractions(writes);
        verifyNoInteractions(reads,transactions,addresses,catalog,stock,payments,cleanup);
    }

    @Test void paymentAfterDatabaseDeadlineDoesNotSettleOrMoveStock() {
        when(payments.enabled()).thenReturn(true);
        when(writes.flow(ORDER,USER)).thenReturn(flow(READY,true));

        var fault=assertThrows(Fault.class,()->service.pay(USER,ORDER));

        assertEquals("ORDER_NOT_PAYABLE",fault.code);
        verify(writes).startPayment(ORDER,USER); // Its SQL CAS includes the database deadline.
        verify(payments).enabled();
        verifyNoMoreInteractions(payments);
        verifyNoInteractions(reads,stock,transactions);
    }

    @Test void paidOrderCannotBeCancelledOrReturnStock() {
        when(writes.flow(ORDER,USER)).thenReturn(flow(PAID,false));

        var fault=assertThrows(Fault.class,()->service.cancel(USER,ORDER));

        assertEquals("ORDER_NOT_CANCELLABLE",fault.code);
        verify(writes,never()).cancel(ORDER,USER);
        verifyNoInteractions(reads,transactions,stock,payments);
    }

    @Test void nonOwnerDoesNotFetchOrderLinesOrHistory() {
        var fault=assertThrows(Fault.class,()->service.history(USER,ORDER));

        assertEquals(404,fault.status);
        verify(reads).belongsTo(ORDER,USER);
        verifyNoMoreInteractions(reads);
        verifyNoInteractions(writes,addresses,transactions);
    }

    @Test void repeatedCancellationReturnsStockAndRecordsTerminalStateOnce() {
        when(writes.flow(ORDER,USER)).thenReturn(flow(READY,false)).thenReturn(flow(CANCELLING,false))
            .thenReturn(flow(CANCELLING,false)).thenReturn(flow(CANCELLING,false)).thenReturn(flow(CLOSED,true));
        when(reads.stockLines(ORDER,SHARD,USER)).thenReturn(List.of(new OrderReadMapper.ReservationLine(SKU,1)));
        when(writes.transition(ORDER,USER,CANCELLING,CLOSED,null)).thenReturn(1);
        when(writes.updateStatus(ORDER,SHARD,USER,10,60)).thenReturn(1);
        when(writes.updateLocator(ORDER,USER,10,60)).thenReturn(1);
        when(transactions.execute(any())).thenAnswer(call -> {
            TransactionCallback<?> action=call.getArgument(0);
            return action.doInTransaction(mock(TransactionStatus.class));
        });
        ownerView(CLOSED,60);

        assertEquals(60,service.cancel(USER,ORDER).status());
        assertEquals(60,service.cancel(USER,ORDER).status());

        verify(writes).cancel(ORDER,USER);
        var ordered=inOrder(stock,writes);
        ordered.verify(stock).finish(ORDER,List.of(new StockService.Item(SKU,1)),false);
        ordered.verify(writes).transition(ORDER,USER,CANCELLING,CLOSED,null);
        ordered.verify(writes).updateStatus(ORDER,SHARD,USER,10,60);
        ordered.verify(writes).completeCloseTask(ORDER);
        verifyNoMoreInteractions(stock);
        verifyNoInteractions(payments);
    }
}
