package dev.devmall.runtime.controller;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.service.PlatformReadService;
import dev.devmall.runtime.service.CartService;
import dev.devmall.runtime.service.CatalogService;
import dev.devmall.runtime.service.RateLimitService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class CatalogController {
    public record Quantity(@NotNull @Min(1) @Max(99) Integer quantity) {}
    public record CartSelection(@NotNull Boolean checked) {}
    public record GuestLine(@NotBlank @Size(max=19) String skuId,@NotNull @Min(1) @Max(99) Integer quantity) {}
    public record GuestMerge(@NotBlank @Pattern(regexp="[a-zA-Z0-9_-]{16,80}") String key,
                  @NotEmpty @Size(max=50) List<@NotNull @Valid GuestLine> lines) {}
    public record MergeView(List<CartService.Line> items,List<String> unavailable) {}
    public record Visibility(@NotNull Boolean visible) {}
    private final CatalogService catalog;
    private final CartService cart;
    private final RateLimitService limits;
    private final PlatformReadService platform;
    public CatalogController(CatalogService catalog,CartService cart,RateLimitService limits,PlatformReadService platform){
        this.catalog=catalog;this.cart=cart;this.limits=limits;this.platform=platform;
    }
    @GetMapping("/health") public Map<String,String> health(){return platform.health();}
    @GetMapping("/catalog") CatalogService.Store catalog(@RequestParam(required=false) String q){return catalog.store(q);}
    @GetMapping("/catalog/products")
    public CatalogService.ProductPage search(@RequestParam(required=false) String q,@RequestParam(required=false) String category,
        @RequestParam(required=false) String shop,@RequestParam(defaultValue="false") boolean recent,
        @RequestParam(required=false) String brand,@RequestParam(required=false) Long minCents,
        @RequestParam(required=false) Long maxCents,@RequestParam(defaultValue="new") String sort,
        @RequestParam(required=false) String before,@RequestParam(defaultValue="24") int limit){
        return catalog.search(q,parse(category),parse(shop),parse(brand),minCents,maxCents,recent,sort,before,limit);
    }
    private Long parse(String id){return id==null?null:Ids.read(id);}
    @GetMapping("/catalog/products/{id}") List<CatalogService.Product> variants(@PathVariable String id){return catalog.variants(Ids.read(id));}
    @GetMapping("/search/hot") List<String> hot(){return catalog.hot();}
    @GetMapping("/flash-sales") List<CatalogService.Flash> flashes(){return catalog.flashes();}
    @GetMapping("/cart") @PreAuthorize("hasRole('CUSTOMER')")
    public List<CartService.Line> cart(@AuthenticationPrincipal Jwt jwt){return cart.lines(Ids.user(jwt));}
    @PostMapping("/cart/merge") @PreAuthorize("hasRole('CUSTOMER')")
    public MergeView merge(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody GuestMerge in){
        limits.hit("cart-merge",jwt.getSubject(),12,60);
        long user=Ids.user(jwt);
        var items=new TreeMap<Long,Integer>();
        for(var line:in.lines()) if(items.putIfAbsent(Ids.read(line.skuId()),line.quantity())!=null) throw Fault.bad("DUPLICATE_SKU");
        var unavailable=cart.merge(user,in.key(),items);
        return new MergeView(cart.lines(user),unavailable);
    }
    @PatchMapping("/cart/items/{sku}/selection") @PreAuthorize("hasRole('CUSTOMER')")
    public List<CartService.Line> selection(@AuthenticationPrincipal Jwt jwt,@PathVariable String sku,@Valid @RequestBody CartSelection in){
        long user=Ids.user(jwt);limits.hit("cart",jwt.getSubject(),90,60);
        cart.select(user,Ids.read(sku),in.checked());return cart.lines(user);
    }
    @PostMapping("/cart/items/{sku}") @PreAuthorize("hasRole('CUSTOMER')")
    public List<CartService.Line> add(@AuthenticationPrincipal Jwt jwt,@PathVariable String sku){
        long user=Ids.user(jwt);
        limits.hit("cart",jwt.getSubject(),90,60);
        cart.add(user,Ids.read(sku));return cart.lines(user);
    }
    @PutMapping("/cart/items/{sku}") @PreAuthorize("hasRole('CUSTOMER')")
    public List<CartService.Line> edit(@AuthenticationPrincipal Jwt jwt,@PathVariable String sku,@Valid @RequestBody Quantity in){
        long user=Ids.user(jwt);
        limits.hit("cart",jwt.getSubject(),90,60);
        cart.set(user,Ids.read(sku),in.quantity());return cart.lines(user);
    }
    @DeleteMapping("/cart/items/{sku}") @PreAuthorize("hasRole('CUSTOMER')")
    public List<CartService.Line> remove(@AuthenticationPrincipal Jwt jwt,@PathVariable String sku){
        long user=Ids.user(jwt);
        limits.hit("cart",jwt.getSubject(),90,60);
        cart.remove(user,Ids.read(sku));return cart.lines(user);
    }
    @GetMapping("/admin/shops") @PreAuthorize("hasRole('SUPER_ADMIN')")
    public List<PlatformReadService.ShopView> platformShops(){return platform.shops();}
    @GetMapping("/admin/overview") @PreAuthorize("hasRole('SUPER_ADMIN')")
    public PlatformReadService.Overview overview(){return platform.overview();}
    @GetMapping("/merchant/products") @PreAuthorize("hasRole('MERCHANT')")
    public List<CatalogService.Managed> products(@AuthenticationPrincipal Jwt jwt){return catalog.managed(Ids.user(jwt));}
    @PatchMapping("/merchant/products/{id}/visibility") @PreAuthorize("hasRole('MERCHANT')")
    public ResponseEntity<Void> visibility(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,@Valid @RequestBody Visibility in){
        catalog.visibility(Ids.user(jwt),Ids.read(id),in.visible());return ResponseEntity.noContent().build();
    }
    @GetMapping("/operations/products") @PreAuthorize("hasAnyRole('OPERATOR','SUPER_ADMIN')")
    public List<CatalogService.Managed> operated(@RequestParam(required=false) Integer status){return catalog.operated(status);}
    @GetMapping("/operations/products/page") @PreAuthorize("hasAnyRole('OPERATOR','SUPER_ADMIN')")
    public CatalogService.OperationsPage operationsPage(@AuthenticationPrincipal Jwt jwt,
        @RequestParam(required=false) Integer status,@RequestParam(required=false) String keyword,
        @RequestParam(required=false) String categoryId,@RequestParam(required=false) String brandId,
        @RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="24") int size){
        limits.hit("operations-product-page",jwt.getSubject(),90,60);
        return catalog.operationsPage(status,keyword,categoryId==null?null:Ids.read(categoryId),brandId==null?null:Ids.read(brandId),page,size);
    }
    @PatchMapping("/operations/products/{id}/visibility") @PreAuthorize("hasAnyRole('OPERATOR','SUPER_ADMIN')")
    public ResponseEntity<Void> operateVisibility(@PathVariable String id,@Valid @RequestBody Visibility in){
        catalog.operateVisibility(Ids.read(id),in.visible());
        return ResponseEntity.noContent().build();
    }
}
