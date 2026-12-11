package dev.devmall.runtime.controller;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.service.OrderAfterSaleService;
import dev.devmall.runtime.service.OrderAfterSaleService.Reason;
import dev.devmall.runtime.service.OrderAfterSaleService.Status;
import dev.devmall.runtime.service.RateLimitService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class OrderAfterSaleController {
    public record Apply(@NotBlank @Size(max = 16) String reason,
                        @NotBlank @Size(max = OrderAfterSaleService.MAX_DESCRIPTION) String description) {}
    public record Decision(@NotNull Boolean approved,
                           @NotBlank @Size(max = OrderAfterSaleService.MAX_DESCRIPTION) String note) {}
    public record Completion(@NotBlank @Size(max = OrderAfterSaleService.MAX_DESCRIPTION) String note) {}

    private final OrderAfterSaleService service;
    private final RateLimitService limits;

    public OrderAfterSaleController(OrderAfterSaleService service, RateLimitService limits) {
        this.service = service;
        this.limits = limits;
    }

    @GetMapping("/orders/{order}/after-sales")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<OrderAfterSaleService.CustomerPage> customerPage(@AuthenticationPrincipal Jwt jwt,
            @PathVariable String order, @RequestParam(required = false) String before) {
        limitRead(jwt);
        return response(service.customerPage(Ids.user(jwt), Ids.read(order), optionalId(before)));
    }

    @GetMapping("/orders/{order}/after-sales/{id}")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<OrderAfterSaleService.Detail> customerDetail(@AuthenticationPrincipal Jwt jwt,
            @PathVariable String order, @PathVariable String id) {
        limitRead(jwt);
        return response(service.customerDetail(Ids.user(jwt), Ids.read(order), Ids.read(id)));
    }

    @PostMapping("/orders/{order}/after-sales")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<OrderAfterSaleService.Item> submit(@AuthenticationPrincipal Jwt jwt, @PathVariable String order,
            @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody Apply input, HttpServletRequest request) {
        if (!key.matches("[a-zA-Z0-9_-]{16,80}")) throw Fault.bad("INVALID_REQUEST_META");
        limitWrite(jwt, request);
        return response(service.submit(Ids.user(jwt), Ids.read(order), key, readEnum(Reason.class, input.reason()), input.description()));
    }

    @PostMapping("/orders/{order}/after-sales/{id}/withdraw")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<OrderAfterSaleService.Item> withdraw(@AuthenticationPrincipal Jwt jwt, @PathVariable String order,
            @PathVariable String id, HttpServletRequest request) {
        limitWrite(jwt, request);
        return response(service.withdraw(Ids.user(jwt), Ids.read(order), Ids.read(id)));
    }

    @GetMapping("/operations/after-sales")
    @PreAuthorize("hasAnyRole('OPERATOR','SUPER_ADMIN')")
    public ResponseEntity<OrderAfterSaleService.Page> operations(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) String status, @RequestParam(required = false) String orderId,
            @RequestParam(required = false) String before) {
        return queue(jwt, status, orderId, before);
    }

    @GetMapping("/support/after-sales")
    @PreAuthorize("hasAnyRole('SUPPORT','SUPER_ADMIN')")
    public ResponseEntity<OrderAfterSaleService.Page> support(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) String status, @RequestParam(required = false) String orderId,
            @RequestParam(required = false) String before) {
        return queue(jwt, status, orderId, before);
    }

    @GetMapping("/operations/after-sales/{id}")
    @PreAuthorize("hasAnyRole('OPERATOR','SUPER_ADMIN')")
    public ResponseEntity<OrderAfterSaleService.Detail> operationsDetail(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
        return staffDetail(jwt, id);
    }

    @GetMapping("/support/after-sales/{id}")
    @PreAuthorize("hasAnyRole('SUPPORT','SUPER_ADMIN')")
    public ResponseEntity<OrderAfterSaleService.Detail> supportDetail(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
        return staffDetail(jwt, id);
    }

    @PostMapping("/operations/after-sales/{id}/review")
    @PreAuthorize("hasAnyRole('OPERATOR','SUPER_ADMIN')")
    public ResponseEntity<OrderAfterSaleService.Item> review(@AuthenticationPrincipal Jwt jwt, @PathVariable String id,
            @Valid @RequestBody Decision decision, HttpServletRequest request) {
        limitWrite(jwt, request);
        return response(service.review(Ids.user(jwt), Ids.read(id), decision.approved(), decision.note()));
    }

    @PostMapping("/operations/after-sales/{id}/complete")
    @PreAuthorize("hasAnyRole('OPERATOR','SUPER_ADMIN')")
    public ResponseEntity<OrderAfterSaleService.Item> complete(@AuthenticationPrincipal Jwt jwt, @PathVariable String id,
            @Valid @RequestBody Completion completion, HttpServletRequest request) {
        limitWrite(jwt, request);
        return response(service.complete(Ids.user(jwt), Ids.read(id), completion.note()));
    }

    private ResponseEntity<OrderAfterSaleService.Page> queue(Jwt jwt, String status, String order, String before) {
        limitRead(jwt);
        return response(service.staffPage(status == null ? null : readEnum(Status.class, status), optionalId(order), optionalId(before)));
    }

    private ResponseEntity<OrderAfterSaleService.Detail> staffDetail(Jwt jwt, String id) {
        limitRead(jwt);
        return response(service.staffDetail(Ids.read(id)));
    }

    private void limitRead(Jwt jwt) {
        limits.hit("after-sale-read", jwt.getSubject(), 120, 60);
    }

    private void limitWrite(Jwt jwt, HttpServletRequest request) {
        limits.hit("after-sale-ip", request.getRemoteAddr(), 60, 60);
        limits.hit("after-sale-actor", jwt.getSubject(), 30, 60);
    }

    private static Long optionalId(String value) {
        return value == null ? null : Ids.read(value);
    }

    private static <E extends Enum<E>> E readEnum(Class<E> type, String value) {
        try { return Enum.valueOf(type, value); }
        catch (IllegalArgumentException error) { throw Fault.bad("INVALID_INPUT"); }
    }

    private static <T> ResponseEntity<T> response(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
