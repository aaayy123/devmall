package dev.devmall.runtime.service;

import dev.devmall.runtime.dto.AddressSnapshot;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public interface AddressService {
    record Input(@NotBlank @Size(max=60) String recipient, @NotBlank @Pattern(regexp="[+0-9][0-9]{6,17}") String phone,
                        @NotBlank @Size(min=4,max=200) String address) {}
    record View(String id, String recipient, String phone, String address, boolean isDefault) {}

    List<View> list(long user);
    AddressSnapshot one(long user,long id);
    View maskSnapshot(long user,AddressSnapshot snapshot);
    View add(long user,Input in);
    void delete(long user,long id);
    View update(long user,long id,Input in);
    void makeDefault(long user,long id);
}
