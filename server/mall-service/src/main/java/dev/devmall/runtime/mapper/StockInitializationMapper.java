package dev.devmall.runtime.mapper;

import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface StockInitializationMapper {
    record Command(long shop,long product,long sku,long actor,String key,byte[] nonceHash,long quantity) {}
    record Initialized(long sku,long actor,String requestKey,long quantity) {}
    Optional<Initialized> find(@Param("shop") long shop,@Param("product") long product,@Param("sku") long sku);
    List<Initialized> rows(@Param("shop") long shop,@Param("product") long product);
    List<Long> readySkus(@Param("shop") long shop,@Param("product") long product);
    int record(@Param("c") Command command);
    int initialize(@Param("c") Command command);
}
