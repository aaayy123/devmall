package dev.devmall.runtime.mapper;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AssistantMapper {
    record Turn(long id, byte[] question, byte[] answer, byte[] requestHash, Integer rating, String reason, Timestamp time) {}
    record Pair(long user, long session, long questionId, long answerId, byte[] key, byte[] hash,
                byte[] question, byte[] answer, int input, int output) {}
    record Log(long id, long user, long session, String model, long inputTokens, long outputTokens,
               long elapsed, int status, String trace) {}

    int ensureSession(@Param("user") long user, @Param("id") long id);
    long lockSession(@Param("user") long user);
    Optional<Turn> replay(@Param("user") long user, @Param("key") byte[] key);
    Optional<Turn> findAnswer(@Param("user") long user, @Param("id") long id);
    List<Turn> recent(@Param("user") long user, @Param("before") Long before);
    Optional<Long> latest(@Param("user") long user, @Param("session") long session);
    int clearFeedback(@Param("user") long user, @Param("session") long session);
    int eraseMessages(@Param("user") long user, @Param("session") long session);
    int used(@Param("user") long user);
    long tokenBalance(@Param("user") long user);
    int charge(@Param("user") long user, @Param("tokens") int tokens);
    int save(Pair pair);
    int log(Log log);
    boolean ownsAnswer(@Param("user") long user, @Param("message") long message);
    int rate(@Param("id") long id, @Param("user") long user, @Param("message") long message,
             @Param("rating") int rating, @Param("reason") String reason, @Param("shop") long shop);
}
