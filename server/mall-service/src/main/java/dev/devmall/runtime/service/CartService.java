package dev.devmall.runtime.service;

import java.util.List;
import java.util.SortedMap;

public interface CartService {
    record Line(String skuId,String productId,String shopId,int quantity,String cartVersion,boolean checked,
                       boolean available,String name,long priceCents,String spec,String unavailableReason) {}

    List<Line> lines(long user);
    void select(long user,long sku,boolean checked);
    List<String> merge(long user,String key,SortedMap<Long,Integer> requested);
    void add(long user,long sku);
    void set(long user,long sku,int quantity);
    void remove(long user,long sku);
    void verifyVersion(long user,long sku,int quantity,long version);
    void cleanAfterCheckout(long user,long sku,int quantity,long version);
}
