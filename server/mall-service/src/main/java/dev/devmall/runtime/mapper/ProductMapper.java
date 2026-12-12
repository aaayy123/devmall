package dev.devmall.runtime.mapper;

import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ProductMapper {
    record Row(String id, String skuId, String shopId, String category, String name, String summary, String spec, long salePrice, String imagePath, boolean fresh) {}
    record Shop(String id, String name) {}
    record Category(String id, String parentId, String label) {}
    record Brand(String id, String name) {}
    record Banner(String id, String title, String subtitle, String imagePath, String linkPath) {}
    record AdminShop(String id, String name, String ownerId, int status, long productCount) {}
    record Managed(String id, String name, String category, String shopId, long priceCents, int status) {}
    record DraftSku(long sku,String label) {}
    record OperationsPageQuery(long shop,Integer status,String keyword,Long category,Long brand) {}

    List<Row> legacyFeed(@Param("keyword") String keyword, @Param("shop") Long shop);
    List<Row> variants(@Param("product") long product, @Param("shop") Long shop);
    List<Row> shoppingOptions(@Param("shop") long shop, @Param("keyword") String keyword,
                              @Param("afterPrice") Long afterPrice, @Param("afterSku") Long afterSku);
    Optional<Row> bySku(@Param("sku") long sku, @Param("shop") Long shop);
    List<Row> page(@Param("q") Query q);
    List<Shop> publicShops(@Param("shop") Long shop);
    List<Category> categories();
    List<Brand> brands();
    List<Banner> banners();
    Optional<Long> owner(@Param("shop") long shop);
    List<Long> ownedShops(@Param("owner") long owner);
    String firstOwnedShop(@Param("owner") long owner);
    List<AdminShop> platformShops();
    List<Managed> managed(@Param("owner") long owner);
    int visibility(@Param("owner") long owner, @Param("product") long product, @Param("status") int status);
    List<Managed> operated(@Param("shop") long shop,@Param("status") Integer status);
    long operationsCount(@Param("q") OperationsPageQuery query);
    List<Managed> operationsPage(@Param("q") OperationsPageQuery query,@Param("offset") long offset,@Param("size") int size);
    List<DraftSku> draftSkus(@Param("shop") long shop,@Param("product") long product);
    boolean ownsDraftSku(@Param("shop") long shop,@Param("product") long product,@Param("sku") long sku);
    int operateVisibility(@Param("shop") long shop, @Param("product") long product, @Param("status") int status);
    Optional<Long> activeSelfShop();
    long countShops();
    long countProducts();
    enum Sort { NEWEST, PRICE_ASC, PRICE_DESC }
    record Cursor(long id, Long price) {}
    record Query(String keyword, Long category, Long requestedShop, Long publicShop, Long brand, Long minCents,
                 Long maxCents, boolean recent, Sort sort, Cursor cursor, int limit) {}
}
