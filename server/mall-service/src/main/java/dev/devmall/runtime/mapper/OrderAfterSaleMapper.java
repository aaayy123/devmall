package dev.devmall.runtime.mapper;

import dev.devmall.runtime.service.OrderAfterSaleService.Reason;
import dev.devmall.runtime.service.OrderAfterSaleService.Status;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface OrderAfterSaleMapper {
    record Scope(long shop, Long owner, Long order) {}
    record Row(long id, long order, Reason reason, String description, Status status, String reviewNote, String completionNote,
               Timestamp createdAt, Timestamp updatedAt) {}
    record Submission(long id, long user, long shop, long order, byte[] key, Reason reason, String description) {}
    record Event(Status status, Timestamp time) {}
    record Notice(long caseId, long orderId, Status status, Timestamp time, boolean read) {}

    Optional<Integer> orderStatus(@Param("shop") long shop, @Param("user") long user, @Param("order") long order,
                                  @Param("shard") int shard, @Param("lock") boolean lock);
    Optional<Row> replay(@Param("scope") Scope scope, @Param("key") byte[] key);
    boolean hasActive(@Param("scope") Scope scope);
    List<Row> page(@Param("scope") Scope scope, @Param("status") Status status, @Param("before") Long before,
                   @Param("limit") int limit);
    Optional<Row> read(@Param("scope") Scope scope, @Param("id") long id);
    Optional<Long> lockCase(@Param("scope") Scope scope, @Param("id") long id);
    List<Event> timeline(@Param("scope") Scope scope, @Param("id") long id);
    List<Notice> notices(@Param("user") long user, @Param("shop") long shop);
    int markNoticeRead(@Param("user") long user, @Param("shop") long shop,
                       @Param("caseId") long caseId, @Param("status") Status status);
    int submit(@Param("row") Submission submission);
    int conclude(@Param("scope") Scope scope, @Param("id") long id, @Param("state") Status state, @Param("note") String note);
    int record(@Param("id") long id, @Param("state") Status state, @Param("actor") long actor);
    int complete(@Param("id") long id, @Param("actor") long actor, @Param("note") String note);
}
