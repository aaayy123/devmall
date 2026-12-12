package dev.devmall.runtime.controller;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.service.CartService;
import dev.devmall.runtime.service.OrderService;
import dev.devmall.runtime.service.RateLimitService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.TreeMap;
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
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/cart/reorders/{orderId}")
@PreAuthorize("hasRole('CUSTOMER')")
public class CartController {
    public record Item(@NotNull @Size(max = 19) String skuId, @Min(1) @Max(99) int quantity,
                       @NotNull @Pattern(regexp = "[0-9a-f]{64}") String quoteToken) {}
    public record Reorder(@NotEmpty @Size(max = 30) List<@NotNull @Valid Item> items) {}

    private final CartService cart;
    private final OrderService orders;
    private final RateLimitService limits;

    public CartController(CartService cart, OrderService orders, RateLimitService limits) {
        this.cart = cart;
        this.orders = orders;
        this.limits = limits;
    }

    @GetMapping
    public ResponseEntity<List<CartService.ReorderLine>> preview(@AuthenticationPrincipal Jwt jwt,
            @PathVariable String orderId) {
        limits.hit("cart-reorder-preview", jwt.getSubject(), 60, 60);
        var order = orders.owned(Ids.user(jwt), Ids.read(orderId));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(cart.reorderPreview(order));
    }

    @PostMapping
    public ResponseEntity<Void> reorder(@AuthenticationPrincipal Jwt jwt, @PathVariable String orderId,
            @Valid @RequestBody Reorder input, @RequestHeader("Idempotency-Key") String key,
            @RequestHeader("X-Request-Nonce") String nonce, @RequestHeader("X-Request-Time") long time) {
        long now = System.currentTimeMillis();
        if (!key.matches("[a-zA-Z0-9_-]{16,80}") || !nonce.matches("[a-zA-Z0-9_-]{16,80}")
                || time < now - 300_000 || time > now + 30_000) throw Fault.bad("INVALID_REQUEST_META");
        limits.hit("cart", jwt.getSubject(), 90, 60);
        var choices = new TreeMap<Long, CartService.ReorderChoice>();
        for (var item : input.items()) {
            var choice = new CartService.ReorderChoice(item.quantity(), item.quoteToken());
            if (choices.putIfAbsent(Ids.read(item.skuId()), choice) != null) throw Fault.bad("DUPLICATE_SKU");
        }
        cart.reorder(orders.owned(Ids.user(jwt), Ids.read(orderId)), choices, key, nonce);
        return ResponseEntity.noContent().build();
    }
}
