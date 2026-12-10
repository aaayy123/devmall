package dev.devmall.runtime.controller;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.service.CatalogDraftService;
import dev.devmall.runtime.service.RateLimitService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/operations/products")
public class CatalogDraftController {
    public record DraftRequest(@NotBlank @Size(max=19) String categoryId,@Size(max=19) String brandId,
                               @NotBlank @Size(max=128) String name,
                               @NotNull @Size(max=255) String summary,@NotBlank @Size(max=128) String spec,
                               @NotNull @Min(1) @Max(CatalogDraftService.MAX_CENTS) Long saleCents,
                               @NotNull @Min(1) @Max(CatalogDraftService.MAX_CENTS) Long listCents) {}
    private final CatalogDraftService drafts;
    private final RateLimitService limits;

    public CatalogDraftController(CatalogDraftService drafts,RateLimitService limits){this.drafts=drafts;this.limits=limits;}

    @PostMapping("/drafts") @PreAuthorize("hasAnyRole('OPERATOR','SUPER_ADMIN')")
    public CatalogDraftService.DraftCreated create(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody DraftRequest in,
            @RequestHeader("Idempotency-Key") String key,@RequestHeader("X-Request-Nonce") String nonce,
            @RequestHeader("X-Request-Time") long time,HttpServletRequest request) {
        long now=System.currentTimeMillis();
        if(!key.matches("[a-zA-Z0-9_-]{16,80}") || !nonce.matches("[a-zA-Z0-9_-]{16,80}")
            || time<now-300_000 || time>now+30_000) throw Fault.bad("INVALID_REQUEST_META");
        limits.hit("catalog-draft-ip",request.getRemoteAddr(),60,60);
        limits.hit("catalog-draft-actor",jwt.getSubject(),30,60);
        return drafts.create(Ids.user(jwt),key,nonce,new CatalogDraftService.DraftInput(Ids.read(in.categoryId()),
            in.brandId()==null?null:Ids.read(in.brandId()),in.name(),in.summary(),in.spec(),in.saleCents(),in.listCents()));
    }
}
