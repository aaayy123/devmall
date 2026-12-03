package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Secrets;
import dev.devmall.runtime.mapper.CatalogPublicationMapper;
import dev.devmall.runtime.mapper.StockInitializationMapper;
import dev.devmall.runtime.service.CatalogDraftService;
import dev.devmall.runtime.service.CatalogPublicationService;
import dev.devmall.runtime.service.StorePolicy;
import java.util.HashSet;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class CatalogPublicationServiceImpl implements CatalogPublicationService {
    private static final int MAX_SKUS=30;
    private final CatalogPublicationMapper catalog;
    private final StockInitializationMapper stock;
    private final StorePolicy policy;
    private final TransactionTemplate transactions;

    public CatalogPublicationServiceImpl(CatalogPublicationMapper catalog,StockInitializationMapper stock,StorePolicy policy,
                                         @Qualifier("productTx") TransactionTemplate transactions){
        this.catalog=catalog;this.stock=stock;this.policy=policy;this.transactions=transactions;
    }

    @Override
    public Receipt publish(long actor,long product,String key,String nonce) {
        long shop=policy.requiredShop();
        int state=catalog.state(shop,product).orElseThrow(Fault::missing);
        var previous=catalog.recorded(shop,product);
        if(previous.isPresent()) return replay(product,actor,key,previous.get());
        if(state!=0) throw Fault.conflict("PRODUCT_NOT_DRAFT");
        var variants=catalog.variants(shop,product);
        if(variants.isEmpty() || variants.size()>MAX_SKUS || variants.stream().anyMatch(v->v.status()!=0
            || v.salePrice()<1 || v.salePrice()>CatalogDraftService.MAX_CENTS))
            return committedOrConflict(shop,product,actor,key,"INVALID_DRAFT_SKUS");

        // Draft balances cannot be consumed until publication. Read inventory outside the product transaction;
        // under the product lock below, verify the exact same draft and SKU state before publishing.
        var ready=new HashSet<>(stock.readySkus(shop,product));
        if(!variants.stream().allMatch(v->ready.contains(v.sku())))
            return committedOrConflict(shop,product,actor,key,"DRAFT_STOCK_REQUIRED");
        long price=variants.stream().mapToLong(CatalogPublicationMapper.Variant::salePrice).min().orElseThrow();
        var command=new CatalogPublicationMapper.Command(shop,product,actor,key,Secrets.digest(nonce),variants.size());
        try {
            return Objects.requireNonNull(transactions.execute(tx->{
                int locked=catalog.lockState(shop,product).orElseThrow(Fault::missing);
                var concurrent=catalog.recorded(shop,product);
                if(concurrent.isPresent()) return replay(product,actor,key,concurrent.get());
                if(locked!=0) throw Fault.conflict("PRODUCT_NOT_DRAFT");
                if(!variants.equals(catalog.lockVariants(shop,product))) throw Fault.conflict("DRAFT_SKUS_CHANGED");
                if(catalog.record(command)!=1 || catalog.enableVariants(shop,product)!=variants.size()
                    || catalog.publish(shop,product,price)!=1) throw Fault.unavailable();
                return new Receipt(Long.toString(product),variants.size());
            }));
        } catch(DuplicateKeyException collision){
            return committedOrConflict(shop,product,actor,key,"PUBLISH_REQUEST_CONFLICT");
        }
    }

    private Receipt committedOrConflict(long shop,long product,long actor,String key,String code) {
        return catalog.recorded(shop,product).map(row->replay(product,actor,key,row)).orElseThrow(()->Fault.conflict(code));
    }

    private static Receipt replay(long product,long actor,String key,CatalogPublicationMapper.Publication row) {
        if(actor!=row.actor() || !key.equals(row.requestKey())) throw Fault.conflict("PUBLISH_REQUEST_CONFLICT");
        return new Receipt(Long.toString(product),row.skuCount());
    }
}
