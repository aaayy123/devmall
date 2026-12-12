package dev.devmall.runtime.service;

import java.util.List;

public interface StockRestockService {
    long MAX_QUANTITY = 100_000;
    long MAX_CAPACITY = 9_000_000_000_000_000L;
    int MAX_REASON_LENGTH = 200;
    int EXPORT_LIMIT = 500;

    record Variant(String id, String spec, Long capacityQty, Long availableQty, Long reservedQty, Long soldQty) {}
    record Inventory(List<Variant> variants, String nextSku) {}
    record LowStockItem(String productId, String name, String skuId, String spec, long availableQty, long reservedQty,
                        long waitingCount) {}
    record LowStockPage(List<LowStockItem> items, String nextSku) {}
    record Entry(String id, long quantity, String reason, long createdAt, String actorId) {}
    record History(List<Entry> entries, String nextCursor) {}
    record AdjustmentEntry(String id, long quantity, long availableBefore, long availableAfter,
                           String reason, long createdAt, String actorId) {}
    record AdjustmentHistory(List<AdjustmentEntry> entries, String nextCursor) {}

    Inventory inventory(long product, long afterSku, Long sku);
    LowStockPage lowStock(long threshold, long afterSku);

    History history(long product, long sku, Long before);

    List<Entry> exportHistory(long product, long sku);

    Entry restock(long actor, long product, long sku, String key, String nonce, long quantity, String reason);
    AdjustmentHistory adjustmentHistory(long product, long sku, Long before);
    List<AdjustmentEntry> exportAdjustments(long product, long sku);
    AdjustmentEntry adjust(long actor, long product, long sku, String key, String nonce, long quantity,
                           long availableBefore, String reason);
}
