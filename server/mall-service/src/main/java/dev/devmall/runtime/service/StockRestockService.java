package dev.devmall.runtime.service;

import java.util.List;

public interface StockRestockService {
    long MAX_QUANTITY = 100_000;
    int MAX_REASON_LENGTH = 200;
    int EXPORT_LIMIT = 500;

    record Variant(String id, String spec, Long capacityQty, Long availableQty, Long reservedQty, Long soldQty) {}
    record Inventory(List<Variant> variants, String nextSku) {}
    record Entry(String id, long quantity, String reason, long createdAt, String actorId) {}
    record History(List<Entry> entries, String nextCursor) {}

    Inventory inventory(long product, long afterSku);

    History history(long product, long sku, Long before);

    List<Entry> exportHistory(long product, long sku);

    Entry restock(long actor, long product, long sku, String key, String nonce, long quantity, String reason);
}
