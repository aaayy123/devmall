package dev.devmall.runtime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.mapper.ProductMapper;
import dev.devmall.runtime.mapper.RecentViewMapper;
import dev.devmall.runtime.service.StorePolicy;
import dev.devmall.runtime.service.impl.RecentViewServiceImpl;
import java.sql.Timestamp;
import java.util.Optional;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

class RecentViewServiceTest {
    private final RecentViewMapper views = mock(RecentViewMapper.class);
    private final ProductMapper products = mock(ProductMapper.class);
    private final StorePolicy policy = mock(StorePolicy.class);
    private final TransactionTemplate tx = mock(TransactionTemplate.class);
    private final RecentViewServiceImpl service = new RecentViewServiceImpl(views, products, policy, tx);

    @BeforeEach void setup() {
        when(policy.publicShop()).thenReturn(8L);
        when(products.bySku(40, 8L)).thenReturn(Optional.of(
            new ProductMapper.Row("32", "40", "8", "3", "商品名", "介绍", "规格", 200, null, false)));
        when(views.lockOwner(9)).thenReturn(9L);
        when(tx.execute(any())).thenAnswer(call ->
            call.<TransactionCallback<?>>getArgument(0).doInTransaction(new SimpleTransactionStatus()));
    }

    @Test void rejectMissingOrMismatchedVariantsBeforeAcquiringUserLock() {
        assertEquals(404, assertThrows(Fault.class, () -> service.record(9, 32, 41)).status);
        assertEquals(404, assertThrows(Fault.class, () -> service.record(9, 35, 40)).status);
        verifyNoInteractions(tx, views);
    }

    @Test void lockOwnerBeforePreferenceAndEvictOnlyThatOwnersEleventhSku() {
        when(views.enabled(9)).thenReturn(true);
        when(views.recent(9, 11)).thenReturn(LongStream.range(0, 11)
            .mapToObj(i -> new RecentViewMapper.Row(32, 40 - i, new Timestamp(1300 - i))).toList());
        var history = service.record(9, 32, 40);
        var order = inOrder(views);
        order.verify(views).lockOwner(9);
        order.verify(views).enabled(9);
        order.verify(views).touch(9, 32, 40);
        order.verify(views).remove(9, 32, 30);
        assertEquals(10, history.items().size());
        assertEquals("40", history.items().get(0).skuId());
        assertEquals(1300L, history.items().get(0).viewedAt());
    }

    @Test void disabledAccountRejectsNewHistoryWithoutPreventingRemovalOrClear() {
        when(views.enabled(9)).thenReturn(false);
        assertFalse(service.record(9, 32, 40).enabled());
        verify(views, never()).touch(anyLong(), anyLong(), anyLong());
        service.remove(9, 1, 2);
        verify(views).remove(9, 1, 2);
        assertFalse(service.clear(9).enabled());
        verify(views).clear(9);
        verify(views, never()).preference(anyLong(), anyBoolean());
    }

    @Test void cannotWritePreferenceAfterOwnerDisappears() {
        when(views.lockOwner(17)).thenReturn(null);
        assertEquals(401, assertThrows(Fault.class, () -> service.preference(17, true)).status);
        verify(views, never()).preference(anyLong(), anyBoolean());
    }
}
