package dev.devmall.runtime.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface PaymentMapper {

    void upsertCapture(@Param("id") long id, @Param("order") long order, @Param("user") long user, @Param("channel") String channel, @Param("reference") String reference, @Param("amount") long amount);
    long captureId(@Param("order") long order, @Param("user") long user, @Param("channel") String channel, @Param("reference") String reference, @Param("amount") long amount);
    void upsertSettlement(@Param("order") long order, @Param("payment") long payment, @Param("amount") long amount);
    boolean hasSettlement(@Param("order") long order, @Param("payment") long payment, @Param("amount") long amount);

}
