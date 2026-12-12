package dev.devmall.runtime;

import static org.junit.jupiter.api.Assertions.*;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import dev.devmall.runtime.mapper.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.BoundSql;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class MapperXmlTest {
    private static final Path ROOT=Path.of("src/main/resources/mapper");
    private static final MybatisConfiguration CONFIG=new MybatisConfiguration();
    private static final List<Class<?>> MAPPERS=List.of(AccountMapper.class,AddressMapper.class,CartMapper.class,
        CartCleanupMapper.class,CatalogDraftMapper.class,CatalogEditMapper.class,CatalogPublicationMapper.class,CatalogTaxonomyMapper.class,FavoriteMapper.class,MessageMapper.class,OrderReadMapper.class,OrderWriteMapper.class,OrderAfterSaleMapper.class,
        PaymentMapper.class,ProductMapper.class,PromotionMapper.class,SearchMapper.class,StockMapper.class,StockInitializationMapper.class,
        StockRestockCatalogMapper.class,StockRestockMapper.class,StockArrivalMapper.class,AssistantMapper.class,
        GuideMapper.class,OrderReviewMapper.class,RecentViewMapper.class);

    @BeforeAll static void loadMappers() throws Exception {
        load("OrderShardTables.xml");
        for(var mapper:MAPPERS) load(mapper.getSimpleName()+".xml");
    }

    private static void load(String file) throws Exception {
        try(var xml=Files.newInputStream(ROOT.resolve(file))) {
            new XMLMapperBuilder(xml,CONFIG,file,CONFIG.getSqlFragments()).parse();
        }
    }

    @Test void everyJavaMethodHasExactlyOneXmlStatementAndNoRawSubstitution() throws Exception {
        var all=new HashSet<String>();
        for(var type:MAPPERS) {
            assertTrue(CONFIG.hasMapper(type),type.getName());
            assertTrue(type.isAnnotationPresent(Mapper.class),type.getName());
            for(var m:type.getDeclaredMethods()){
                String id=type.getName()+"."+m.getName();
                assertTrue(CONFIG.hasStatement(id),id);
                assertTrue(all.add(id),id);
            }
        }
        for(String sqlId:CONFIG.getMappedStatementNames()) {
            if(sqlId.startsWith("dev.devmall.runtime.mapper.")) assertTrue(all.contains(sqlId),sqlId);
        }
        try(var resources=Files.list(ROOT)){
            for(var file:resources.toList()) {
                assertFalse(Files.readString(file).contains("${"),file.toString());
            }
        }
    }

    @Test void resourceReadsAndWritesBindOwnerAndId() {
        for(var statement:List.of("find","delete","removeDefault")) {
            bindsOwner(AddressMapper.class,statement,Map.of("userId",2L,"addressId",10L),"userId","addressId");
        }
        for(var statement:List.of("matchesCheckout","cleanVersion")) {
            bindsOwner(CartMapper.class,statement,Map.of("user",2L,"sku",10L,"version",1L,"quantity",1),"user","sku");
        }
        for(var statement:List.of("headerForOwner","detailLines","addressSnapshot","timeline")) {
            bindsOwner(OrderReadMapper.class,statement,Map.of("shard",1,"order",9L,"user",2L),"user","order");
        }
        bindsOwner(OrderReadMapper.class,"shipmentForOwner",Map.of("order",9L,"user",2L),"user","order");
        bindsOwner(MessageMapper.class,"read",Map.of("user",2L,"id",10L),"user","id");
    }

    @Test void orderShardAndProductSortUseFixedBranchesAndBindValues() {
        for (int shard=0;shard<8;shard++) {
            var q=sql(OrderReadMapper.class,"headerForOwner",Map.of("shard",shard,"order",9L,"user",2L));
            assertTrue(normalized(q).contains("FROM order_0"+shard+" o"));
        }
        assertTrue(normalized(sql(OrderReadMapper.class,"headerForOwner",Map.of("shard",8,"order",9L,"user",2L)))
            .contains("FROM invalid_order_shard"));
        var text="耳机 O'Reilly <新品>";
        for(var sort:ProductMapper.Sort.values()){
            var p=new ProductMapper.Query(text,null,null,1L,null,null,2000L,false,sort,new ProductMapper.Cursor(10,1000L),2);
            var q=sql(ProductMapper.class,"page",Map.of("q",p));
            var s=normalized(q);
            assertFalse(s.contains(text));
            assertTrue(q.getParameterMappings().stream().anyMatch(f->f.getProperty().equals("q.keyword")));
            assertTrue(s.contains(switch(sort){
                case PRICE_ASC -> "ORDER BY s.sale_price ASC,p.id DESC";
                case PRICE_DESC -> "ORDER BY s.sale_price DESC,p.id DESC";
                case NEWEST -> "ORDER BY p.id DESC";
            }),s);
        }
    }

    @Test void emptyScopedCollectionsNeverBroadenQueries() {
        var ids=sql(StockMapper.class,"availableQuantities",Map.of("skus",List.of()));
        assertTrue(normalized(ids).contains("WHERE 1=0"));
        var order=sql(OrderReadMapper.class,"locate",Map.of("query",new OrderReadMapper.Query(null,List.of(),false,null,null,3)));
        assertTrue(normalized(order).contains("WHERE 1=0"));
        var merchant=sql(MessageMapper.class,"merchantLinks",Map.of("merchant",1L,"shops",List.of()));
        assertTrue(normalized(merchant).contains("AND 1=0"));
        var stock=sql(StockMapper.class,"availableQuantities",Map.of("skus",List.of(7L,42L)));
        assertEquals(2,stock.getParameterMappings().size());
        assertFalse(normalized(stock).contains("42"));
    }

    @Test void draftInventoryBindsStoreProductAndSkuWithoutStockLeakage() {
        var scope=Map.of("shop",900L,"product",901L,"sku",902L);
        for(var statement:List.of(sql(ProductMapper.class,"ownsDraftSku",scope),sql(StockInitializationMapper.class,"find",scope))){
            assertTrue(normalized(statement).contains("shop_id=?"));
            assertTrue(statement.getParameterMappings().stream().map(p->p.getProperty()).toList().containsAll(scope.keySet()));
            assertFalse(normalized(statement).contains("902"));
        }
        for(var operation:List.of("variants","lockVariants","enableVariants","publish")){
            var statement=sql(CatalogPublicationMapper.class,operation,scope);
            assertTrue(normalized(statement).contains("shop_id=?"));
            assertTrue(statement.getParameterMappings().stream().map(p->p.getProperty()).toList().containsAll(List.of("shop","product")));
        }
    }

    @Test void restockScopesPublishedSkuAndOnlyAddsToCapacityAndAvailableBalance() {
        var scope = Map.of("shop", 11L, "product", 21L, "sku", 31L);
        var relation = sql(StockRestockCatalogMapper.class, "managesPublishedSku", scope);
        assertTrue(normalized(relation).contains("p.id=? AND p.shop_id=? AND p.status IN (1,2)"));
        assertTrue(normalized(relation).contains("s.id=?"));
        assertTrue(relation.getParameterMappings().stream().map(p -> p.getProperty()).toList().containsAll(scope.keySet()));
        var update = normalized(sql(StockRestockMapper.class, "addToStock",
            Map.of("sku", 31L, "quantity", 5L, "capacityLimit", 9_000_000_000_000_000L)));
        assertTrue(update.contains("capacity_qty=capacity_qty+?"));
        assertTrue(update.contains("available_qty=available_qty+?"));
        assertFalse(update.contains("reserved_qty") || update.contains("sold_qty"));
    }

    @Test void shipmentChecksShopScopeBeforeLockingOnlyTheOrderRow() {
        var args = Map.of("shard", 1, "order", 9L, "shop", 7L);
        assertTrue(normalized(sql(OrderReadMapper.class, "headerForShop", args)).contains("WHERE o.id=? AND o.shop_id=?"));
        assertTrue(normalized(sql(OrderReadMapper.class, "shipmentForShop", args)).contains("order_id=? AND shop_id=?"));
        assertEquals("SELECT user_id,status FROM order_01 WHERE id=? AND shop_id=? FOR UPDATE",
            normalized(sql(OrderWriteMapper.class, "lockForShipping", args)));
    }

    @Test void operationsPageAndCountApplySameScopedAndBoundSearch(){
        String keyword="O'Reilly tea 🍵";
        var args=Map.of("q",new ProductMapper.OperationsPageQuery(10,2,keyword,11L,12L),"size",24,"offset",24L);
        for(var id:List.of("operationsCount","operationsPage")){
            var query=sql(ProductMapper.class,id,args);
            assertTrue(normalized(query).contains("shop_id=? AND is_deleted=0 AND status=? AND LOCATE(?,name)>0 AND category_id=? AND brand_id=?"));
            assertFalse(normalized(query).contains(keyword));
            assertTrue(query.getParameterMappings().stream().map(p->p.getProperty()).toList()
                .containsAll(List.of("q.shop","q.status","q.keyword","q.category","q.brand")));
        }
        assertTrue(normalized(sql(ProductMapper.class,"operationsPage",args)).contains("id DESC LIMIT ? OFFSET ?"));
    }

    private static void bindsOwner(Class<?> type,String method,Map<String,?> args,String owner,String id){
        var q=sql(type,method,args);
        assertTrue(normalized(q).contains("user_id=?"),normalized(q));
        var properties=q.getParameterMappings().stream().map(p->p.getProperty()).toList();
        assertTrue(properties.containsAll(List.of(owner,id)),properties.toString());
    }
    private static BoundSql sql(Class<?> type,String method,Object args){
        return CONFIG.getMappedStatement(type.getName()+"."+method).getBoundSql(args);
    }
    private static String normalized(BoundSql sql){return sql.getSql().replaceAll("\\s+"," ").trim();}
}
