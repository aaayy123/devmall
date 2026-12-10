package dev.devmall.runtime.mapper;

import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface CatalogDraftMapper {
    record Command(long shop,long actor,String key,byte[] nonceHash,byte[] hash,long product,long sku) {}
    record Fields(long category,Long brand,String name,String summary,String spec,long saleCents,long listCents) {}
    record Recorded(String productId,String skuId,byte[] requestHash) {}

    Optional<Recorded> recorded(@Param("shop") long shop,@Param("actor") long actor,@Param("key") String key);
    int claim(@Param("c") Command command);
    int insertProduct(@Param("c") Command command,@Param("f") Fields fields);
    int insertSku(@Param("c") Command command,@Param("f") Fields fields);
}
