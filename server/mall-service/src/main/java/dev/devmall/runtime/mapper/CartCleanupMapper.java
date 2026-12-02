package dev.devmall.runtime.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface CartCleanupMapper {
    record Task(long order, long user, long sku, int quantity, long version) {}

    void enqueue(@Param("order") long order, @Param("user") long user, @Param("sku") long sku, @Param("quantity") int quantity, @Param("version") long version);
    List<Task> readyForOrder(@Param("order") long order, @Param("user") long user);
    List<Task> readyForPoll();
    int claim(@Param("task") Task task);
    void complete(@Param("task") Task task);

}
