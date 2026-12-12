package dev.devmall.runtime.service;

import java.util.List;

public interface RecentViewService {
    record Item(String productId, String skuId, long viewedAt) {}
    record History(boolean enabled, List<Item> items) {}

    History list(long user);
    History record(long user, long product, long sku);
    History remove(long user, long product, long sku);
    History clear(long user);
    History preference(long user, boolean enabled);
}
