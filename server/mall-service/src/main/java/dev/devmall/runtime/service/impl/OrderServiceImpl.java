package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.service.AddressService;
import dev.devmall.runtime.service.CartCleanupService;
import dev.devmall.runtime.service.CatalogService;
import dev.devmall.runtime.service.OrderService;
import dev.devmall.runtime.service.SandboxPaymentService;
import dev.devmall.runtime.service.StockService;
import dev.devmall.runtime.service.StorePolicy;
import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.mapper.OrderReadMapper;
import dev.devmall.runtime.mapper.OrderWriteMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.transaction.support.TransactionTemplate;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class OrderServiceImpl implements OrderService {
    private record DraftItem(CatalogService.Quote quote,int quantity,long total) {}

    private static final Logger LOG=LoggerFactory.getLogger(OrderServiceImpl.class);
    private static final int PREPARE=0, READY=1, PAYING=2, CANCELLING=3, PAID=4, CLOSED=5;
    private static final Set<Integer> ORDER_STATUSES=Set.of(10,20,30,40,50,60,70,80);

    private final OrderWriteMapper orderWriteMapper;
    private final TransactionTemplate orderTransactions;
    private final OrderReadMapper orderReadMapper;
    private final Ids ids;
    private final AddressService addresses;
    private final CatalogService catalog;
    private final StockService stock;
    private final SandboxPaymentService payments;
    private final CartCleanupService cartCleanup;
    private final StorePolicy policy;

    public OrderServiceImpl(OrderWriteMapper orderWriteMapper, @Qualifier("orderTx") TransactionTemplate orderTransactions,OrderReadMapper orderReadMapper,Ids ids,AddressService addresses,CatalogService catalog,
                        StockService stock,SandboxPaymentService payments,CartCleanupService cartCleanup,StorePolicy policy) {
        this.orderWriteMapper=orderWriteMapper;this.orderTransactions=orderTransactions;this.orderReadMapper=orderReadMapper;this.ids=ids;this.addresses=addresses;this.catalog=catalog;
        this.stock=stock;this.payments=payments;this.cartCleanup=cartCleanup;this.policy=policy;
    }

    @Override
    public View submit(long user,long address,List<Request> requested,Map<Long,Long> cartVersions,Key key) {
        var before=existing(user,key);
        if(before!=null) return advanceAndRead(user,before);
        var addressData=addresses.one(user,address);
        if(requested.isEmpty()||requested.size()>30) throw Fault.bad("INVALID_ITEMS");
        var sorted=new TreeMap<Long,Integer>();
        for(var r:requested)
            if(sorted.putIfAbsent(r.sku(),r.quantity())!=null) throw Fault.bad("DUPLICATE_SKU");
        if(!cartVersions.isEmpty()){
            if(!cartVersions.keySet().equals(sorted.keySet())) throw Fault.bad("INVALID_INPUT");
            try {
                cartVersions.forEach((sku,version)->cartCleanup.verify(user,sku,sorted.get(sku),version));
            }catch(Fault e){
                if(!"CART_CHANGED".equals(e.code)) throw e;
                // The same request may have committed and removed the cart row since the first lookup.
                var winner=existing(user,key);
                if(winner!=null) return advanceAndRead(user,winner);
                throw e;
            }
        }
        List<DraftItem> items=new ArrayList<>();
        long sum=0,shop=0;
        for(var entry:sorted.entrySet()){
            var item=catalog.quote(entry.getKey());
            if(shop!=0 && shop!=item.shop()) throw Fault.conflict("SINGLE_SHOP_REQUIRED");
            shop=item.shop();
            long net=Math.multiplyExact(item.price(),entry.getValue());
            sum=Math.addExact(sum,net);
            if(sum>9_000_000_000_000L) throw Fault.bad("AMOUNT_LIMIT");
            items.add(new DraftItem(item,entry.getValue(),net));
        }
        long order=ids.next();
        var draft=new OrderWriteMapper.Draft(order,user,shop,sum,orderWriteMapper.newDeadline());
        try{
            orderTransactions.execute(status->{
                orderWriteMapper.insertSubmission(ids.next(),user,key.id(),key.body(),key.nonce(),order);
                int shard=shard(order);
                orderWriteMapper.insertLocator(draft,shard);
                orderWriteMapper.insertDraft(draft,shard);
                orderWriteMapper.insertFlow(draft);
                orderWriteMapper.insertCloseTask(draft,ids.next());
                cartVersions.forEach((sku,version)->cartCleanup.enqueue(order,user,sku,sorted.get(sku),version));
                orderWriteMapper.insertAddress(draft,shard,addressData);
                for(var d:items){
                    var item=d.quote();
                    orderWriteMapper.insertItem(draft,shard,new OrderWriteMapper.Item(ids.next(),item.product(),item.sku(),item.name(),item.spec(),
                        item.image(),item.price(),d.quantity(),d.total()));
                }
                event(order,user,null,10,"created",user);
                return null;
            });
        }catch(DuplicateKeyException e){
            var winner=existing(user,key);
            if(winner==null) throw Fault.conflict("DUPLICATE_REQUEST");
            return advanceAndRead(user,winner);
        }
        return advanceAndRead(user,order);
    }

    private Long existing(long user,Key key) {
        var match=orderWriteMapper.findSubmission(user,key.id()).orElse(null);
        if(match==null) return null;
        if(!MessageDigest.isEqual(match.body(),key.body())) throw Fault.conflict("IDEMPOTENCY_CONFLICT");
        return match.id();
    }

    private View advanceAndRead(long user,long order) {
        run(order,user);
        var view=owned(user,order);
        if(view.phase()==PREPARE) throw Fault.unavailable();
        if(view.phase()==CLOSED && "INSUFFICIENT_STOCK".equals(view.failure())) throw Fault.conflict(view.failure());
        if(view.phase()==READY || view.phase()==PAYING || view.phase()==PAID) cartCleanup.forOrder(order,user);
        return view;
    }

    private OrderWriteMapper.Flow phase(long order,long user){return orderWriteMapper.flow(order,user).orElseThrow(Fault::missing);}

    private List<StockService.Item> lines(long order,long user) {
        return orderReadMapper.stockLines(order,shard(order),user).stream().map(row->new StockService.Item(row.sku(),row.quantity())).toList();
    }

    private void run(long order,long user) {
        var f=phase(order,user);
        if(f.phase()==PREPARE){
            if(f.expired()){
                orderWriteMapper.closeExpired(order,user);
                releaseIfClosing(order,user);
                return;
            }
            try{ stock.reserve(order,f.due(),lines(order,user)); }
            catch(Fault e){
                if("INSUFFICIENT_STOCK".equals(e.code)) orderWriteMapper.closeForStock(order,user,e.code);
                else if("ORDER_EXPIRED".equals(e.code)) orderWriteMapper.closeExpired(order,user);
                else throw e;
                releaseIfClosing(order,user);
                return;
            }
            if(orderWriteMapper.markReady(order,user)!=1){
                orderWriteMapper.closeExpired(order,user);
                releaseIfClosing(order,user);
            }
        }else if(f.phase()==PAYING){
            long amount=orderReadMapper.payable(order,shard(order),user);
            if(!payments.enabled()) throw Fault.unavailable();
            payments.settle(order,user,amount);
            stock.finish(order,lines(order,user),true);
            terminal(order,user,PAYING,PAID,10,20,null);
        }else if(f.phase()==CANCELLING) releaseIfClosing(order,user);
    }

    private void releaseIfClosing(long order,long user) {
        if(phase(order,user).phase()!=CANCELLING) return;
        stock.finish(order,lines(order,user),false);
        terminal(order,user,CANCELLING,CLOSED,10,60,null);
    }

    private void terminal(long order,long user,int enter,int exit,int from,int to,String failure) {
        orderTransactions.execute(status->{
            if(orderWriteMapper.transition(order,user,enter,exit,failure)!=1) return null;
            state(order,user,from,to,user);
            orderWriteMapper.completeCloseTask(order);
            return null;
        });
    }

    @Override
    public View pay(long user,long order){
        if(!payments.enabled()) throw new Fault(503,"PAYMENT_DISABLED");
        var f=phase(order,user);
        if(f.phase()!=PAID){
            if(f.phase()==READY) orderWriteMapper.startPayment(order,user);
            int latest=phase(order,user).phase();
            if(latest==PAYING) run(order,user);
            else if(latest!=PAID) throw Fault.conflict("ORDER_NOT_PAYABLE");
        }
        return owned(user,order);
    }

    @Override
    public void simulateFailedPayment(long user,long order) {
        if(!payments.enabled()) throw new Fault(503,"PAYMENT_DISABLED");
        var state=phase(order,user);
        if(state.phase()!=READY || state.expired()) throw Fault.conflict("ORDER_NOT_PAYABLE");
        throw Fault.conflict("PAYMENT_SIMULATED_FAILURE");
    }

    @Override
    public View cancel(long user,long order) {
        var f=phase(order,user);
        if(f.phase()==READY || f.phase()==PREPARE) orderWriteMapper.cancel(order,user);
        int latest=phase(order,user).phase();
        if(latest==CANCELLING) run(order,user);
        else if(latest!=CLOSED) throw Fault.conflict("ORDER_NOT_CANCELLABLE");
        return owned(user,order);
    }

    @Scheduled(initialDelay=8000,fixedDelay=5000)
    void recover(){
        try{
            orderWriteMapper.expireBatch();
            for(var e:orderWriteMapper.readyForRecovery()){
                if(orderWriteMapper.claim(e)!=1) continue;
                try{ run(e.id(),e.user()); }
                catch(RuntimeException ignored){ LOG.warn("Order workflow will retry (phase {})",e.phase()); }
            }
        }catch(RuntimeException ignored){ LOG.warn("Order recovery temporarily unavailable"); }
    }

    private static int shard(long order){return (int)(order & 7);}
    private void event(long order,long user,Integer from,int to,String reason,long actor){
        orderWriteMapper.insertEvent(ids.next(),order,shard(order),user,from,to,reason,actor,"order:"+order+":"+to);
    }

    private void state(long order,long user,int from,int to,long actor){
        if(orderWriteMapper.updateStatus(order,shard(order),user,from,to)!=1) throw Fault.conflict("ORDER_STATE_CHANGED");
        if(orderWriteMapper.updateLocator(order,user,from,to)!=1) throw Fault.unavailable();
        event(order,user,from,to,"state",actor);
    }

    @Override
    public View owned(long user,long order) {
        if(!orderReadMapper.belongsTo(order,user)) throw Fault.missing();
        return detail(order,orderReadMapper.headerForOwner(order,shard(order),user).orElseThrow(Fault::missing));
    }

    @Override
    public OrderHistory history(long user,long order) {
        owned(user,order);
        var snapshot=orderReadMapper.addressSnapshot(order,shard(order),user).map(row->addresses.maskSnapshot(user,row)).orElse(null);
        var shipment=orderReadMapper.shipmentForOwner(order,user).map(OrderServiceImpl::shipmentView).orElse(null);
        var steps=orderReadMapper.timeline(order,shard(order),user).stream().map(row->new Step(row.status(),row.time().getTime())).toList();
        return new OrderHistory(snapshot,steps,shipment);
    }

    private View detail(long order,OrderReadMapper.Header header) {
        return view(header,orderReadMapper.detailLines(order,shard(order),Ids.read(header.userId())));
    }

    private View view(OrderReadMapper.Header h,List<OrderReadMapper.Line> lines) {
        return new View(h.id(),h.shopId(),h.userId(),h.status(),h.phase(),h.failure(),h.createdAt().getTime(),h.expiresAt().getTime(),h.totalCents(),
            lines.stream().map(l->new Item(l.productId(),l.skuId(),l.name(),l.spec(),l.priceCents(),l.quantity())).toList());
    }

    @Override
    public Page page(String scope,long viewer,Long cursor,int limit,Integer status){
        if(limit<1 || limit>50 || (status!=null && !ORDER_STATUSES.contains(status))) throw Fault.bad("INVALID_PAGE");
        var query=switch(scope){
            case "customer" -> new OrderReadMapper.Query(viewer,null,false,cursor,status,limit+1);
            case "merchant" -> new OrderReadMapper.Query(null,catalog.shops(viewer),true,cursor,status,limit+1);
            case "staff" -> new OrderReadMapper.Query(null,List.of(policy.requiredShop()),false,cursor,status,limit+1);
            case "admin" -> new OrderReadMapper.Query(null,null,false,cursor,status,limit+1);
            default -> throw new IllegalArgumentException("Unknown scope");
        };
        var located=orderReadMapper.locate(query);
        var shown=located.subList(0,Math.min(located.size(),limit));
        var buckets=new HashMap<Integer,List<Long>>();
        for(long id:shown) buckets.computeIfAbsent(shard(id),key->new ArrayList<>()).add(id);
        var rows=new HashMap<Long,View>();
        for(var bucket:buckets.entrySet()){
            var lines=new HashMap<String,List<OrderReadMapper.Line>>();
            for(var line:orderReadMapper.pageLines(bucket.getKey(),bucket.getValue()))
                lines.computeIfAbsent(line.orderId(),key->new ArrayList<>()).add(line);
            for(var header:orderReadMapper.pageHeaders(bucket.getKey(),bucket.getValue()))
                rows.put(Ids.read(header.id()),view(header,lines.getOrDefault(header.id(),List.of())));
        }
        return new Page(shown.stream().map(id->{
            var row=rows.get(id);
            if(row==null) throw Fault.unavailable();
            return row;
        }).toList(),located.size()>limit?Long.toString(shown.getLast()):null);
    }

    @Override
    public long count(){return orderReadMapper.count();}

    @Override
    public View staffOrder(long order) {
        long shop = policy.requiredShop();
        return detail(order, orderReadMapper.headerForShop(order, shard(order), shop).orElseThrow(Fault::missing));
    }

    @Override
    public Map<String,Long> countsByShop(List<String> shops){
        var counts=new HashMap<String,Long>();
        for(var row:orderReadMapper.countsByShop(shops.stream().map(Ids::read).toList())) counts.put(row.shop(),row.count());
        return counts;
    }
    @Override
    public View ship(long merchant,long order){return shipIn(merchant,order,catalog.shops(merchant));}
    @Override
    public View operateShip(long actor,long order){return shipIn(actor,order,List.of(policy.requiredShop()));}

    @Override
    public View operateShip(long actor, long order, Shipping shipping) {
        var normalized = normalizeShipping(shipping);
        long shop = policy.requiredShop();
        orderTransactions.execute(status -> {
            var current = orderWriteMapper.lockForShipping(order, shard(order), shop).orElseThrow(Fault::missing);
            var prior = orderReadMapper.shipmentForShop(order, shop);
            if (prior.isPresent()) {
                var stored = prior.get();
                if (!stored.carrier().equals(normalized.carrier()) || !stored.trackingNumber().equals(normalized.trackingNumber())) {
                    throw Fault.conflict("SHIPMENT_CONFLICT");
                }
                return null;
            }
            if (current.status() == 30 || current.status() == 50) throw Fault.conflict("SHIPMENT_CONFLICT");
            if (current.status() != 20) throw Fault.conflict("ORDER_STATE_CHANGED");
            state(order, current.user(), 20, 30, actor);
            var snapshot = new OrderWriteMapper.Shipment(order, current.user(), shop, actor, normalized.carrier(), normalized.trackingNumber());
            if (orderWriteMapper.insertShipment(snapshot) != 1) throw Fault.unavailable();
            return null;
        });
        return detail(order,orderReadMapper.headerForShop(order,shard(order),shop).orElseThrow(Fault::missing));
    }

    @Override
    public Shipment operationsShipment(long order) {
        long shop = policy.requiredShop();
        return orderReadMapper.shipmentForShop(order, shop).map(OrderServiceImpl::shipmentView).orElseThrow(Fault::missing);
    }

    private static Shipment shipmentView(OrderReadMapper.ShipmentRow row) {
        return new Shipment(row.carrier(), row.trackingNumber(), row.shippedAt().getTime());
    }

    private static Shipping normalizeShipping(Shipping shipping) {
        if (shipping.carrier() == null || shipping.trackingNumber() == null
                || shipping.carrier().codePoints().anyMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.SURROGATE)) {
            throw Fault.bad("INVALID_INPUT");
        }
        String carrier = Normalizer.normalize(shipping.carrier(), Normalizer.Form.NFC).strip();
        String tracking = shipping.trackingNumber().strip();
        if (carrier.length() > 64 || carrier.codePoints().allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c)
                || Character.getType(c) == Character.FORMAT) || !tracking.matches("[a-zA-Z0-9][a-zA-Z0-9-]{0,79}")) {
            throw Fault.bad("INVALID_INPUT");
        }
        return new Shipping(carrier, tracking);
    }

    private View shipIn(long actor,long order,List<Long> shops) {
        long shop=orderReadMapper.locateShop(order,shops).orElseThrow(Fault::missing);
        var found=detail(order,orderReadMapper.headerForShop(order,shard(order),shop).orElseThrow(Fault::missing));
        if(found.status()!=30)
            orderTransactions.execute(status->{state(order,Ids.read(found.customerId()),20,30,actor);return null;});
        return detail(order,orderReadMapper.headerForShop(order,shard(order),shop).orElseThrow(Fault::missing));
    }

    @Override
    public View receive(long user,long order) {
        var found=owned(user,order);
        if(found.status()!=50) orderTransactions.execute(status->{state(order,user,30,50,user);return null;});
        return owned(user,order);
    }
}
