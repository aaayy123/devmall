package dev.devmall.runtime.service;

import java.util.List;
import java.util.Map;

public interface OrderService {
    record Item(String productId,String skuId,String name,String spec,long priceCents,int quantity) {}
    record View(String id,String shopId,String customerId,int status,int phase,String failure,long createdAt,long expiresAt,
                       long totalCents,List<Item> items) {}
    record Request(long sku,int quantity) {}
    record Key(byte[] id,byte[] nonce,byte[] body) {}
    record Step(int status,long time) {}
    record Shipping(String carrier,String trackingNumber) {}
    record Shipment(String carrier,String trackingNumber,long shippedAt) {}
    record OrderHistory(AddressService.View address,List<Step> timeline,Shipment shipment) {}
    record Page(List<View> items,String nextCursor) {}

    View submit(long user,long address,List<Request> requested,Map<Long,Long> cartVersions,Key key);
    View pay(long user,long order);
    void simulateFailedPayment(long user,long order);
    View cancel(long user,long order);
    View owned(long user,long order);
    OrderHistory history(long user,long order);
    Page page(String scope,long viewer,Long cursor,int limit,Integer status);
    View staffOrder(long order);
    long count();
    Map<String,Long> countsByShop(List<String> shops);
    View ship(long merchant,long order);
    View operateShip(long actor,long order);
    View operateShip(long actor,long order,Shipping shipping);
    Shipment operationsShipment(long order);
    View receive(long user,long order);
}
