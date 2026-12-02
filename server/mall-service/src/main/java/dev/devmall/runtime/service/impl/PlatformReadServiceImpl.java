package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.service.CatalogService;
import dev.devmall.runtime.service.OrderService;
import dev.devmall.runtime.service.PlatformReadService;
import dev.devmall.runtime.service.RateLimitService;
import dev.devmall.runtime.mapper.AccountMapper;
import dev.devmall.runtime.mapper.ProductMapper;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class PlatformReadServiceImpl implements PlatformReadService {
    private final AccountMapper accounts;
    private final ProductMapper products;
    private final OrderService orders;
    private final CatalogService catalog;
    private final RateLimitService limits;
    public PlatformReadServiceImpl(AccountMapper accounts, ProductMapper products,OrderService orders,CatalogService catalog,RateLimitService limits){
        this.accounts=accounts;this.products=products;this.orders=orders;this.catalog=catalog;this.limits=limits;
    }
    @Override
    public Map<String,String> health(){
        // A migrated production schema has no dev role seed; the probe only needs to execute.
        accounts.probe();
        limits.health();
        return Map.of("status","UP");
    }
    @Override
    public Overview overview(){return new Overview(accounts.countUsers(),products.countShops(),products.countProducts(),orders.count());}
    @Override
    public List<ShopView> shops(){
        var shops=catalog.platformShops();
        var counts=orders.countsByShop(shops.stream().map(CatalogService.AdminShop::id).toList());
        return shops.stream().map(s->new ShopView(s.id(),s.name(),s.ownerId(),s.status(),s.productCount(),
            counts.getOrDefault(s.id(),0L))).toList();
    }
}
