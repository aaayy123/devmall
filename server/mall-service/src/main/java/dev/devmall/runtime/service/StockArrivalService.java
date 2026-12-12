package dev.devmall.runtime.service;

import java.util.List;

public interface StockArrivalService {
    record State(boolean subscribed, boolean available) {}
    record Waiting(String id, String productId, String skuId, String name, String spec) {}
    record Page(List<Waiting> items, String nextCursor) {}

    State state(long user, long product, long sku);
    State subscribe(long user, long product, long sku);
    State cancel(long user, long product, long sku, Long subscription);
    Page waiting(long user, Long before);
}
