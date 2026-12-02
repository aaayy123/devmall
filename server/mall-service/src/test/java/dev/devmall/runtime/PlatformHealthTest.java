package dev.devmall.runtime;

import dev.devmall.runtime.mapper.AccountMapper;
import dev.devmall.runtime.mapper.ProductMapper;
import dev.devmall.runtime.service.CatalogService;
import dev.devmall.runtime.service.OrderService;
import dev.devmall.runtime.service.RateLimitService;
import dev.devmall.runtime.service.impl.PlatformReadServiceImpl;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PlatformHealthTest {
    private final AccountMapper accounts=mock(AccountMapper.class);
    private final RateLimitService limits=mock(RateLimitService.class);
    private final PlatformReadServiceImpl service=new PlatformReadServiceImpl(accounts,mock(ProductMapper.class),
        mock(OrderService.class),mock(CatalogService.class),limits);

    @Test void roleSeedIsNotNeededForHealth() {
        assertEquals(Map.of("status","UP"),service.health());
        verify(accounts).probe();
        verify(limits).health();
    }

    @Test void unavailableDatabaseStillFailsHealth() {
        when(accounts.probe()).thenThrow(new DataAccessResourceFailureException("database unavailable"));
        assertThrows(DataAccessResourceFailureException.class,service::health);
        verifyNoInteractions(limits);
    }
}
