package dev.devmall.runtime.mapper;

import dev.devmall.runtime.service.OrderReviewService.Status;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface OrderReviewMapper {
    record Owner(long shop, long user, long order) {}
    record Row(long id, long order, long product, long sku, String name, String spec, int rating, String content,
               Timestamp created, Status status, String note, Timestamp reviewed) {}
    record Visible(long shop, long product, List<Long> skus) {}
    record Published(long id, long sku, String spec, int rating, String content, Timestamp created) {}
    record Stars(int rating, long count) {}

    Optional<Boolean> eligible(@Param("owner") Owner owner, @Param("shard") int shard, @Param("lock") boolean lock);
    List<Row> mine(@Param("owner") Owner owner, @Param("sku") Long sku);
    int submit(@Param("owner") Owner owner, @Param("shard") int shard, @Param("sku") long sku,
               @Param("id") long id, @Param("rating") int rating, @Param("content") String content);
    List<Row> queue(@Param("shop") long shop, @Param("status") Status status, @Param("order") Long order,
                    @Param("before") Long before, @Param("limit") int limit);
    Optional<Row> find(@Param("shop") long shop, @Param("id") long id);
    int decide(@Param("shop") long shop, @Param("id") long id, @Param("actor") long actor,
               @Param("verdict") Status verdict, @Param("note") String note);
    List<Stars> counts(@Param("scope") Visible scope);
    List<Published> published(@Param("scope") Visible scope, @Param("rating") Integer rating,
                              @Param("before") Long before, @Param("limit") int limit);
}
