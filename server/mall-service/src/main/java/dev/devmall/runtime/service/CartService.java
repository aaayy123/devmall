package dev.devmall.runtime.service;

import java.util.List;
import java.util.SortedMap;

public interface CartService {
    record Line(String skuId,String productId,String shopId,int quantity,String cartVersion,boolean checked,
                boolean available,String name,long priceCents,String spec,String unavailableReason,Shortage shortage) {}
    record Shortage(int keepQuantity, int saveQuantity, String token) {}
    record SavedItem(String skuId, String name, String spec, int quantity, int inCart, Long priceCents,
                     int restoreQuantity, String restoreToken, String discardToken, String unavailableReason) {}
    record SavedPage(List<SavedItem> items, String next) {}
    enum SavedAction { SPLIT, RESTORE, DISCARD }
    record ReorderLine(OrderService.Item original, String currentName, String currentSpec, Long currentPriceCents,
                       int inCart, int maxAdd, String unavailableReason, String quoteToken) {}
    record ReorderChoice(int quantity, String quoteToken) {}

    List<Line> lines(long user);
    SavedPage savedItems(long user, long after);
    void updateSaved(long user, long sku, SavedAction action, String token, String key, String nonce);
    List<ReorderLine> reorderPreview(OrderService.View order);
    void reorder(OrderService.View order, SortedMap<Long,ReorderChoice> choices, String key, String nonce);
    void select(long user,long sku,boolean checked);
    List<String> merge(long user,String key,SortedMap<Long,Integer> requested);
    void add(long user,long sku);
    void set(long user,long sku,int quantity);
    void remove(long user,long sku);
    void verifyVersion(long user,long sku,int quantity,long version);
    void cleanAfterCheckout(long user,long sku,int quantity,long version);
}
