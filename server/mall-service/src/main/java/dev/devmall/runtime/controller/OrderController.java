package dev.devmall.runtime.controller;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.common.Secrets;
import dev.devmall.runtime.service.OrderService;
import dev.devmall.runtime.service.RateLimitService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import dev.devmall.runtime.dto.OrderSubmission;
import java.util.*;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class OrderController {
    private final OrderService orders;
    private final RateLimitService limits;
    public OrderController(OrderService orders,RateLimitService limits){this.orders=orders;this.limits=limits;}
    private static Long cursor(String value){return value==null?null:Ids.read(value);}
    private static ResponseEntity<List<OrderService.View>> response(OrderService.Page page){
        var result=ResponseEntity.ok();
        if(page.nextCursor()!=null) result.header("X-Next-Cursor",page.nextCursor());
        return result.body(page.items());
    }
    @GetMapping("/orders") @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<List<OrderService.View>> orders(@AuthenticationPrincipal Jwt jwt,@RequestParam(required=false) String before,
                      @RequestParam(defaultValue="50") int limit,@RequestParam(required=false) Integer status){
        return response(orders.page("customer",Ids.user(jwt),cursor(before),limit,status));
    }
    @GetMapping("/orders/{id}") @PreAuthorize("hasRole('CUSTOMER')")
    public OrderService.View order(@AuthenticationPrincipal Jwt jwt,@PathVariable String id){return orders.owned(Ids.user(jwt),Ids.read(id));}
    @GetMapping("/orders/{id}/history") @PreAuthorize("hasRole('CUSTOMER')")
    public OrderService.OrderHistory history(@AuthenticationPrincipal Jwt jwt,@PathVariable String id){
        return orders.history(Ids.user(jwt),Ids.read(id));
    }
    @PostMapping("/orders") @PreAuthorize("hasRole('CUSTOMER')")
    public OrderService.View add(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody OrderSubmission in,HttpServletRequest req,
                    @RequestHeader("Idempotency-Key") String idem,@RequestHeader("X-Request-Nonce") String nonce,
                    @RequestHeader("X-Request-Time") long time) {
        long user=Ids.user(jwt), now=System.currentTimeMillis();
        if(!idem.matches("[a-zA-Z0-9_-]{16,80}") || !nonce.matches("[a-zA-Z0-9_-]{16,80}") || time<now-300_000 || time>now+30_000)
            throw Fault.bad("INVALID_REQUEST_META");
        limits.hit("order-ip",req.getRemoteAddr(),60,60);
        limits.hit("order-user",jwt.getSubject(),30,60);
        var address=Ids.read(in.addressId());
        var lines=in.items().stream().map(i->new OrderService.Request(Ids.read(i.skuId()),i.quantity()))
            .sorted(Comparator.comparingLong(OrderService.Request::sku)).toList();
        var versions=new TreeMap<Long,Long>();
        for(var item:in.items()) {
            if(item.cartVersion()==null) continue;
            if(!in.removeFromCart()) throw Fault.bad("INVALID_INPUT");
            long version="0".equals(item.cartVersion())?0L:Ids.read(item.cartVersion());
            if(versions.putIfAbsent(Ids.read(item.skuId()),version)!=null) throw Fault.bad("DUPLICATE_SKU");
        }
        if(!versions.isEmpty() && versions.size()!=lines.size()) throw Fault.bad("INVALID_INPUT");
        var body=address+"|"+in.removeFromCart()+"|"+lines+(versions.isEmpty()?"":"|"+versions);
        return orders.submit(user,address,lines,versions,new OrderService.Key(Secrets.digest(idem),Secrets.digest(nonce),Secrets.digest(body)));
    }
    @PostMapping("/orders/{id}/pay") @PreAuthorize("hasRole('CUSTOMER')")
    public OrderService.View pay(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,HttpServletRequest req,
                    @RequestParam(defaultValue="success") String outcome){
        limits.hit("pay-ip",req.getRemoteAddr(),60,60);
        limits.hit("pay-user",jwt.getSubject(),25,60);
        long user=Ids.user(jwt), order=Ids.read(id);
        if(outcome.equals("failure")) orders.simulateFailedPayment(user,order);
        if(!outcome.equals("success")) throw Fault.bad("INVALID_INPUT");
        return orders.pay(user,order);
    }
    @PostMapping("/orders/{id}/cancel") @PreAuthorize("hasRole('CUSTOMER')")
    public OrderService.View cancel(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,HttpServletRequest req){
        limits.hit("cancel-ip",req.getRemoteAddr(),60,60);
        limits.hit("cancel-user",jwt.getSubject(),25,60);
        return orders.cancel(Ids.user(jwt),Ids.read(id));
    }
    @PostMapping("/orders/{id}/receive") @PreAuthorize("hasRole('CUSTOMER')")
    public OrderService.View receive(@AuthenticationPrincipal Jwt jwt,@PathVariable String id){return orders.receive(Ids.user(jwt),Ids.read(id));}
    @GetMapping("/merchant/orders") @PreAuthorize("hasRole('MERCHANT')")
    public ResponseEntity<List<OrderService.View>> merchant(@AuthenticationPrincipal Jwt jwt,@RequestParam(required=false) String before,
                        @RequestParam(defaultValue="50") int limit,@RequestParam(required=false) Integer status){
        return response(orders.page("merchant",Ids.user(jwt),cursor(before),limit,status));
    }
    @PostMapping("/merchant/orders/{id}/ship") @PreAuthorize("hasRole('MERCHANT')")
    public OrderService.View ship(@AuthenticationPrincipal Jwt jwt,@PathVariable String id){return orders.ship(Ids.user(jwt),Ids.read(id));}
    @GetMapping("/admin/orders") @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<List<OrderService.View>> platform(@RequestParam(required=false) String before,
                        @RequestParam(defaultValue="50") int limit,@RequestParam(required=false) Integer status){
        return response(orders.page("admin",0,cursor(before),limit,status));
    }
    @GetMapping("/operations/orders") @PreAuthorize("hasAnyRole('OPERATOR','SUPER_ADMIN')")
    public ResponseEntity<List<OrderService.View>> operateOrders(@RequestParam(required=false) String before,
        @RequestParam(defaultValue="50") int limit,@RequestParam(required=false) Integer status){
        return response(orders.page("staff",0,cursor(before),limit,status));
    }
    @GetMapping("/support/orders") @PreAuthorize("hasAnyRole('SUPPORT','SUPER_ADMIN')")
    public ResponseEntity<List<OrderService.View>> supportOrders(@RequestParam(required=false) String before,
        @RequestParam(defaultValue="50") int limit,@RequestParam(required=false) Integer status){
        return response(orders.page("staff",0,cursor(before),limit,status));
    }

    @GetMapping("/operations/orders/{id}") @PreAuthorize("hasAnyRole('OPERATOR','SUPER_ADMIN')")
    public ResponseEntity<OrderService.View> operateOrder(@PathVariable String id) {
        return staffOrder(id);
    }

    @GetMapping("/support/orders/{id}") @PreAuthorize("hasAnyRole('SUPPORT','SUPER_ADMIN')")
    public ResponseEntity<OrderService.View> supportOrder(@PathVariable String id) {
        return staffOrder(id);
    }

    private ResponseEntity<OrderService.View> staffOrder(String id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(orders.staffOrder(Ids.read(id)));
    }
    public record ShipmentRequest(@NotBlank @Size(max=64) String carrier,
        @NotBlank @Size(max=80) String trackingNumber) {}

    @PostMapping("/operations/orders/{id}/ship") @PreAuthorize("hasAnyRole('OPERATOR','SUPER_ADMIN')")
    public OrderService.View operateShip(@AuthenticationPrincipal Jwt jwt,@PathVariable String id,
            @Valid @RequestBody(required=false) ShipmentRequest shipment) {
        long actor = Ids.user(jwt), order = Ids.read(id);
        if (shipment == null) return orders.operateShip(actor, order);
        return orders.operateShip(actor, order, new OrderService.Shipping(shipment.carrier(), shipment.trackingNumber()));
    }

    @GetMapping("/operations/orders/{id}/shipment") @PreAuthorize("hasAnyRole('OPERATOR','SUPER_ADMIN')")
    public ResponseEntity<OrderService.Shipment> operationsShipment(@PathVariable String id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(orders.operationsShipment(Ids.read(id)));
    }
}
