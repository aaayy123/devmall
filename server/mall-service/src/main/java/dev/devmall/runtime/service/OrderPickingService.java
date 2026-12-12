package dev.devmall.runtime.service;

import java.util.List;

public interface OrderPickingService {
    int LIMIT = 20;

    record Line(String skuId, String name, String spec, int quantity) {}
    record Pack(String orderId, List<Line> items, int quantity) {}
    record Summary(String skuId, String name, String spec, int quantity, int orderCount) {}
    enum Reason { UNAVAILABLE, STATUS_CHANGED, INVALID_ITEMS }
    record Excluded(String orderId, Reason reason) {}
    record Preview(List<Summary> summary, List<Pack> packs, List<Excluded> excluded,
                   int totalQuantity, int duplicates, long checkedAt) {}

    Preview preview(List<Long> orderIds);
}
