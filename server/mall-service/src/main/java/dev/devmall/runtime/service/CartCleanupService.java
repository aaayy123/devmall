package dev.devmall.runtime.service;

public interface CartCleanupService {
    void verify(long user,long sku,int quantity,long version);
    void enqueue(long order,long user,long sku,int quantity,long version);
    void forOrder(long order,long user);
}
