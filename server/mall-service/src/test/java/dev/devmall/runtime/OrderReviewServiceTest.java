package dev.devmall.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.mapper.OrderReviewMapper;
import dev.devmall.runtime.mapper.OrderReviewMapper.Owner;
import dev.devmall.runtime.mapper.OrderReviewMapper.Row;
import dev.devmall.runtime.mapper.OrderReviewMapper.Visible;
import dev.devmall.runtime.mapper.ProductMapper;
import dev.devmall.runtime.service.OrderReviewService.Status;
import dev.devmall.runtime.service.StorePolicy;
import dev.devmall.runtime.service.impl.OrderReviewServiceImpl;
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

class OrderReviewServiceTest {
    private static final Owner OWNER = new Owner(11, 41, 66);
    private final OrderReviewMapper reviews = mock(OrderReviewMapper.class);
    private final ProductMapper products = mock(ProductMapper.class);
    private final StorePolicy policy = mock(StorePolicy.class);
    private final TransactionTemplate tx = mock(TransactionTemplate.class);
    private final Ids ids = mock(Ids.class);
    private final OrderReviewServiceImpl service = new OrderReviewServiceImpl(reviews, products, policy, ids, tx, tx);

    @BeforeEach void setup() {
        when(policy.requiredShop()).thenReturn(11L);
        when(tx.execute(any())).thenAnswer(call ->
            call.<TransactionCallback<?>>getArgument(0).doInTransaction(new SimpleTransactionStatus()));
    }

    @Test void requiresCompletedOwnedOrderAndDoesNotTrustMissingSku() {
        assertEquals(404, assertThrows(Fault.class, () -> service.mine(41, 66)).status);
        when(reviews.eligible(OWNER, 2, true)).thenReturn(Optional.of(false)).thenReturn(Optional.of(true));
        assertEquals("ORDER_REVIEW_INELIGIBLE", assertThrows(Fault.class,
            () -> service.submit(41, 66, 31, 5, "好评")).code);
        verifyNoInteractions(ids);
        assertEquals(404, assertThrows(Fault.class, () -> service.submit(41, 66, 31, 5, "好评")).status);
        verify(reviews).submit(OWNER, 2, 31, 0, 5, "好评");
    }

    @Test void locksBeforeCheckingForReplayAndReturnsModeratedStateOnRetry() {
        when(ids.next()).thenReturn(71L);
        when(reviews.eligible(OWNER, 2, true)).thenReturn(Optional.of(true));
        var pending = row(71, Status.PENDING, null);
        var approved = row(71, Status.APPROVED, null);
        when(reviews.mine(OWNER, 31L)).thenReturn(List.of()).thenReturn(List.of(pending)).thenReturn(List.of(approved));
        when(reviews.submit(OWNER, 2, 31, 71, 5, "好评")).thenReturn(1);
        assertEquals(Status.PENDING, service.submit(41, 66, 31, 5, "  好评 ").status());
        var sequence = inOrder(reviews);
        sequence.verify(reviews).eligible(OWNER, 2, true);
        sequence.verify(reviews).mine(OWNER, 31L);
        sequence.verify(reviews).submit(OWNER, 2, 31, 71, 5, "好评");
        assertEquals(Status.APPROVED, service.submit(41, 66, 31, 5, "好评").status());
        assertEquals("ORDER_REVIEW_EXISTS", assertThrows(Fault.class,
            () -> service.submit(41, 66, 31, 3, "好评")).code);
        verify(ids).next();
    }

    @Test void rejectsControlCharactersInvisibleTextMissingReasonsAndOutOfRangeRatings() {
        for (String text : List.of(" ", "\u200b", "\u0000控制", "字".repeat(501))) {
            assertEquals(400, assertThrows(Fault.class, () -> service.submit(41, 66, 31, 5, text)).status);
        }
        assertEquals(400, assertThrows(Fault.class, () -> service.submit(41, 66, 31, 0, "差评")).status);
        assertEquals(400, assertThrows(Fault.class, () -> service.published(21, 31L, 6, null)).status);
        assertEquals(400, assertThrows(Fault.class, () -> service.decide(91, 71, false, null)).status);
        assertEquals(400, assertThrows(Fault.class, () -> service.decide(91, 71, false, "字".repeat(201))).status);
        verifyNoInteractions(reviews, products, tx);
    }

    @Test void concurrentDecisionReturnsTheWinnerOnlyForAnIdenticalRetry() {
        when(reviews.decide(11, 71, 91, Status.REJECTED, "原因")).thenThrow(new DuplicateKeyException("winner"));
        when(reviews.decide(11, 71, 91, Status.APPROVED, null)).thenThrow(new DuplicateKeyException("winner"));
        when(reviews.find(11, 71)).thenReturn(Optional.of(row(71, Status.REJECTED, "原因")));
        assertEquals("原因", service.decide(91, 71, false, "原因").note());
        assertEquals("ORDER_REVIEW_DECIDED", assertThrows(Fault.class, () -> service.decide(91, 71, true, null)).code);
        assertEquals(404, assertThrows(Fault.class, () -> service.decide(91, 72, true, null)).status);
    }

    @Test void excludesForeignOrDelistedProductsBeforeReadingReviews() {
        assertEquals(404, assertThrows(Fault.class, () -> service.published(21, null, null, null)).status);
        when(products.variants(21, 11L)).thenReturn(List.of(variant("31")));
        assertEquals(404, assertThrows(Fault.class, () -> service.published(21, 32L, null, null)).status);
        when(policy.legacy()).thenReturn(true);
        assertEquals(404, assertThrows(Fault.class, () -> service.mine(41, 66)).status);
        verifyNoInteractions(reviews, tx);
    }

    @Test void aggregateIncludesAllStarsInTheSelectedSkuAndCursorUsesLastDisplayedRow() {
        when(products.variants(21, 11L)).thenReturn(List.of(variant("31"), variant("32")));
        var scope = new Visible(11, 21, List.of(31L));
        when(reviews.counts(scope)).thenReturn(List.of(new OrderReviewMapper.Stars(1, 1), new OrderReviewMapper.Stars(5, 21)));
        when(reviews.published(scope, 5, 100L, 21)).thenReturn(LongStream.iterate(99, id -> id - 1).limit(21)
            .mapToObj(id -> new OrderReviewMapper.Published(id, 31, "标准", 5, "好评", new Timestamp(1000))).toList());
        var page = service.published(21, 31L, 5, 100L);
        assertEquals(20, page.items().size());
        assertEquals("80", page.nextCursor());
        assertEquals(22, page.total());
        assertEquals("4.8", page.average().toPlainString());
        assertEquals(List.of(1L, 0L, 0L, 0L, 21L), page.counts());
        assertNull(service.published(21, 32L, null, null).nextCursor());
    }

    private static Row row(long id, Status status, String note) {
        return new Row(id, 66, 21, 31, "商品", "标准", 5, "好评", new Timestamp(1000), status,
            note, status == Status.PENDING ? null : new Timestamp(2000));
    }

    private static ProductMapper.Row variant(String sku) {
        return new ProductMapper.Row("21", sku, "11", "1", "商品", "描述", "标准", 100L, null, false);
    }
}
