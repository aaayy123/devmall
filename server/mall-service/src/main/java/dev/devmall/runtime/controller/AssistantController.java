package dev.devmall.runtime.controller;

import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.service.AssistantService;
import dev.devmall.runtime.service.RateLimitService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/assistant")
@PreAuthorize("hasRole('CUSTOMER')")
public class AssistantController {
    public record Question(@NotBlank @Size(max=300) String question, boolean useModel, String refineAnswerId) {}
    public record Feedback(@Min(1) @Max(2) int rating, String reason) {}
    private final AssistantService assistant;
    private final RateLimitService limits;

    public AssistantController(AssistantService assistant, RateLimitService limits) {
        this.assistant = assistant;
        this.limits = limits;
    }

    @GetMapping("/history")
    public ResponseEntity<AssistantService.History> history(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(required=false) String before) {
        limits.hit("assistant-history", jwt.getSubject(), 60, 60);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(assistant.history(Ids.user(jwt), before == null ? null : Ids.read(before)));
    }

    @DeleteMapping("/history")
    public ResponseEntity<Void> clear(@AuthenticationPrincipal Jwt jwt, @RequestParam String latest) {
        limits.hit("assistant-clear", jwt.getSubject(), 6, 60);
        assistant.clear(Ids.user(jwt), Ids.read(latest));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/questions")
    public ResponseEntity<AssistantService.Result> ask(@AuthenticationPrincipal Jwt jwt,
            @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody Question input) {
        limits.hit("assistant-questions", jwt.getSubject(), 15, 60);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(assistant.ask(Ids.user(jwt), key, input.question(), input.useModel(),
                input.refineAnswerId() == null ? null : Ids.read(input.refineAnswerId())));
    }

    @PutMapping("/answers/{id}/rating")
    public ResponseEntity<Void> rate(@AuthenticationPrincipal Jwt jwt, @PathVariable String id,
            @Valid @RequestBody Feedback input) {
        limits.hit("assistant-rating", jwt.getSubject(), 40, 60);
        assistant.rate(Ids.user(jwt), Ids.read(id), input.rating(), input.reason());
        return ResponseEntity.noContent().build();
    }
}
