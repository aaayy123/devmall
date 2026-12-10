package dev.devmall.runtime.service;

import java.util.List;

public interface CatalogService {
    record Shop(String id,String name) {}
    record Category(String id,String parentId,String label) {}
    record Brand(String id,String name) {}
    record Product(String id,String skuId,String shopId,String category,String name,String description,
                   String spec,long priceCents,String imagePath,boolean isNew,boolean available) {}
    record Banner(String id,String title,String subtitle,String imagePath,String linkPath) {}
    record Store(List<Shop> shops,List<Category> categories,List<Brand> brands,List<Product> products,List<Banner> banners,boolean sandboxPayments) {}
    record Quote(long product,long sku,long shop,String name,String spec,long price,String image) {}
    record Flash(String id,String productId,String title,long startsAt,long endsAt,long priceCents,long available,boolean ready) {}
    record ProductPage(List<Product> items,String nextCursor) {}
    record AdminShop(String id,String name,String ownerId,int status,long productCount) {}
    record Managed(String id,String name,String category,String shopId,long priceCents,int status) {}
    record OperationsPage(List<Managed> list,long total,int page,int size) {}

    Store store(String raw);
    List<Product> variants(long product);
    ProductPage search(String raw,Long category,Long shop,Long brand,Long minCents,Long maxCents,
                       boolean recent,String sort,String cursor,int limit);
    Quote quote(long sku);
    long owner(long shop);
    List<Long> shops(long owner);
    List<AdminShop> platformShops();
    List<Managed> managed(long owner);
    void visibility(long owner,long product,boolean live);
    List<String> hot();
    List<Managed> operated(Integer status);
    OperationsPage operationsPage(Integer status,String keyword,Long category,Long brand,int page,int size);
    void operateVisibility(long product,boolean live);
    List<Flash> flashes();
}
