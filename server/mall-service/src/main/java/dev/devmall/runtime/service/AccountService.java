package dev.devmall.runtime.service;

import java.util.List;
import org.springframework.security.oauth2.jwt.Jwt;

public interface AccountService {
    record AccountView(String id,String username,String name,String role,long registeredAt,String shopId,int status,
                       String maskedEmail,String maskedPhone) {}
    record Tokens(String accessToken,String refresh,AccountView account) {}
    record RegistrationOptions(List<String> channels) {}

    Tokens login(String username,String email,String phone,String password,String ip);
    RegistrationOptions registrationOptions();
    void register(String rawName,String username,String email,String phone,String password,String ip);
    AccountView account(long userId);
    AccountView rename(long userId,String name);
    Tokens refresh(String token,String ip);
    void logout(String refresh, Jwt jwt);
    boolean active(Jwt jwt);
    void changePassword(long id,String current,String next);
    List<AccountView> users();
    void staffRole(long admin,long user,String role);
    void userStatus(long admin,long user,boolean enabled);
}
