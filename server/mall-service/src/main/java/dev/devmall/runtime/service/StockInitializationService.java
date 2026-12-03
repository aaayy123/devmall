package dev.devmall.runtime.service;

import java.util.List;

public interface StockInitializationService {
    long MAX_INITIAL_QUANTITY=100_000L;
    record DraftInventory(String id,String spec,Long initialQuantity) {}
    record Receipt(String productId,String skuId,long initialQuantity) {}

    List<DraftInventory> draftInventory(long product);
    Receipt initialize(long actor,long product,long sku,String key,String nonce,long quantity);
}
