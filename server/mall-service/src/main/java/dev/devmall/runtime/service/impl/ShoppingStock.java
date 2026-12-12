package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.mapper.ProductMapper;
import dev.devmall.runtime.mapper.StockMapper;
import dev.devmall.runtime.service.AssistantService.Card;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

/** Seek in price order, looking one row ahead per batch. Only offer alerts for real zero balances. */
record ShoppingStock(List<Card> available, List<Card> waiting, Long overBudget, boolean truncated) {
    private static final int PAGE = 60;
    private static final int MAX_PAGES = 5;

    static ShoppingStock find(ProductMapper catalog, StockMapper stock, long shop, String keyword, Long budget) {
        var available = new ArrayList<Card>();
        var waiting = new ArrayList<Card>();
        var seen = new HashSet<Long>();
        Long afterPrice = null;
        Long afterSku = null;
        for (int page = 0; page < MAX_PAGES; page++) {
            var rows = catalog.shoppingOptions(shop, keyword, afterPrice, afterSku);
            if (rows.isEmpty()) break;
            var batch = rows.subList(0, Math.min(PAGE, rows.size()));
            var balances = new HashMap<Long, Long>();
            var ids = batch.stream().map(row -> Ids.read(row.skuId())).toList();
            stock.availableQuantities(ids).forEach(row -> balances.put(row.sku(), row.available()));
            for (var row : batch) {
                long sku = Ids.read(row.skuId());
                Long qty = balances.get(sku);
                if (!seen.add(sku) || qty == null) continue;
                boolean over = budget != null && row.salePrice() > budget;
                if (qty > 0) {
                    if (over) return new ShoppingStock(available, waiting, row.salePrice(), false);
                    available.add(card(row, ""));
                    if (available.size() == 5) return new ShoppingStock(available, waiting, null, false);
                } else if (qty == 0 && !over && waiting.size() < 3) {
                    waiting.add(card(row, " · 缺货"));
                }
            }
            if (rows.size() <= PAGE) break;
            if (page + 1 == MAX_PAGES) return new ShoppingStock(available, waiting, null, true);
            afterPrice = batch.getLast().salePrice();
            afterSku = ids.getLast();
        }
        return new ShoppingStock(available, waiting, null, false);
    }

    private static Card card(ProductMapper.Row row, String suffix) {
        return new Card("product-detail", row.id(), row.skuId(), row.name(),
            row.spec() + " · ¥" + BigDecimal.valueOf(row.salePrice(), 2) + suffix);
    }
}
