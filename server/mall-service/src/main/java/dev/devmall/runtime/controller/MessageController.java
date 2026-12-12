package dev.devmall.runtime.controller;

import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.service.MessageService;
import dev.devmall.runtime.service.RateLimitService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import dev.devmall.runtime.dto.MessageInput;
import java.util.*;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class MessageController {
    private final MessageService messages;
    private final RateLimitService limits;
    public MessageController(MessageService messages,RateLimitService limits){this.messages=messages;this.limits=limits;}
    @GetMapping("/shop-chat/{shop}") @PreAuthorize("hasRole('CUSTOMER')")
    public List<MessageService.Entry> buyer(@AuthenticationPrincipal Jwt jwt,@PathVariable String shop){
        return messages.buyer(Ids.user(jwt),Ids.read(shop));
    }
    @PostMapping("/shop-chat/{shop}") @PreAuthorize("hasRole('CUSTOMER')")
    public List<MessageService.Entry> buyerSend(@AuthenticationPrincipal Jwt jwt,@PathVariable String shop,@Valid @RequestBody MessageInput in,HttpServletRequest req){
        limits.hit("chat-ip",req.getRemoteAddr(),100,60);
        limits.hit("chat-user",jwt.getSubject(),35,60);
        return messages.buyerSend(Ids.user(jwt),Ids.read(shop),in);
    }
    @GetMapping("/merchant/chat") @PreAuthorize("hasRole('MERCHANT')")
    public List<MessageService.Thread> merchant(@AuthenticationPrincipal Jwt jwt){return messages.merchant(Ids.user(jwt));}
    @PostMapping("/merchant/chat/{id}") @PreAuthorize("hasRole('MERCHANT')")
    public List<MessageService.Thread> merchantSend(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,@Valid @RequestBody MessageInput in,HttpServletRequest req){
        limits.hit("chat-ip",req.getRemoteAddr(),100,60);
        limits.hit("chat-user",jwt.getSubject(),35,60);
        return messages.merchantSend(Ids.user(jwt),Ids.read(id),in);
    }
    @GetMapping("/support/chat") @PreAuthorize("hasAnyRole('SUPPORT','SUPER_ADMIN')")
    public List<MessageService.Thread> support(){return messages.support();}
    @PostMapping("/support/chat/{id}") @PreAuthorize("hasAnyRole('SUPPORT','SUPER_ADMIN')")
    public List<MessageService.Thread> supportSend(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,@Valid @RequestBody MessageInput in,HttpServletRequest req){
        limits.hit("chat-ip",req.getRemoteAddr(),100,60);
        limits.hit("chat-user",jwt.getSubject(),35,60);
        return messages.supportSend(Ids.user(jwt),Ids.read(id),in);
    }
    @GetMapping("/notifications")
    ResponseEntity<List<MessageService.Notice>> notifications(@AuthenticationPrincipal Jwt jwt) {
        var notices = messages.notices(Ids.user(jwt), "CUSTOMER".equals(jwt.getClaimAsString("role")));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(notices);
    }
    @PutMapping("/notifications/{id}/read")
    ResponseEntity<Void> read(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
        messages.read(Ids.user(jwt), "CUSTOMER".equals(jwt.getClaimAsString("role")), id);
        return ResponseEntity.noContent().build();
    }
    @GetMapping("/favorites") @PreAuthorize("hasRole('CUSTOMER')")
    public List<String> favorites(@AuthenticationPrincipal Jwt jwt){return messages.favorites(Ids.user(jwt));}
    @PutMapping("/favorites/{id}") @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<Void> favorite(@AuthenticationPrincipal Jwt jwt,@PathVariable String id){
        messages.favorite(Ids.user(jwt),Ids.read(id),true);return ResponseEntity.noContent().build();
    }
    @DeleteMapping("/favorites/{id}") @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<Void> unFavorite(@AuthenticationPrincipal Jwt jwt,@PathVariable String id){
        messages.favorite(Ids.user(jwt),Ids.read(id),false);return ResponseEntity.noContent().build();
    }
}
