package dev.devmall.runtime.service;

public interface StorePolicy {
    boolean legacy();
    Long publicShop();
    long requiredShop();
    void requirePublic(long shop);
}
