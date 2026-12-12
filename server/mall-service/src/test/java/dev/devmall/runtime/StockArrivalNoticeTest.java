package dev.devmall.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.mapper.FavoriteMapper;
import dev.devmall.runtime.mapper.MessageMapper;
import dev.devmall.runtime.mapper.OrderAfterSaleMapper;
import dev.devmall.runtime.mapper.StockArrivalMapper;
import dev.devmall.runtime.mapper.StockRestockCatalogMapper;
import dev.devmall.runtime.service.CatalogService;
import dev.devmall.runtime.service.MessageService;
import dev.devmall.runtime.service.StorePolicy;
import dev.devmall.runtime.service.impl.MessageServiceImpl;
import java.sql.Timestamp;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

class StockArrivalNoticeTest {
    private final StorePolicy policy = mock(StorePolicy.class);
    private final StockRestockCatalogMapper catalog = mock(StockRestockCatalogMapper.class);
    private final StockArrivalMapper arrivals = mock(StockArrivalMapper.class);
    private final MessageService service = new MessageServiceImpl(mock(MessageMapper.class), mock(FavoriteMapper.class),
        mock(TransactionTemplate.class), mock(Ids.class), mock(CatalogService.class), policy, mock(OrderAfterSaleMapper.class),
        arrivals, catalog);

    @Test void staffAndLegacySessionsCannotReadArrivalHistory() {
        assertTrue(service.notices(41, false).isEmpty());
        assertEquals(404, assertThrows(Fault.class, () -> service.read(41, false, "arrival-51")).status);
        when(policy.legacy()).thenReturn(true);
        assertTrue(service.notices(41, true).isEmpty());
        assertEquals(404, assertThrows(Fault.class, () -> service.read(41, true, "arrival-51")).status);
        verifyNoInteractions(arrivals, catalog);
    }

    @Test void checksTheLiveVariantAndOwnershipForBothListingAndReading() {
        when(policy.requiredShop()).thenReturn(11L);
        var rows = List.of(new StockArrivalMapper.Notice(51, 21, 31, "测试商品", "标准", new Timestamp(1000), false));
        when(arrivals.notices(11, 41, null)).thenReturn(rows);
        when(arrivals.notices(11, 41, 51L)).thenReturn(rows);
        assertTrue(service.notices(41, true).isEmpty());
        assertEquals(404, assertThrows(Fault.class, () -> service.read(41, true, "arrival-51")).status);
        when(catalog.liveVariants(11, List.of(31L))).thenReturn(List.of(
            new StockRestockCatalogMapper.LiveVariant(31, 21, "测试商品", "标准")));
        var notice = service.notices(41, true).getFirst();
        assertEquals("arrival-51", notice.id());
        assertEquals(new MessageService.ArrivalLink("21", "31"), notice.arrival());
        assertEquals(404, assertThrows(Fault.class, () -> service.read(42, true, "arrival-51")).status);
        service.read(41, true, notice.id());
        verify(arrivals).markRead(11, 41, 51);
    }
}
