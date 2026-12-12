package dev.devmall.runtime.controller;

import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.service.OrderPickingService;
import dev.devmall.runtime.service.RateLimitService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class OrderPickingController {
    public record Selection(@NotEmpty @Size(max = OrderPickingService.LIMIT)
                            List<@NotBlank @Size(max = 19) String> orderIds) {}

    private final OrderPickingService picking;
    private final RateLimitService limits;

    public OrderPickingController(OrderPickingService picking, RateLimitService limits) {
        this.picking = picking;
        this.limits = limits;
    }

    @PostMapping("/api/v1/operations/orders/picking-list")
    @PreAuthorize("hasAnyRole('OPERATOR','SUPER_ADMIN')")
    public ResponseEntity<OrderPickingService.Preview> preview(@AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody Selection selection) {
        limits.hit("order-picking", jwt.getSubject(), 60, 60);
        var ids = selection.orderIds().stream().map(Ids::read).toList();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(picking.preview(ids));
    }
}
