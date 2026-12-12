package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.service.CartService;
import dev.devmall.runtime.service.CatalogService;
import dev.devmall.runtime.service.OrderService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.common.Secrets;
import dev.devmall.runtime.mapper.CartMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.transaction.support.TransactionTemplate;
import dev.devmall.runtime.mapper.StockMapper;
import dev.devmall.runtime.mapper.CartMapper.Row;
import java.security.MessageDigest;
import java.util.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

@Service
public class CartServiceImpl implements CartService {
    private final CartMapper cartMapper;
    private final TransactionTemplate transactions;
    private final StockMapper stock;
    private final CatalogService catalog;
    private final Ids ids;
    private final ObjectMapper mapper;

    public CartServiceImpl(CartMapper cartMapper, @Qualifier("cartTx") TransactionTemplate transactions,StockMapper stock,CatalogService catalog,Ids ids,ObjectMapper mapper) {
        this.cartMapper=cartMapper;this.transactions=transactions; this.stock=stock; this.catalog=catalog; this.ids=ids; this.mapper=mapper;
    }

    @Override
    public List<Line> lines(long user) {
        var saved=cartMapper.lines(user);
        var counts=stock.availableQuantities(saved.stream().map(Row::sku).toList()).stream()
            .collect(java.util.stream.Collectors.toMap(StockMapper.Quantity::sku,StockMapper.Quantity::available));
        return saved.stream().map(s->{
            try{
                var p=catalog.quote(s.sku());
                boolean active=counts.getOrDefault(s.sku(),0L)>=s.amount();
                return new Line(Long.toString(s.sku()),s.product(),s.shop(),s.amount(),s.version(),s.checked(),active,
                    p.name(),p.price(),p.spec(),active?null:"库存不足");
            }catch(Fault ex){
                if(!"PRODUCT_UNAVAILABLE".equals(ex.code)) throw ex;
                return new Line(Long.toString(s.sku()),s.product(),s.shop(),s.amount(),s.version(),s.checked(),false,
                    "商品已失效",0,"","商品已下架或不再自营");
            }
        }).toList();
    }

    @Override
    public List<ReorderLine> reorderPreview(OrderService.View order) {
        return priceReorder(order, order.items(), false);
    }

    private List<ReorderLine> priceReorder(OrderService.View order, List<OrderService.Item> items, boolean lock) {
        var skus = items.stream().map(item -> Ids.read(item.skuId())).sorted().toList();
        var saved = new HashMap<Long,Row>();
        for (var row : cartMapper.reorderLines(Ids.read(order.customerId()), skus, lock)) saved.put(row.sku(), row);
        var available = new HashMap<Long,Long>();
        for (var row : stock.availableQuantities(skus)) available.put(row.sku(), row.available());
        var result = new ArrayList<ReorderLine>();
        for (var item : items) {
            long sku = Ids.read(item.skuId());
            var row = saved.get(sku);
            int inCart = row == null ? 0 : row.amount();
            try {
                var quote = catalog.quote(sku);
                if (quote.product() != Ids.read(item.productId()) || quote.shop() != Ids.read(order.shopId())) {
                    throw Fault.conflict("PRODUCT_UNAVAILABLE");
                }
                long count = available.getOrDefault(sku, 0L);
                int room = (int) Math.min(99, count) - inCart;
                int maxAdd = Math.max(0, Math.min(item.quantity(), room));
                String reason = null;
                if (maxAdd == 0) {
                    if (count == 0) reason = "暂时缺货";
                    else if (inCart >= 99) reason = "购物车已达 99 件上限";
                    else reason = "购物车已有数量达到当前可售量";
                }
                String token = maxAdd == 0 ? null : quoteToken(quote, row);
                result.add(new ReorderLine(item, quote.name(), quote.spec(), quote.price(), inCart, maxAdd, reason, token));
            } catch (Fault absent) {
                if (!"PRODUCT_UNAVAILABLE".equals(absent.code)) throw absent;
                result.add(new ReorderLine(item, null, null, null, inCart, 0, "原规格已下架或失效", null));
            }
        }
        return result;
    }

    private String quoteToken(CatalogService.Quote quote, Row row) {
        var fields = List.of(quote.sku(), quote.name(), quote.spec(), quote.price(),
            row == null ? 0 : row.amount(), row == null ? "" : row.version());
        try {
            return HexFormat.of().formatHex(Secrets.digest(mapper.writeValueAsString(fields)));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void reorder(OrderService.View order, SortedMap<Long,ReorderChoice> choices, String key, String nonce) {
        long user = Ids.read(order.customerId());
        long orderId = Ids.read(order.id());
        var items = order.items().stream().filter(item -> choices.containsKey(Ids.read(item.skuId()))).toList();
        if (items.isEmpty() || items.size() != choices.size()) throw Fault.bad("INVALID_ITEMS");
        var digest = Secrets.digest(key);
        var body = Secrets.digest(orderId + "|" + choices);
        try {
            transactions.executeWithoutResult(status -> {
                // Claim before checking cart versions so a retry can replay after the first write changed them.
                cartMapper.claimReorder(ids.next(), user, orderId, digest, body, Secrets.digest(nonce));
                var lines = priceReorder(order, items, true);
                for (var line : lines) {
                    var choice = choices.get(Ids.read(line.original().skuId()));
                    if (choice.quantity() < 1 || choice.quantity() > line.maxAdd()
                            || !choice.quoteToken().equals(line.quoteToken())) throw Fault.conflict("REORDER_CHANGED");
                }
                for (var line : lines) {
                    long sku = Ids.read(line.original().skuId());
                    cartMapper.mergeLine(ids.next(), user, sku, Ids.read(line.original().productId()),
                        Ids.read(order.shopId()), choices.get(sku).quantity());
                }
            });
        } catch (DuplicateKeyException collision) {
            var recorded = cartMapper.reorderHash(user, digest).orElseThrow(() -> Fault.conflict("DUPLICATE_REQUEST"));
            if (!MessageDigest.isEqual(body, recorded)) throw Fault.conflict("IDEMPOTENCY_CONFLICT");
        }
    }

    @Override
    public void select(long user,long sku,boolean checked) {
        if(cartMapper.select(user,sku,checked)!=1) throw Fault.missing();
    }

    @Override
    public List<String> merge(long user,String key,SortedMap<Long,Integer> requested) {
        var digest=Secrets.digest(key);
        var body=Secrets.digest(requested.toString());
        var existing=mergeResult(user,digest,body);
        if(existing!=null) return existing;
        var quotes=new TreeMap<Long,CatalogService.Quote>();
        var unavailable=new ArrayList<String>();
        for(long sku:requested.keySet()){
            try{quotes.put(sku,catalog.quote(sku));}
            catch(Fault e){
                if(!"PRODUCT_UNAVAILABLE".equals(e.code)) throw e;
                unavailable.add(Long.toString(sku));
            }
        }
        try{
            var json=mapper.writeValueAsString(unavailable);
            transactions.execute(status->{
                cartMapper.insertMerge(user,digest,body,json);
                for(var item:quotes.values())
                    cartMapper.mergeLine(ids.next(),user,item.sku(),item.product(),item.shop(),requested.get(item.sku()));
                return null;
            });
        }catch(DuplicateKeyException e){
            var result=mergeResult(user,digest,body);
            if(result==null) throw e;
            return result;
        }catch(JsonProcessingException e){ throw new IllegalStateException(e); }
        return unavailable;
    }

    private List<String> mergeResult(long user,byte[] key,byte[] body) {
        var result=cartMapper.findMerge(user,key).orElse(null);
        if(result==null) return null;
        if(!MessageDigest.isEqual(body,result.hash())) throw Fault.conflict("IDEMPOTENCY_CONFLICT");
        try{return mapper.readValue(result.result(),new TypeReference<List<String>>(){});}
        catch(JsonProcessingException e){throw new IllegalStateException(e);}
    }

    @Override
    public void add(long user,long sku) {
        var item=catalog.quote(sku);
        if(cartMapper.increment(user,sku)==1) return;
        try{ cartMapper.insertOne(ids.next(),user,sku,item.product(),item.shop()); }
        catch(DuplicateKeyException e){ if(cartMapper.increment(user,sku)!=1) throw Fault.conflict("QUANTITY_LIMIT"); }
    }

    @Override
    public void set(long user,long sku,int quantity) {
        catalog.quote(sku);
        if(cartMapper.setQuantity(user,sku,quantity)!=1) throw Fault.missing();
    }

    @Override
    public void remove(long user,long sku) {
        if(cartMapper.delete(user,sku)!=1) throw Fault.missing();
    }

    @Override
    public void verifyVersion(long user,long sku,int quantity,long version) {
        if(!cartMapper.matchesCheckout(user,sku,quantity,version)) throw Fault.conflict("CART_CHANGED");
    }

    @Override
    public void cleanAfterCheckout(long user,long sku,int quantity,long version) { cartMapper.cleanVersion(user,sku,quantity,version); }
}
