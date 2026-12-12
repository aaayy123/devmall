package dev.devmall.runtime.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import dev.devmall.runtime.mapper.ProductMapper;
import dev.devmall.runtime.mapper.StockMapper;
import java.util.List;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;

class ShoppingStockTest {
    private final ProductMapper products = mock(ProductMapper.class);
    private final StockMapper stock = mock(StockMapper.class);

    private static ProductMapper.Row row(long sku) {
        return new ProductMapper.Row("12", Long.toString(sku), "1", "2", "咖啡", "", "规格" + sku, 100, null, false);
    }

    @Test void seeksBeyondSixtySoldOutVariantsAtTheSamePrice() {
        var first = LongStream.rangeClosed(1, 61).mapToObj(ShoppingStockTest::row).toList();
        when(products.shoppingOptions(1, "咖啡", null, null)).thenReturn(first);
        when(products.shoppingOptions(1, "咖啡", 100L, 60L)).thenReturn(List.of(row(61)));
        when(stock.availableQuantities(anyList())).thenAnswer(call ->
            call.<List<Long>>getArgument(0).stream().map(id -> new StockMapper.Quantity(id, id == 61 ? 1 : 0)).toList());
        var result = ShoppingStock.find(products, stock, 1, "咖啡", 100L);
        assertEquals("61", result.available().getFirst().skuId());
        assertFalse(result.truncated());
        assertNull(result.overBudget());
        assertEquals(3, result.waiting().size());
    }

    @Test void distinguishesAnUnknownBalanceFromAnAlertEligibleSku() {
        when(products.shoppingOptions(1, "咖啡", null, null)).thenReturn(List.of(row(8), row(9)));
        when(stock.availableQuantities(anyList())).thenReturn(List.of(new StockMapper.Quantity(9, 0)));
        var result = ShoppingStock.find(products, stock, 1, "咖啡", 100L);
        assertTrue(result.available().isEmpty());
        assertEquals(1, result.waiting().size());
        assertEquals("9", result.waiting().getFirst().skuId());
        assertTrue(ShoppingStock.find(products, stock, 1, "咖啡", 99L).waiting().isEmpty());
    }

    @Test void stopsAtFirstOverBudgetInStockVariant() {
        when(products.shoppingOptions(1, "", null, null)).thenReturn(List.of(row(1)));
        when(stock.availableQuantities(anyList())).thenReturn(List.of(new StockMapper.Quantity(1, 4)));
        var result = ShoppingStock.find(products, stock, 1, "", 99L);
        assertEquals(100L, result.overBudget());
        assertTrue(result.available().isEmpty());
        assertTrue(result.waiting().isEmpty());
    }
}
