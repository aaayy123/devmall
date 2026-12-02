package dev.devmall.runtime.mapper;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface StockMapper {
    record Quantity(long sku, long available) {}
    record Reservation(int status, int quantity) {}

    List<Quantity> availableQuantities(@Param("skus") List<Long> skus);
    void ensureOrderGuard(@Param("order") long order);
    int lockOrder(@Param("order") long order);
    void orderState(@Param("order") long order, @Param("state") int state);
    boolean before(@Param("deadline") Timestamp deadline);
    Long lockSku(@Param("sku") long sku);
    Optional<Reservation> lockReservation(@Param("order") long order, @Param("sku") long sku);
    int moveToReserved(@Param("sku") long sku, @Param("quantity") int quantity);
    void insertReservation(@Param("id") long id, @Param("order") long order, @Param("sku") long sku, @Param("quantity") int quantity, @Param("deadline") Timestamp deadline);
    int moveFromReserved(@Param("sku") long sku, @Param("quantity") int quantity, @Param("sold") boolean sold);
    void reservationState(@Param("order") long order, @Param("sku") long sku, @Param("state") int state);
    void log(@Param("id") long id, @Param("order") long order, @Param("sku") long sku, @Param("step") int step, @Param("delta") long delta, @Param("eventKey") String eventKey);

}
