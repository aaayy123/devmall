package dev.devmall.runtime.mapper;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface MessageMapper {
    record Link(long id, long user, long shop) {}
    record Message(String id, long sender, String text, String product, Timestamp sentAt) {}
    record Notice(String id, String title, String content, boolean read, Timestamp createdAt) {}

    List<Message> entries(@Param("conversation") long conversation, @Param("receiver") Long receiver);
    Optional<Link> buyerLink(@Param("user") long user, @Param("shop") long shop);
    void createLink(@Param("id") long id, @Param("user") long user, @Param("shop") long shop);
    Optional<Link> lockBuyerLink(@Param("user") long user, @Param("shop") long shop);
    void activateMember(@Param("conversation") long conversation, @Param("user") long user);
    List<Link> merchantLinks(@Param("merchant") long merchant, @Param("shops") List<Long> shops, @Param("id") Long id);
    List<Link> supportLinks(@Param("shop") long shop);
    Optional<Link> supportLink(@Param("shop") long shop, @Param("id") long id);
    boolean hasMember(@Param("conversation") long conversation, @Param("user") long user);
    void insertMessage(@Param("id") long id, @Param("conversation") long conversation, @Param("sender") long sender, @Param("requestId") String requestId, @Param("type") int type, @Param("text") String text, @Param("product") Long product);
    Optional<Long> savedMessage(@Param("conversation") long conversation, @Param("sender") long sender, @Param("requestId") String requestId);
    void changeLastMessage(@Param("conversation") long conversation, @Param("saved") long saved);
    List<Notice> notices(@Param("user") long user);
    int read(@Param("user") long user, @Param("id") long id);

}
