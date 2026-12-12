package dev.devmall.runtime.mapper;

import java.sql.Timestamp;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface RecentViewMapper {
    record Row(long productId, long skuId, Timestamp viewedAt) {}

    Long lockOwner(@Param("userId") long userId);
    boolean enabled(@Param("userId") long userId);
    void preference(@Param("userId") long userId, @Param("enabled") boolean enabled);
    List<Row> recent(@Param("userId") long userId, @Param("limit") int limit);
    void touch(@Param("userId") long userId, @Param("productId") long productId, @Param("skuId") long skuId);
    void remove(@Param("userId") long userId, @Param("productId") long productId, @Param("skuId") long skuId);
    void clear(@Param("userId") long userId);
}
