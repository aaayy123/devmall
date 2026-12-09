package dev.devmall.runtime.mapper;

import dev.devmall.runtime.dto.AddressSnapshot;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface OrderReadMapper {
    record Header(String id, String shopId, String userId, int status, int phase, String failure, Timestamp createdAt, Timestamp expiresAt, long totalCents) {}
    record Line(String orderId, String productId, String skuId, String name, String spec, long priceCents, int quantity) {}
    record ReservationLine(long sku, int quantity) {}
    record StatusEvent(int status, Timestamp time) {}
    record ShipmentRow(String carrier, String trackingNumber, Timestamp shippedAt) {}
    record ShopCount(String shop, long count) {}

    boolean belongsTo(@Param("order") long order, @Param("user") long user);
    Optional<Long> locateShop(@Param("order") long order, @Param("shops") List<Long> shops);
    Optional<Header> headerForOwner(@Param("order") long order, @Param("shard") int shard, @Param("user") long user);
    Optional<Header> headerForShop(@Param("order") long order, @Param("shard") int shard, @Param("shop") long shop);
    List<Line> detailLines(@Param("order") long order, @Param("shard") int shard, @Param("user") long user);
    long payable(@Param("order") long order, @Param("shard") int shard, @Param("user") long user);
    List<ReservationLine> stockLines(@Param("order") long order, @Param("shard") int shard, @Param("user") long user);
    Optional<AddressSnapshot> addressSnapshot(@Param("order") long order, @Param("shard") int shard, @Param("user") long user);
    List<StatusEvent> timeline(@Param("order") long order, @Param("shard") int shard, @Param("user") long user);
    Optional<ShipmentRow> shipmentForOwner(@Param("order") long order, @Param("user") long user);
    Optional<ShipmentRow> shipmentForShop(@Param("order") long order, @Param("shop") long shop);
    List<Long> locate(@Param("query") Query query);
    List<Header> pageHeaders(@Param("shard") int shard, @Param("authorizedIds") List<Long> authorizedIds);
    List<Line> pageLines(@Param("shard") int shard, @Param("authorizedIds") List<Long> authorizedIds);
    long count();
    List<ShopCount> countsByShop(@Param("shopIds") List<Long> shopIds);
    record Query(Long owner, List<Long> shops, boolean fulfillmentOnly, Long before, Integer status, int limit) {}
}
