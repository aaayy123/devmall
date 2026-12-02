package dev.devmall.runtime.controller;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.service.AccountService;
import dev.devmall.runtime.service.AddressService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Duration;
import java.util.List;
import org.springframework.http.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class AccountController {
    public record Credential(@Size(max=100) String username,@Size(max=254) String email,@Size(max=32) String phone,
                             @NotBlank @Size(max=128) String password) {}
    public record Register(@NotBlank @Size(max=60) String nickname,@Size(max=100) String username,
                           @Size(max=254) String email,@Size(max=32) String phone,
                           @NotBlank @Size(max=100) String password) {}
    public record Rename(@NotBlank @Size(max=60) String nickname) {}
    public record Access(String accessToken,AccountService.AccountView account) {}
    public record StatusChange(@NotNull Boolean enabled) {}
    public record PasswordChange(@NotBlank @Size(max=128) String currentPassword,@NotBlank @Size(max=100) String newPassword) {}

    private final AccountService accounts;
    private final AddressService addresses;
    private final boolean secure;
    public AccountController(AccountService accounts,AddressService addresses,@Value("${DEVMALL_COOKIE_SECURE:true}") boolean secure) {
        this.accounts=accounts;this.addresses=addresses;
        this.secure=secure;
    }
    private void cookieGuard(HttpServletRequest request) {
        if (!"1".equals(request.getHeader("X-DevMall-Session")) ||
            "cross-site".equals(request.getHeader("Sec-Fetch-Site"))) throw new Fault(403,"FORBIDDEN");
        // Spring CORS validates a present Origin from browsers before this controller.
    }
    private ResponseCookie cookie(String value,int maxAge) {
        return ResponseCookie.from("dm_refresh",value).httpOnly(true).secure(secure).sameSite("Strict")
            .path("/api/v1/auth").maxAge(maxAge==0?Duration.ZERO:Duration.ofDays(7)).build();
    }
    private ResponseEntity<Access> token(AccountService.Tokens t) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .header(HttpHeaders.SET_COOKIE,cookie(t.refresh(),7).toString()).body(new Access(t.accessToken(),t.account()));
    }
    @PostMapping("/auth/login")
    public ResponseEntity<Access> login(@Valid @RequestBody Credential in,HttpServletRequest req) {
        cookieGuard(req);
        return token(accounts.login(in.username(),in.email(),in.phone(),in.password(),req.getRemoteAddr()));
    }
    @GetMapping("/auth/registration-options")
    public ResponseEntity<AccountService.RegistrationOptions> registrationOptions() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(accounts.registrationOptions());
    }
    @PostMapping("/auth/register")
    public ResponseEntity<Void> register(@Valid @RequestBody Register in,HttpServletRequest req) {
        cookieGuard(req);
        accounts.register(in.nickname(),in.username(),in.email(),in.phone(),in.password(),req.getRemoteAddr());
        return ResponseEntity.accepted().build();
    }
    @PostMapping("/auth/refresh")
    public ResponseEntity<Access> refresh(@CookieValue(name="dm_refresh",required=false) String refresh,HttpServletRequest req) {
        cookieGuard(req);
        return token(accounts.refresh(refresh,req.getRemoteAddr()));
    }
    @PostMapping("/auth/logout")
    public ResponseEntity<Void> logout(@CookieValue(name="dm_refresh",required=false) String refresh,@AuthenticationPrincipal Jwt jwt,HttpServletRequest req) {
        cookieGuard(req);
        accounts.logout(refresh,jwt);
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE,cookie("",0).toString()).build();
    }
    @GetMapping("/account") AccountService.AccountView account(@AuthenticationPrincipal Jwt jwt) { return accounts.account(Ids.user(jwt)); }
    @PatchMapping("/account") AccountService.AccountView rename(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Rename in) {
        return accounts.rename(Ids.user(jwt),in.nickname());
    }
    @PostMapping("/account/password")
    public ResponseEntity<Void> password(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody PasswordChange in,HttpServletRequest req) {
        cookieGuard(req);
        accounts.changePassword(Ids.user(jwt),in.currentPassword(),in.newPassword());
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE,cookie("",0).toString()).build();
    }
    @GetMapping("/addresses") @PreAuthorize("hasRole('CUSTOMER')")
    public List<AddressService.View> addresses(@AuthenticationPrincipal Jwt jwt) { return addresses.list(Ids.user(jwt)); }
    @PostMapping("/addresses") @PreAuthorize("hasRole('CUSTOMER')")
    public AddressService.View addAddress(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody AddressService.Input in) {
        return addresses.add(Ids.user(jwt),in);
    }
    @DeleteMapping("/addresses/{id}") @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<Void> deleteAddress(@AuthenticationPrincipal Jwt jwt,@PathVariable String id) {
        addresses.delete(Ids.user(jwt),Ids.read(id));return ResponseEntity.noContent().build();
    }
    @PutMapping("/addresses/{id}") @PreAuthorize("hasRole('CUSTOMER')")
    public AddressService.View updateAddress(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,@Valid @RequestBody AddressService.Input in){
        return addresses.update(Ids.user(jwt),Ids.read(id),in);
    }
    @PutMapping("/addresses/{id}/default") @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<Void> defaultAddress(@AuthenticationPrincipal Jwt jwt,@PathVariable String id){
        addresses.makeDefault(Ids.user(jwt),Ids.read(id));return ResponseEntity.noContent().build();
    }
    @GetMapping("/admin/users") @PreAuthorize("hasRole('SUPER_ADMIN')")
    public List<AccountService.AccountView> users() { return accounts.users(); }
    @PatchMapping("/admin/users/{id}/status") @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<Void> status(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,@Valid @RequestBody StatusChange edit) {
        accounts.userStatus(Ids.user(jwt),Ids.read(id),edit.enabled());
        return ResponseEntity.noContent().build();
    }
    public record StaffRole(@NotBlank @Pattern(regexp="CUSTOMER|OPERATOR|SUPPORT") String role) {}
    @PatchMapping("/admin/users/{id}/staff-role") @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<Void> staffRole(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,@Valid @RequestBody StaffRole in){
        accounts.staffRole(Ids.user(jwt),Ids.read(id),in.role());return ResponseEntity.noContent().build();
    }
}
