package dev.devmall.runtime.mapper;

import dev.devmall.runtime.service.CatalogTaxonomyService.Kind;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface CatalogTaxonomyMapper {
    record Row(long id, Long parent, String name, long sortNo, boolean active, long version) {}
    record Audit(long version, String name, long sortNo, boolean active, long actor, Timestamp created) {}

    List<Row> page(@Param("kind") Kind kind, @Param("after") long after, @Param("keyword") String keyword,
                   @Param("limit") int limit);
    List<Row> options(@Param("kind") Kind kind);
    Optional<Long> lockStore(@Param("shop") long shop);
    boolean activeRoot(@Param("parent") long parent);
    Optional<Row> lockItem(@Param("kind") Kind kind, @Param("id") long id);
    Optional<Row> findItem(@Param("kind") Kind kind, @Param("id") long id);
    List<Audit> history(@Param("shop") long shop, @Param("kind") Kind kind, @Param("id") long id,
                        @Param("before") Long before, @Param("limit") int limit);
    boolean duplicate(@Param("kind") Kind kind, @Param("row") Row row);
    int create(@Param("kind") Kind kind, @Param("row") Row row);
    int update(@Param("kind") Kind kind, @Param("row") Row row, @Param("priorVersion") long priorVersion);
    int record(@Param("kind") Kind kind, @Param("shop") long shop, @Param("actor") long actor, @Param("row") Row row);
}
