package dev.devmall.runtime.controller;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.service.OrderReviewService;
import dev.devmall.runtime.service.OrderReviewService.Status;
import dev.devmall.runtime.service.RateLimitService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class OrderReviewController {
    public record Submission(@NotNull @Min(1) @Max(5) Integer rating,
                             @NotBlank @Size(max = OrderReviewService.MAX_CONTENT) String content) {}
    public record Decision(@NotNull Boolean approved, @Size(max = OrderReviewService.MAX_NOTE) String note) {}

    private final OrderReviewService service;
    private final RateLimitService limits;

    public OrderReviewController(OrderReviewService service, RateLimitService limits) {
        this.service = service;
        this.limits = limits;
    }

    @GetMapping("/orders/{order}/reviews")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<List<OrderReviewService.Review>> mine(@AuthenticationPrincipal Jwt jwt, @PathVariable String order) {
        limits.hit("order-review-read", jwt.getSubject(), 120, 60);
        return response(service.mine(Ids.user(jwt), Ids.read(order)));
    }

    @PutMapping("/orders/{order}/reviews/{sku}")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<OrderReviewService.Review> submit(@AuthenticationPrincipal Jwt jwt, @PathVariable String order,
            @PathVariable String sku, @Valid @RequestBody Submission input) {
        limits.hit("order-review-write", jwt.getSubject(), 30, 60);
        return response(service.submit(Ids.user(jwt), Ids.read(order), Ids.read(sku), input.rating(), input.content()));
    }

    @GetMapping("/operations/reviews")
    @PreAuthorize("hasAnyRole('OPERATOR','SUPER_ADMIN')")
    public ResponseEntity<OrderReviewService.Queue> queue(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "PENDING") String status, @RequestParam(required = false) String orderId,
            @RequestParam(required = false) String before) {
        limits.hit("order-review-read", jwt.getSubject(), 120, 60);
        Status filter;
        try {
            filter = Status.valueOf(status);
        } catch (IllegalArgumentException invalid) {
            throw Fault.bad("INVALID_INPUT");
        }
        return response(service.queue(filter, optionalId(orderId), optionalId(before)));
    }

    @PutMapping("/operations/reviews/{id}/decision")
    @PreAuthorize("hasAnyRole('OPERATOR','SUPER_ADMIN')")
    public ResponseEntity<OrderReviewService.Review> decide(@AuthenticationPrincipal Jwt jwt, @PathVariable String id,
            @Valid @RequestBody Decision input) {
        limits.hit("order-review-decision", jwt.getSubject(), 60, 60);
        return response(service.decide(Ids.user(jwt), Ids.read(id), input.approved(), input.note()));
    }

    @GetMapping("/catalog/products/{product}/reviews")
    public ResponseEntity<OrderReviewService.PublicPage> published(@PathVariable String product,
            @RequestParam(required = false) String sku, @RequestParam(required = false) Integer rating,
            @RequestParam(required = false) String before, HttpServletRequest request) {
        limits.hit("product-review-read", request.getRemoteAddr(), 180, 60);
        return response(service.published(Ids.read(product), optionalId(sku), rating, optionalId(before)));
    }

    private static Long optionalId(String value) {
        return value == null ? null : Ids.read(value);
    }

    private static <T> ResponseEntity<T> response(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
