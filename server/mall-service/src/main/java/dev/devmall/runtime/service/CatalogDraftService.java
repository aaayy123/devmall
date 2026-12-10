package dev.devmall.runtime.service;

public interface CatalogDraftService {
    long MAX_CENTS=100_000_000L;
    record DraftInput(long category,Long brand,String name,String summary,String spec,long saleCents,long listCents) {}
    record DraftCreated(String productId,String skuId) {}

    DraftCreated create(long actor,String key,String nonce,DraftInput input);
}
