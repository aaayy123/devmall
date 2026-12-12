package dev.devmall.runtime.service;

import java.math.BigDecimal;
import java.util.List;

public interface OrderReviewService {
    int MAX_CONTENT = 500;
    int MAX_NOTE = 200;
    enum Status { PENDING, APPROVED, REJECTED }

    record Review(String id, String orderId, String productId, String skuId, String name, String spec,
                  int rating, String content, long createdAt, Status status, String note, Long reviewedAt) {}
    record Queue(List<Review> items, String nextCursor) {}
    record Published(String id, String skuId, String spec, int rating, String content, long createdAt) {}
    record PublicPage(List<Published> items, String nextCursor, long total, BigDecimal average, List<Long> counts) {}

    List<Review> mine(long user, long order);
    Review submit(long user, long order, long sku, int rating, String content);
    Queue queue(Status status, Long order, Long before);
    Review decide(long actor, long id, boolean approved, String note);
    PublicPage published(long product, Long sku, Integer rating, Long before);
}
