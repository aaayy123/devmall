package dev.devmall.runtime.mapper;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface StockRestockMapper {
    record Balance(long sku, long capacity, long available, long reserved, long sold) {}
    record Recorded(long id, long product, long sku, long actor, long quantity, String reason, Timestamp created) {}
    record Command(long id, long shop, long product, long sku, long actor, String requestKey,
                   byte[] nonceHash, long quantity, String reason) {}
    record Adjustment(long id, long product, long sku, long actor, long quantity, long availableBefore,
                      String reason, Timestamp created) {}
    record AdjustmentCommand(long id, long shop, long product, long sku, long actor, String requestKey,
                             byte[] nonceHash, long quantity, long availableBefore, String reason) {}

    List<Balance> balances(@Param("skus") List<Long> skus);
    List<Balance> lowStockCandidates(@Param("threshold") long threshold, @Param("afterSku") long afterSku,
                                     @Param("limit") int limit);
    Optional<Long> lockCapacity(@Param("sku") long sku);
    Optional<Recorded> find(@Param("shop") long shop, @Param("actor") long actor, @Param("key") String key);
    List<Recorded> history(@Param("shop") long shop, @Param("product") long product, @Param("sku") long sku,
                           @Param("before") Long before, @Param("limit") int limit);
    int record(@Param("c") Command command);
    int addToStock(@Param("sku") long sku, @Param("quantity") long quantity, @Param("capacityLimit") long capacityLimit);
    Optional<Balance> lockBalance(@Param("sku") long sku);
    Optional<Adjustment> findAdjustment(@Param("shop") long shop, @Param("actor") long actor, @Param("key") String key);
    List<Adjustment> adjustmentHistory(@Param("shop") long shop, @Param("product") long product, @Param("sku") long sku,
                                       @Param("before") Long before, @Param("limit") int limit);
    int recordAdjustment(@Param("c") AdjustmentCommand command);
    int adjustStock(@Param("sku") long sku, @Param("quantity") long quantity, @Param("availableBefore") long availableBefore);
}
