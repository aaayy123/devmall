package dev.devmall.runtime.config;

import dev.devmall.runtime.mapper.*;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods=false)
class PersistenceConfig {
    @Bean TransactionTemplate aiTx(DomainDatabase db){ return db.transactions("ai"); }
    @Bean AssistantMapper assistantMapper(DomainDatabase db){ return db.mapper("ai",AssistantMapper.class); }
    @Bean GuideMapper guideMapper(DomainDatabase db){ return db.mapper("ai",GuideMapper.class); }
    @Bean TransactionTemplate userTx(DomainDatabase db){ return db.transactions("user"); }
    @Bean TransactionTemplate cartTx(DomainDatabase db){ return db.transactions("cart"); }
    @Bean TransactionTemplate stockTx(DomainDatabase db){ return db.transactions("stock"); }
    @Bean TransactionTemplate paymentTx(DomainDatabase db){ return db.transactions("payment"); }
    @Bean AccountMapper accountMapper(DomainDatabase db){ return db.mapper("user",AccountMapper.class); }
    @Bean TransactionTemplate messageTx(DomainDatabase db){ return db.transactions("message"); }
    @Bean MessageMapper messageMapper(DomainDatabase db){ return db.mapper("message",MessageMapper.class); }
    @Bean FavoriteMapper favoriteMapper(DomainDatabase db){ return db.mapper("user",FavoriteMapper.class); }
    @Bean RecentViewMapper recentViewMapper(DomainDatabase db){ return db.mapper("user",RecentViewMapper.class); }
    @Bean AddressMapper addressMapper(DomainDatabase db){ return db.mapper("user",AddressMapper.class); }
    @Bean CartMapper cartMapper(DomainDatabase db){ return db.mapper("cart",CartMapper.class); }
    @Bean StockMapper stockMapper(DomainDatabase db){ return db.mapper("stock",StockMapper.class); }
    @Bean StockArrivalMapper stockArrivalMapper(DomainDatabase db){ return db.mapper("stock",StockArrivalMapper.class); }
    @Bean StockInitializationMapper stockInitializationMapper(DomainDatabase db){ return db.mapper("stock",StockInitializationMapper.class); }
    @Bean StockRestockMapper stockRestockMapper(DomainDatabase db){ return db.mapper("stock",StockRestockMapper.class); }
    @Bean StockRestockCatalogMapper stockRestockCatalogMapper(DomainDatabase db){ return db.mapper("product",StockRestockCatalogMapper.class); }
    @Bean TransactionTemplate orderTx(DomainDatabase db){ return db.transactions("order"); }
    @Bean TransactionTemplate orderReadTx(DomainDatabase db){ return readTx(db,"order"); }
    @Bean OrderReadMapper orderReadMapper(DomainDatabase db){ return db.mapper("order",OrderReadMapper.class); }
    @Bean OrderWriteMapper orderWriteMapper(DomainDatabase db){ return db.mapper("order",OrderWriteMapper.class); }
    @Bean OrderAfterSaleMapper orderAfterSaleMapper(DomainDatabase db){ return db.mapper("order",OrderAfterSaleMapper.class); }
    @Bean OrderReviewMapper orderReviewMapper(DomainDatabase db){ return db.mapper("order",OrderReviewMapper.class); }
    @Bean CartCleanupMapper cartCleanupMapper(DomainDatabase db){ return db.mapper("order",CartCleanupMapper.class); }
    @Bean ProductMapper productMapper(DomainDatabase db){ return db.mapper("product",ProductMapper.class); }
    @Bean TransactionTemplate productTx(DomainDatabase db){ return db.transactions("product"); }
    @Bean TransactionTemplate productReadTx(DomainDatabase db){ return readTx(db,"product"); }
    private TransactionTemplate readTx(DomainDatabase db,String domain){
        var tx=new TransactionTemplate(java.util.Objects.requireNonNull(db.transactions(domain).getTransactionManager()));
        tx.setReadOnly(true);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        tx.setTimeout(3);
        return tx;
    }
    @Bean CatalogDraftMapper catalogDraftMapper(DomainDatabase db){ return db.mapper("product",CatalogDraftMapper.class); }
    @Bean CatalogEditMapper catalogEditMapper(DomainDatabase db){ return db.mapper("product",CatalogEditMapper.class); }
    @Bean CatalogTaxonomyMapper catalogTaxonomyMapper(DomainDatabase db){ return db.mapper("product",CatalogTaxonomyMapper.class); }
    @Bean CatalogPublicationMapper catalogPublicationMapper(DomainDatabase db){ return db.mapper("product",CatalogPublicationMapper.class); }
    @Bean SearchMapper searchMapper(DomainDatabase db){ return db.mapper("search",SearchMapper.class); }
    @Bean PromotionMapper promotionMapper(DomainDatabase db){ return db.mapper("promotion",PromotionMapper.class); }
    @Bean PaymentMapper paymentMapper(DomainDatabase db){ return db.mapper("payment",PaymentMapper.class); }
}
