package dev.devmall.runtime.controller;

import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.service.GuideService;
import dev.devmall.runtime.service.RateLimitService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class GuideController {
    public record Edit(@NotNull @Min(0) Long version, @NotBlank String action, String title, String body) {}
    private final GuideService guides;
    private final RateLimitService limits;

    public GuideController(GuideService guides, RateLimitService limits) {
        this.guides = guides;
        this.limits = limits;
    }

    private <T> ResponseEntity<T> noStore(T data) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(data);
    }

    @GetMapping("/operations/assistant/guides/{topic}")
    @PreAuthorize("hasAnyRole('OPERATOR','SUPER_ADMIN')")
    public ResponseEntity<GuideService.Editor> editor(@AuthenticationPrincipal Jwt jwt, @PathVariable String topic) {
        limits.hit("guide-editor", jwt.getSubject(), 90, 60);
        return noStore(guides.editor(topic));
    }

    @PutMapping("/operations/assistant/guides/{topic}")
    @PreAuthorize("hasAnyRole('OPERATOR','SUPER_ADMIN')")
    public ResponseEntity<GuideService.Editor> edit(@AuthenticationPrincipal Jwt jwt, @PathVariable String topic,
                                                    @Valid @RequestBody Edit input) {
        limits.hit("guide-edit", jwt.getSubject(), 40, 60);
        return noStore(guides.save(Ids.user(jwt), topic, input.version(), input.action(), input.title(), input.body()));
    }

    @GetMapping("/operations/assistant/feedback")
    @PreAuthorize("hasAnyRole('OPERATOR','SUPER_ADMIN')")
    public ResponseEntity<List<GuideService.Feedback>> feedback(@AuthenticationPrincipal Jwt jwt,
                                                               @RequestParam(defaultValue="7") int days) {
        limits.hit("guide-feedback", jwt.getSubject(), 60, 60);
        return noStore(guides.feedback(days));
    }

    @GetMapping("/support/chat/{conversation}/suggestion")
    @PreAuthorize("hasAnyRole('SUPPORT','SUPER_ADMIN')")
    public ResponseEntity<GuideService.Draft> draft(@AuthenticationPrincipal Jwt jwt, @PathVariable String conversation) {
        limits.hit("guide-suggest", jwt.getSubject(), 45, 60);
        return noStore(guides.suggest(Ids.read(conversation)));
    }
}
