package dev.devmall.runtime.controller;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.service.RateLimitService;
import dev.devmall.runtime.service.StockInitializationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/operations/products/{product}/draft-inventory")
@PreAuthorize("hasAnyRole('OPERATOR','SUPER_ADMIN')")
public class StockInitializationController {
    public record InitialQuantity(@NotNull @Min(1) @Max(StockInitializationService.MAX_INITIAL_QUANTITY) Long quantity) {}
    private final StockInitializationService inventory;
    private final RateLimitService limits;

    public StockInitializationController(StockInitializationService inventory,RateLimitService limits){this.inventory=inventory;this.limits=limits;}

    @GetMapping
    public List<StockInitializationService.DraftInventory> draftInventory(@PathVariable String product,
                                                                           @AuthenticationPrincipal Jwt jwt) {
        limits.hit("draft-inventory-read",jwt.getSubject(),90,60);
        return inventory.draftInventory(Ids.read(product));
    }

    @PostMapping("/{sku}")
    public StockInitializationService.Receipt initialize(@AuthenticationPrincipal Jwt jwt,@PathVariable String product,
            @PathVariable String sku,@Valid @RequestBody InitialQuantity in,@RequestHeader("Idempotency-Key") String key,
            @RequestHeader("X-Request-Nonce") String nonce,@RequestHeader("X-Request-Time") long time,HttpServletRequest req) {
        long now=System.currentTimeMillis();
        if(!key.matches("[a-zA-Z0-9_-]{16,80}") || !nonce.matches("[a-zA-Z0-9_-]{16,80}")
            || time<now-300_000 || time>now+30_000) throw Fault.bad("INVALID_REQUEST_META");
        limits.hit("draft-stock-ip",req.getRemoteAddr(),60,60);
        limits.hit("draft-stock-actor",jwt.getSubject(),30,60);
        return inventory.initialize(Ids.user(jwt),Ids.read(product),Ids.read(sku),key,nonce,in.quantity());
    }
}
