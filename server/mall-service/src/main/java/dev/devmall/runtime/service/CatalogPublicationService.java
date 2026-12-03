package dev.devmall.runtime.service;

public interface CatalogPublicationService {
    record Receipt(String productId,int activatedSkus) {}
    Receipt publish(long actor,long product,String key,String nonce);
}
