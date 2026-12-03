package dev.devmall.runtime.mapper;

import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface CatalogPublicationMapper {
    record Command(long shop,long product,long actor,String key,byte[] nonceHash,int skuCount) {}
    record Publication(long actor,String requestKey,int skuCount) {}
    record Variant(long sku,long salePrice,int status) {}

    Optional<Publication> recorded(@Param("shop") long shop,@Param("product") long product);
    Optional<Integer> state(@Param("shop") long shop,@Param("product") long product);
    Optional<Integer> lockState(@Param("shop") long shop,@Param("product") long product);
    List<Variant> variants(@Param("shop") long shop,@Param("product") long product);
    List<Variant> lockVariants(@Param("shop") long shop,@Param("product") long product);
    int record(@Param("c") Command command);
    int enableVariants(@Param("shop") long shop,@Param("product") long product);
    int publish(@Param("shop") long shop,@Param("product") long product,@Param("minPrice") long minPrice);
}
