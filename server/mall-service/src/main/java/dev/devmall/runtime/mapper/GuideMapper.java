package dev.devmall.runtime.mapper;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface GuideMapper {
    record Doc(long id, long version, Long published) {}
    record Revision(String topic, long document, long version, String action, String title, String body,
                    long actor, Timestamp created) {}
    record Save(long shop, long document, long actor, long version, String action, String title, String body,
                Long published, byte[] hash) {}
    record Feedback(int rating, String reason, long total) {}

    int ensure(@Param("shop") long shop, @Param("id") long id, @Param("topic") String topic);
    Optional<Doc> lock(@Param("shop") long shop, @Param("topic") String topic);
    List<Revision> published(@Param("shop") long shop);
    List<Revision> history(@Param("shop") long shop, @Param("topic") String topic);
    int append(Save save);
    int advance(Save save);
    List<Feedback> feedback(@Param("shop") long shop, @Param("days") int days);
}
