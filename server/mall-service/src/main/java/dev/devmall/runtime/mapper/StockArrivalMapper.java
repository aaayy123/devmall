package dev.devmall.runtime.mapper;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface StockArrivalMapper {
    record WaitingCount(long sku, long count) {}
    record Subscription(long id, long shop, long product, long sku, long user, String name, String spec) {}
    record State(boolean subscribed, boolean available) {}
    record Waiting(long id, long product, long sku, String name, String spec) {}
    record Notice(long id, long product, long sku, String name, String spec, Timestamp notified, boolean read) {}

    Optional<State> state(@Param("shop") long shop, @Param("user") long user, @Param("sku") long sku);
    int subscribe(@Param("s") Subscription subscription);
    int cancel(@Param("shop") long shop, @Param("user") long user, @Param("product") long product,
               @Param("sku") long sku, @Param("id") Long id);
    List<Waiting> waiting(@Param("shop") long shop, @Param("user") long user,
                          @Param("before") Long before, @Param("limit") int limit);
    List<WaitingCount> waitingCounts(@Param("shop") long shop, @Param("skus") List<Long> skus);
    int notifyAvailable(@Param("sku") long sku);
    List<Notice> notices(@Param("shop") long shop, @Param("user") long user, @Param("id") Long id);
    int markRead(@Param("shop") long shop, @Param("user") long user, @Param("id") long id);
}
