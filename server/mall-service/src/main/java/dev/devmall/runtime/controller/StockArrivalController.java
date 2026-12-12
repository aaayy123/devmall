package dev.devmall.runtime.controller;

import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.service.RateLimitService;
import dev.devmall.runtime.service.StockArrivalService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/products")
@PreAuthorize("hasRole('CUSTOMER')")
public class StockArrivalController {
    private static final String ARRIVAL = "/{product}/skus/{sku}/arrival";
    private final StockArrivalService arrivals;
    private final RateLimitService limits;

    public StockArrivalController(StockArrivalService arrivals, RateLimitService limits) {
        this.arrivals = arrivals;
        this.limits = limits;
    }

    @GetMapping(ARRIVAL)
    public ResponseEntity<StockArrivalService.State> state(@AuthenticationPrincipal Jwt jwt,
            @PathVariable String product, @PathVariable String sku) {
        limits.hit("arrival-read", jwt.getSubject(), 120, 60);
        return privateResponse(arrivals.state(Ids.user(jwt), Ids.read(product), Ids.read(sku)));
    }

    @PutMapping(ARRIVAL)
    public ResponseEntity<StockArrivalService.State> subscribe(@AuthenticationPrincipal Jwt jwt,
            @PathVariable String product, @PathVariable String sku) {
        limits.hit("arrival-write", jwt.getSubject(), 30, 60);
        return privateResponse(arrivals.subscribe(Ids.user(jwt), Ids.read(product), Ids.read(sku)));
    }

    @DeleteMapping(ARRIVAL)
    public ResponseEntity<StockArrivalService.State> cancel(@AuthenticationPrincipal Jwt jwt,
            @PathVariable String product, @PathVariable String sku, @RequestParam(required = false) String subscription) {
        limits.hit("arrival-write", jwt.getSubject(), 30, 60);
        return privateResponse(arrivals.cancel(Ids.user(jwt), Ids.read(product), Ids.read(sku),
            subscription == null ? null : Ids.read(subscription)));
    }

    @GetMapping("/arrival-subscriptions")
    public ResponseEntity<StockArrivalService.Page> waiting(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) String before) {
        limits.hit("arrival-read", jwt.getSubject(), 120, 60);
        return privateResponse(arrivals.waiting(Ids.user(jwt), before == null ? null : Ids.read(before)));
    }

    private static <T> ResponseEntity<T> privateResponse(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
