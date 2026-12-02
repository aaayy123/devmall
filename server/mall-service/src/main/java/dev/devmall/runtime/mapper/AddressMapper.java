package dev.devmall.runtime.mapper;

import dev.devmall.runtime.dto.AddressSnapshot;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AddressMapper {
    Long lockOwner(@Param("userId") long userId);
    List<AddressSnapshot> list(@Param("userId") long userId);
    Optional<AddressSnapshot> find(@Param("userId") long userId, @Param("addressId") long addressId);
    int count(@Param("userId") long userId);
    Optional<Long> defaultId(@Param("userId") long userId);
    Optional<Long> latestId(@Param("userId") long userId);
    void storeDefault(@Param("userId") long userId, @Param("addressId") long addressId);
    int removeDefault(@Param("userId") long userId, @Param("addressId") long addressId);
    void insert(@Param("userId") long userId, @Param("row") AddressSnapshot row);
    int update(@Param("userId") long userId, @Param("row") AddressSnapshot row);
    int delete(@Param("userId") long userId, @Param("addressId") long addressId);

}
