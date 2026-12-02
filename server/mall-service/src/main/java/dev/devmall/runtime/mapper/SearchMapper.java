package dev.devmall.runtime.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface SearchMapper {

    List<String> hot();

}
