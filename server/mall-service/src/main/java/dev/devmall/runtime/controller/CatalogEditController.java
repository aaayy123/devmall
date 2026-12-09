package dev.devmall.runtime.controller;

import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.service.CatalogDraftService;
import dev.devmall.runtime.service.CatalogEditService;
import dev.devmall.runtime.service.RateLimitService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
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
@RequestMapping("/api/v1/operations/products/{product}/editor")
@PreAuthorize("hasAnyRole('OPERATOR','SUPER_ADMIN')")
public class CatalogEditController {
    public record VariantRequest(@Size(max = 19) String id, @Size(max = 128) String spec,
        @NotNull @Min(1) @Max(CatalogDraftService.MAX_CENTS) Long saleCents,
        @NotNull @Min(1) @Max(CatalogDraftService.MAX_CENTS) Long listCents) {}

    public record EditRequest(@NotNull @Pattern(regexp = "0|[1-9][0-9]{0,18}") String version,
        @NotBlank @Size(max = 19) String categoryId, @Size(max = 19) String brandId,
        @NotBlank @Size(max = 128) String name, @NotNull @Size(max = 255) String summary,
        @NotNull @Size(max = CatalogEditService.PAGE_SIZE) List<@NotNull @Valid VariantRequest> variants) {}

    private final CatalogEditService editor;
    private final RateLimitService limits;

    public CatalogEditController(CatalogEditService editor, RateLimitService limits) {
        this.editor = editor;
        this.limits = limits;
    }

    @GetMapping
    public ResponseEntity<CatalogEditService.Editor> read(@PathVariable String product,
            @RequestParam(required = false) String afterSku) {
        var view = editor.read(Ids.read(product), afterSku == null ? 0L : Ids.read(afterSku));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(view);
    }

    @PutMapping
    public CatalogEditService.Saved save(@AuthenticationPrincipal Jwt jwt, @PathVariable String product,
            @Valid @RequestBody EditRequest input, HttpServletRequest request) {
        limits.hit("catalog-edit-ip", request.getRemoteAddr(), 60, 60);
        limits.hit("catalog-edit-actor", jwt.getSubject(), 30, 60);
        var variants = input.variants().stream().map(v -> new CatalogEditService.VariantEdit(v.id() == null ? null : Ids.read(v.id()),
            v.spec(), v.saleCents(), v.listCents())).toList();
        var edit = new CatalogEditService.Edit("0".equals(input.version()) ? 0L : Ids.read(input.version()),
            Ids.read(input.categoryId()), input.brandId() == null ? null : Ids.read(input.brandId()),
            input.name(), input.summary(), variants);
        return editor.save(Ids.user(jwt), Ids.read(product), edit);
    }
}
