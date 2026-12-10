package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.service.CatalogService;
import dev.devmall.runtime.service.SandboxPaymentService;
import dev.devmall.runtime.service.StorePolicy;
import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.mapper.ProductMapper;
import dev.devmall.runtime.mapper.StockMapper;
import dev.devmall.runtime.mapper.SearchMapper;
import dev.devmall.runtime.mapper.PromotionMapper;
import java.util.*;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class CatalogServiceImpl implements CatalogService {
    private static final int DEFAULT_OPERATIONS_PAGE_SIZE=24, MAX_OPERATIONS_PAGE_SIZE=50, MAX_OPERATIONS_OFFSET=5_000;
    private final StockMapper stockMapper;
    private final SearchMapper searchMapper;
    private final PromotionMapper promotionMapper;
    private final SandboxPaymentService payments;
    private final StorePolicy policy;
    private final ProductMapper productMapper;
    private final TransactionTemplate productReadTx;
    public CatalogServiceImpl(SandboxPaymentService payments,StorePolicy policy,ProductMapper productMapper, StockMapper stockMapper,
                              SearchMapper searchMapper,PromotionMapper promotionMapper,@Qualifier("productReadTx") TransactionTemplate productReadTx){
        this.stockMapper=stockMapper;this.searchMapper=searchMapper;this.promotionMapper=promotionMapper;this.payments=payments;this.policy=policy;this.productMapper=productMapper;
        this.productReadTx=productReadTx;
    }

    private List<Product> available(List<ProductMapper.Row> rows) {
        var stock=stockMapper.availableQuantities(rows.stream().map(p->Ids.read(p.skuId())).distinct().toList()).stream()
            .filter(q->q.available()>0).map(q->Long.toString(q.sku())).collect(java.util.stream.Collectors.toSet());
        return rows.stream().map(p->new Product(p.id(),p.skuId(),p.shopId(),p.category(),p.name(),p.summary(),
            p.spec(),p.salePrice(),p.imagePath(),p.fresh(),stock.contains(p.skuId()))).toList();
    }
    @Override
    public Store store(String raw) {
        var text=raw==null?"":raw.strip();
        if(text.length()>80) throw Fault.bad("INVALID_SEARCH");
        var self=policy.publicShop();
        var shops=productMapper.publicShops(self).stream().map(r->new Shop(r.id(),r.name())).toList();
        var categories=productMapper.categories().stream().map(r->new Category(r.id(),r.parentId(),r.label())).toList();
        var brands=productMapper.brands().stream().map(r->new Brand(r.id(),r.name())).toList();
        var rows=productMapper.legacyFeed(text,self);
        var banners=productMapper.banners().stream().map(r->new Banner(r.id(),r.title(),r.subtitle(),r.imagePath(),r.linkPath())).toList();
        return new Store(shops,categories,brands,available(rows),banners,payments.enabled());
    }
    @Override
    public List<Product> variants(long product) {
        var rows=available(productMapper.variants(product,policy.publicShop()));
        if(rows.isEmpty()) throw Fault.missing();
        return rows;
    }
    @Override
    public ProductPage search(String raw,Long category,Long shop,Long brand,Long minCents,Long maxCents,
                       boolean recent,String sort,String cursor,int limit){
        String text=raw==null?"":raw.strip();
        var ordering=switch(sort){
            case "new" -> ProductMapper.Sort.NEWEST;
            case "price_asc" -> ProductMapper.Sort.PRICE_ASC;
            case "price_desc" -> ProductMapper.Sort.PRICE_DESC;
            default -> throw Fault.bad("INVALID_PAGE");
        };
        boolean priced=ordering!=ProductMapper.Sort.NEWEST;
        if(text.length()>80 || limit<1 || limit>50
            || (minCents!=null&&minCents<0) || (maxCents!=null&&maxCents<0)
            || (minCents!=null&&maxCents!=null&&minCents>maxCents)) throw Fault.bad("INVALID_PAGE");
        ProductMapper.Cursor mark=null;
        if(cursor!=null){
            if(priced){
                var parts=cursor.split(":",-1);
                if(parts.length!=2) throw Fault.bad("INVALID_PAGE");
                mark=new ProductMapper.Cursor(Ids.read(parts[1]),"0".equals(parts[0])?0L:Ids.read(parts[0]));
            }else mark=new ProductMapper.Cursor(Ids.read(cursor),null);
        }
        var rows=productMapper.page(new ProductMapper.Query(text,category,shop,policy.publicShop(),brand,minCents,maxCents,
            recent,ordering,mark,limit+1));
        var shown=rows.subList(0,Math.min(limit,rows.size()));
        return new ProductPage(available(shown),rows.size()>limit?
            (priced?shown.getLast().salePrice()+":":"")+shown.getLast().id():null);
    }
    @Override
    public Quote quote(long sku) {
        var row=productMapper.bySku(sku,policy.publicShop()).orElseThrow(()->Fault.conflict("PRODUCT_UNAVAILABLE"));
        return new Quote(Ids.read(row.id()),Ids.read(row.skuId()),Ids.read(row.shopId()),row.name(),row.spec(),row.salePrice(),row.imagePath());
    }
    @Override
    public long owner(long shop) {
        return productMapper.owner(shop).orElseThrow(Fault::missing);
    }
    @Override
    public List<Long> shops(long owner) {
        return productMapper.ownedShops(owner);
    }
    @Override
    public List<AdminShop> platformShops() {
        return productMapper.platformShops().stream()
            .map(r->new AdminShop(r.id(),r.name(),r.ownerId(),r.status(),r.productCount())).toList();
    }
    @Override
    public List<Managed> managed(long owner) {
        return managedViews(productMapper.managed(owner));
    }
    private static List<Managed> managedViews(List<ProductMapper.Managed> rows) {
        return rows.stream().map(r->new Managed(r.id(),r.name(),r.category(),r.shopId(),r.priceCents(),r.status())).toList();
    }
    @Override
    public void visibility(long owner,long product,boolean live) {
        if(productMapper.visibility(owner,product,live?1:2)!=1) throw Fault.missing();
    }
    @Override
    public List<String> hot() { return searchMapper.hot(); }
    @Override
    public List<Managed> operated(Integer status){
        validateOperationsStatus(status);
        return managedViews(productMapper.operated(policy.requiredShop(),status));
    }
    @Override
    public OperationsPage operationsPage(Integer status,String keyword,Long category,Long brand,int requestedPage,int requestedSize) {
        validateOperationsStatus(status);
        String text=keyword==null?"":keyword.strip();
        int page=Math.max(requestedPage,1);
        int size=requestedSize<=0?DEFAULT_OPERATIONS_PAGE_SIZE:Math.min(requestedSize,MAX_OPERATIONS_PAGE_SIZE);
        if(text.length()>80 || ((long)page-1)*size>MAX_OPERATIONS_OFFSET) throw Fault.bad("INVALID_PAGE");
        return Objects.requireNonNull(productReadTx.execute(tx->{
            var query=new ProductMapper.OperationsPageQuery(policy.requiredShop(),status,text,category,brand);
            long total=productMapper.operationsCount(query);
            if(total==0) return new OperationsPage(List.of(),0,1,size);
            int actual=(int)Math.min(page,(total-1)/size+1);
            var rows=productMapper.operationsPage(query,((long)actual-1)*size,size);
            return new OperationsPage(managedViews(rows),total,actual,size);
        }));
    }
    private static void validateOperationsStatus(Integer status) {
        if(status!=null && (status<0 || status>2)) throw Fault.bad("INVALID_PAGE");
    }
    @Override
    public void operateVisibility(long product,boolean live){
        if(productMapper.operateVisibility(policy.requiredShop(),product,live?1:2)!=1) throw Fault.missing();
    }
    @Override
    public List<Flash> flashes() {
        return promotionMapper.flashes(policy.publicShop()).stream().map(r->new Flash(r.id(),r.productId(),
            r.title(),r.startsAt().getTime(),r.endsAt().getTime(),r.priceCents(),r.available(),r.ready())).toList();
    }
}
