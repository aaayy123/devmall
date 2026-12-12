package dev.devmall.runtime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import dev.devmall.runtime.mapper.OrderReviewMapper;
import dev.devmall.runtime.service.OrderReviewService.Status;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class OrderReviewMapperTest {
    private static final MybatisConfiguration CONFIG = new MybatisConfiguration();

    @BeforeAll static void setup() throws Exception {
        for (String name : List.of("OrderShardTables.xml", "OrderReviewMapper.xml")) {
            try (var xml = Files.newInputStream(Path.of("src/main/resources/mapper", name))) {
                new XMLMapperBuilder(xml, CONFIG, name, CONFIG.getSqlFragments()).parse();
            }
        }
    }

    @Test void purchasesAreResolvedFromThePaidOrderAndMatchingOwnerInEveryShard() {
        for (int i = 0; i < 8; i++) {
            var params = Map.of("owner", new OrderReviewMapper.Owner(11, 41, 64 + i), "shard", i, "lock", true);
            assertTrue(sql("eligible", params).endsWith("FOR UPDATE"));
            var create = sql("submit", params);
            assertTrue(create.contains("FROM order_0" + i + " o") && create.contains("JOIN order_item_0" + i + " i"));
            assertTrue(create.contains("i.order_id=o.id AND i.user_id=o.user_id AND i.shop_id=o.shop_id"));
            assertTrue(create.contains("o.id=? AND o.user_id=? AND o.shop_id=?"));
            assertTrue(create.contains("o.status=50 AND f.phase=4 AND i.sku_id=?"));
        }
    }

    @Test void publicListAndDistributionOnlySeeApprovedItemsForActiveVariants() {
        for (String name : List.of("counts", "published")) {
            var empty = new OrderReviewMapper.Visible(11, 21, List.of());
            assertTrue(sql(name, Map.of("scope", empty)).contains("AND 1=0"));
            var active = new OrderReviewMapper.Visible(11, 21, List.of(31L, 32L));
            String query = sql(name, Map.of("scope", active, "rating", 5, "before", 100L, "limit", 21));
            assertTrue(query.contains("d.verdict='APPROVED'") && query.contains("r.shop_id=? AND r.product_id=?"));
            assertTrue(query.contains("r.sku_id IN"));
            assertFalse(query.contains("r.user_id") || query.contains("r.order_id") || query.contains("d.note"));
        }
    }

    @Test void decisionAndQueueAlwaysConstrainTheStore() {
        String pending = sql("queue", Map.of("shop", 11, "status", Status.PENDING, "order", 66, "limit", 21));
        assertTrue(pending.contains("r.shop_id=? AND d.review_id IS NULL AND r.order_id=?"));
        String approved = sql("queue", Map.of("shop", 11, "status", Status.APPROVED, "limit", 21));
        assertTrue(approved.contains("r.shop_id=? AND d.verdict=?"));
        assertTrue(sql("decide", Map.of()).contains("r.id=? AND r.shop_id=?"));
    }

    private static String sql(String name, Map<String, ?> params) {
        return CONFIG.getMappedStatement(OrderReviewMapper.class.getName() + "." + name)
            .getBoundSql(params).getSql().replaceAll("\\s+", " ").trim();
    }
}
