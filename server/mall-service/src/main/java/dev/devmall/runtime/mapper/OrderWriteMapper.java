package dev.devmall.runtime.mapper;

import dev.devmall.runtime.dto.AddressSnapshot;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface OrderWriteMapper {
    record Existing(long id, byte[] body) {}
    record Flow(long id, long user, int phase, Timestamp due, boolean expired) {}
    record ShippingOrder(long user, int status) {}
    record Shipment(long order, long user, long shop, long actor, String carrier, String trackingNumber) {}

    Timestamp newDeadline();
    Optional<Existing> findSubmission(@Param("user") long user, @Param("key") byte[] key);
    void insertSubmission(@Param("id") long id, @Param("user") long user, @Param("key") byte[] key, @Param("body") byte[] body, @Param("nonce") byte[] nonce, @Param("order") long order);
    void insertLocator(@Param("draft") Draft draft, @Param("shard") int shard);
    void insertDraft(@Param("draft") Draft draft, @Param("shard") int shard);
    void insertFlow(@Param("draft") Draft draft);
    void insertCloseTask(@Param("draft") Draft draft, @Param("taskId") long taskId);
    void insertAddress(@Param("draft") Draft draft, @Param("shard") int shard, @Param("row") AddressSnapshot row);
    void insertItem(@Param("draft") Draft draft, @Param("shard") int shard, @Param("item") Item item);
    Optional<Flow> flow(@Param("order") long order, @Param("user") long user);
    void closeForStock(@Param("order") long order, @Param("user") long user, @Param("failure") String failure);
    int markReady(@Param("order") long order, @Param("user") long user);
    void closeExpired(@Param("order") long order, @Param("user") long user);
    int transition(@Param("order") long order, @Param("user") long user, @Param("from") int from, @Param("to") int to, @Param("failure") String failure);
    void completeCloseTask(@Param("order") long order);
    void startPayment(@Param("order") long order, @Param("user") long user);
    void cancel(@Param("order") long order, @Param("user") long user);
    void expireBatch();
    List<Flow> readyForRecovery();
    int claim(@Param("flow") Flow flow);
    int updateStatus(@Param("order") long order, @Param("shard") int shard, @Param("user") long user, @Param("from") int from, @Param("to") int to);
    int updateLocator(@Param("order") long order, @Param("user") long user, @Param("from") int from, @Param("to") int to);
    Optional<ShippingOrder> lockForShipping(@Param("order") long order, @Param("shard") int shard, @Param("shop") long shop);
    int insertShipment(@Param("shipment") Shipment shipment);
    void insertEvent(@Param("id") long id, @Param("order") long order, @Param("shard") int shard, @Param("user") long user, @Param("from") Integer from, @Param("to") int to, @Param("reason") String reason, @Param("actor") long actor, @Param("eventKey") String eventKey);
    record Draft(long order, long user, long shop, long total, Timestamp due) {}
    record Item(long id, long product, long sku, String name, String spec, String image, long price, int quantity, long total) {}
}
