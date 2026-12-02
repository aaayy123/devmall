package dev.devmall.runtime.mapper;

import java.sql.Timestamp;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface PromotionMapper {
    record Flash(String id, String productId, String title, Timestamp startsAt, Timestamp endsAt, long priceCents, long available, boolean ready) {}

    List<Flash> flashes(@Param("shop") Long shop);

}
