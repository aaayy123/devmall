package dev.devmall.runtime.controller;

import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.service.RateLimitService;
import dev.devmall.runtime.service.RecentViewService;
import dev.devmall.runtime.service.RecentViewService.History;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/recent-views")
@PreAuthorize("hasRole('CUSTOMER')")
public class RecentViewController {
    private static final String ITEM = "/{product}/skus/{sku}";
    public record Preference(@NotNull Boolean enabled) {}
    private final RecentViewService views;
    private final RateLimitService limits;

    public RecentViewController(RecentViewService views, RateLimitService limits) {
        this.views = views;
        this.limits = limits;
    }

    private ResponseEntity<History> response(History history) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(history);
    }

    @GetMapping
    public ResponseEntity<History> list(@AuthenticationPrincipal Jwt jwt) {
        limits.hit("recent-read", jwt.getSubject(), 120, 60);
        return response(views.list(Ids.user(jwt)));
    }

    @PutMapping(ITEM)
    public ResponseEntity<History> record(@AuthenticationPrincipal Jwt jwt,
            @PathVariable String product, @PathVariable String sku) {
        limits.hit("recent-record", jwt.getSubject(), 90, 60);
        return response(views.record(Ids.user(jwt), Ids.read(product), Ids.read(sku)));
    }

    @DeleteMapping(ITEM)
    public ResponseEntity<History> remove(@AuthenticationPrincipal Jwt jwt,
            @PathVariable String product, @PathVariable String sku) {
        limits.hit("recent-manage", jwt.getSubject(), 60, 60);
        return response(views.remove(Ids.user(jwt), Ids.read(product), Ids.read(sku)));
    }

    @DeleteMapping
    public ResponseEntity<History> clear(@AuthenticationPrincipal Jwt jwt) {
        limits.hit("recent-manage", jwt.getSubject(), 60, 60);
        return response(views.clear(Ids.user(jwt)));
    }

    @PutMapping("/preference")
    public ResponseEntity<History> preference(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Preference input) {
        limits.hit("recent-manage", jwt.getSubject(), 60, 60);
        return response(views.preference(Ids.user(jwt), input.enabled()));
    }
}
