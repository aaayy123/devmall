package dev.devmall.runtime.controller;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.service.CatalogPublicationService;
import dev.devmall.runtime.service.RateLimitService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/operations/products/{product}/publish")
public class CatalogPublicationController {
    private final CatalogPublicationService publication;
    private final RateLimitService limits;

    public CatalogPublicationController(CatalogPublicationService publication,RateLimitService limits){
        this.publication=publication;this.limits=limits;
    }

    @PostMapping @PreAuthorize("hasAnyRole('OPERATOR','SUPER_ADMIN')")
    public CatalogPublicationService.Receipt publish(@AuthenticationPrincipal Jwt jwt,@PathVariable String product,
            @RequestHeader("Idempotency-Key") String key,@RequestHeader("X-Request-Nonce") String nonce,
            @RequestHeader("X-Request-Time") long time,HttpServletRequest req) {
        long now=System.currentTimeMillis();
        if(!key.matches("[a-zA-Z0-9_-]{16,80}") || !nonce.matches("[a-zA-Z0-9_-]{16,80}")
            || time<now-300_000 || time>now+30_000) throw Fault.bad("INVALID_REQUEST_META");
        limits.hit("publish-draft-ip",req.getRemoteAddr(),60,60);
        limits.hit("publish-draft-actor",jwt.getSubject(),30,60);
        return publication.publish(Ids.user(jwt),Ids.read(product),key,nonce);
    }
}
