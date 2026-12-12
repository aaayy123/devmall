package dev.devmall.runtime.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface StockRestockCatalogMapper {
    record Variant(long sku, String spec) {}
    record LiveVariant(long sku, long product, String name, String spec) {}

    boolean managesPublishedProduct(@Param("shop") long shop, @Param("product") long product);
    boolean managesPublishedSku(@Param("shop") long shop, @Param("product") long product, @Param("sku") long sku);
    List<Variant> inventoryPage(@Param("shop") long shop, @Param("product") long product,
                                @Param("afterSku") long afterSku, @Param("sku") Long sku, @Param("limit") int limit);
    List<LiveVariant> liveVariants(@Param("shop") long shop, @Param("skus") List<Long> skus);
}
