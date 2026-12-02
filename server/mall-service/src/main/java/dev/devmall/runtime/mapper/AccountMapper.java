package dev.devmall.runtime.mapper;

import java.sql.Timestamp;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AccountMapper {
    record User(long id, String username, String name, String password, int status, long version, Timestamp registeredAt, String role, byte[] email, byte[] phone) {}
    record UserSummary(String id, String username, String name, String role, Timestamp registeredAt, int status, byte[] email, byte[] phone) {}
    record Contact(byte[] emailCipher, byte[] emailLookup, byte[] phoneCipher, byte[] phoneLookup, String keyVersion) {}
    record Session(long id, long user, long family, int status, Timestamp expiresAt, boolean live) {}

    User findById(@Param("id") long id);
    User findByUsername(@Param("username") String username);
    User findByEmail(@Param("lookup") byte[] lookup);
    User findByPhone(@Param("lookup") byte[] lookup);
    void recordLogin(@Param("id") long id, @Param("user") Long user, @Param("ipHash") byte[] ipHash, @Param("status") int status, @Param("reason") String reason);
    void ensureCustomerRole();
    void register(@Param("id") long id, @Param("username") String username, @Param("hash") String hash, @Param("name") String name, @Param("contact") Contact contact);
    int assignRole(@Param("user") long user, @Param("role") String role);
    Long lockUser(@Param("user") long user);
    void createFamily(@Param("family") long family, @Param("user") long user, @Param("expiresAt") Timestamp expiresAt);
    void createToken(@Param("id") long id, @Param("user") long user, @Param("family") long family, @Param("hash") byte[] hash, @Param("expiresAt") Timestamp expiresAt);
    void rename(@Param("user") long user, @Param("name") String name);
    Session lockSession(@Param("hash") byte[] hash);
    void revokeFamily(@Param("family") long family);
    void consumeToken(@Param("id") long id);
    void rotateToken(@Param("id") long id, @Param("user") long user, @Param("family") long family, @Param("parent") long parent, @Param("hash") byte[] hash, @Param("expiresAt") Timestamp expiresAt);
    void revokeOwnedFamily(@Param("family") long family, @Param("user") long user);
    void revokeByToken(@Param("hash") byte[] hash);
    boolean activeFamily(@Param("family") long family, @Param("user") long user, @Param("version") long version);
    int changePassword(@Param("user") long user, @Param("version") long version, @Param("hash") String hash);
    void revokeUserFamilies(@Param("user") long user);
    List<UserSummary> users();
    Long lockManageableUser(@Param("user") long user);
    boolean isSuperAdmin(@Param("user") long user);
    void ensureStaffRole(@Param("id") long id, @Param("role") String role, @Param("label") String label);
    void deleteRoles(@Param("user") long user);
    void invalidateTokens(@Param("user") long user);
    void audit(@Param("id") long id, @Param("actor") long actor, @Param("action") String action, @Param("user") long user, @Param("traceId") String traceId);
    int setUserStatus(@Param("user") long user, @Param("status") int status);
    Integer probe();
    long countUsers();

}
