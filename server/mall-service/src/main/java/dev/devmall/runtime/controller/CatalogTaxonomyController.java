package dev.devmall.runtime.controller;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.service.CatalogTaxonomyService;
import dev.devmall.runtime.service.CatalogTaxonomyService.Kind;
import dev.devmall.runtime.service.RateLimitService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/operations/taxonomy")
@PreAuthorize("hasAnyRole('OPERATOR','SUPER_ADMIN')")
public class CatalogTaxonomyController {
    public record CreateRequest(@Size(max = 19) String parentId,
            @NotBlank @Size(max = CatalogTaxonomyService.MAX_NAME) String name,
            @Min(0) @Max(CatalogTaxonomyService.MAX_SORT) Long sortNo) {}

    public record UpdateRequest(@NotNull @Pattern(regexp = "0|[1-9][0-9]{0,18}") String version,
            @NotBlank @Size(max = CatalogTaxonomyService.MAX_NAME) String name,
            @Min(0) @Max(CatalogTaxonomyService.MAX_SORT) Long sortNo, @NotNull Boolean active) {}

    private final CatalogTaxonomyService taxonomy;
    private final RateLimitService limits;

    public CatalogTaxonomyController(CatalogTaxonomyService taxonomy, RateLimitService limits) {
        this.taxonomy = taxonomy;
        this.limits = limits;
    }

    @GetMapping("/options")
    public ResponseEntity<CatalogTaxonomyService.Options> options(@AuthenticationPrincipal Jwt jwt) {
        limits.hit("catalog-taxonomy-read", jwt.getSubject(), 120, 60);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(taxonomy.options());
    }

    @GetMapping("/{kind}")
    public ResponseEntity<CatalogTaxonomyService.Page> list(@AuthenticationPrincipal Jwt jwt, @PathVariable String kind,
            @RequestParam(required = false) String after, @RequestParam(defaultValue = "") String keyword) {
        limits.hit("catalog-taxonomy-read", jwt.getSubject(), 120, 60);
        var page = taxonomy.list(kind(kind), after == null ? 0L : Ids.read(after), keyword);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(page);
    }

    @GetMapping("/{kind}/{id}/history")
    public ResponseEntity<CatalogTaxonomyService.History> history(@AuthenticationPrincipal Jwt jwt, @PathVariable String kind,
            @PathVariable String id, @RequestParam(required = false) String before) {
        limits.hit("catalog-taxonomy-read", jwt.getSubject(), 120, 60);
        var page = taxonomy.history(kind(kind), Ids.read(id), before == null ? null : version(before));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(page);
    }

    @PostMapping("/{kind}")
    public ResponseEntity<CatalogTaxonomyService.Item> create(@AuthenticationPrincipal Jwt jwt, @PathVariable String kind,
            @Valid @RequestBody CreateRequest input, HttpServletRequest request) {
        limitWrite(jwt, request);
        var row = taxonomy.create(Ids.user(jwt), kind(kind), input.parentId() == null ? null : Ids.read(input.parentId()),
            input.name(), input.sortNo() == null ? 0 : input.sortNo());
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(row);
    }

    @PutMapping("/{kind}/{id}")
    public ResponseEntity<CatalogTaxonomyService.Item> update(@AuthenticationPrincipal Jwt jwt, @PathVariable String kind,
            @PathVariable String id, @Valid @RequestBody UpdateRequest input, HttpServletRequest request) {
        limitWrite(jwt, request);
        var row = taxonomy.update(Ids.user(jwt), kind(kind), Ids.read(id), version(input.version()),
            input.name(), input.sortNo() == null ? 0 : input.sortNo(), input.active());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(row);
    }

    private void limitWrite(Jwt jwt, HttpServletRequest request) {
        limits.hit("catalog-taxonomy-ip", request.getRemoteAddr(), 60, 60);
        limits.hit("catalog-taxonomy-actor", jwt.getSubject(), 30, 60);
    }

    private static long version(String value) {
        return "0".equals(value) ? 0L : Ids.read(value);
    }

    private static Kind kind(String route) {
        return switch (route) {
            case "categories" -> Kind.CATEGORY;
            case "brands" -> Kind.BRAND;
            default -> throw Fault.missing();
        };
    }
}
