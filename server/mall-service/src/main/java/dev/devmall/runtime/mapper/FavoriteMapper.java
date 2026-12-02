package dev.devmall.runtime.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface FavoriteMapper {

    List<String> list(@Param("user") long user);
    void insert(@Param("id") long id, @Param("user") long user, @Param("product") long product);
    void delete(@Param("user") long user, @Param("product") long product);

}
