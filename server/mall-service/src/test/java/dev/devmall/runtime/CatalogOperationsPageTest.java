package dev.devmall.runtime;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.mapper.ProductMapper;
import dev.devmall.runtime.mapper.PromotionMapper;
import dev.devmall.runtime.mapper.SearchMapper;
import dev.devmall.runtime.mapper.StockMapper;
import dev.devmall.runtime.service.SandboxPaymentService;
import dev.devmall.runtime.service.StorePolicy;
import dev.devmall.runtime.service.impl.CatalogServiceImpl;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class CatalogOperationsPageTest {
    private final ProductMapper mapper=mock(ProductMapper.class);
    private final StorePolicy shop=mock(StorePolicy.class);
    private final TransactionTemplate tx=mock(TransactionTemplate.class);
    private final CatalogServiceImpl service=new CatalogServiceImpl(mock(SandboxPaymentService.class),shop,mapper,
        mock(StockMapper.class),mock(SearchMapper.class),mock(PromotionMapper.class),tx);

    @BeforeEach void defaults(){
        when(shop.requiredShop()).thenReturn(9L);
        when(tx.execute(any())).thenAnswer(i->i.<TransactionCallback<?>>getArgument(0).doInTransaction(new SimpleTransactionStatus()));
    }

    @Test void pageAndTotalUseSameScopedQueryAndReadTransaction(){
        var query=new ProductMapper.OperationsPageQuery(9,1,"茶 O'Reilly 🍵",4L,14L);
        when(mapper.operationsCount(query)).thenReturn(40L);
        when(mapper.operationsPage(query,24,24)).thenReturn(List.of(new ProductMapper.Managed("17","茶","4","9",120,1)));
        var p=service.operationsPage(1,"  茶 O'Reilly 🍵  ",4L,14L,2,24);
        assertEquals(40,p.total());assertEquals(2,p.page());assertEquals(24,p.size());assertEquals("17",p.list().getFirst().id());
        var order=inOrder(tx,shop,mapper);
        order.verify(tx).execute(any());order.verify(shop).requiredShop();
        order.verify(mapper).operationsCount(query);order.verify(mapper).operationsPage(query,24,24);
    }

    @Test void nonpositiveDefaultsAndEmptyPageDoNotQueryRows(){
        var page=service.operationsPage(null,"  ",null,null,-10,0);
        assertEquals(1,page.page());assertEquals(24,page.size());assertEquals(0,page.total());assertTrue(page.list().isEmpty());
        verify(mapper).operationsCount(new ProductMapper.OperationsPageQuery(9,null,"",null,null));
        verify(mapper,never()).operationsPage(any(),anyLong(),anyInt());
    }

    @Test void capsSizeAndClampsPageBeyondResultSet(){
        var query=new ProductMapper.OperationsPageQuery(9,2,"",null,null);
        when(mapper.operationsCount(query)).thenReturn(51L);
        when(mapper.operationsPage(query,50,50)).thenReturn(List.of());
        var page=service.operationsPage(2,null,null,null,8,10_000);
        assertEquals(50,page.size());assertEquals(2,page.page());
        verify(mapper).operationsPage(query,50,50);
    }

    @Test void longKeywordInvalidStatusAndExtremeOffsetsRejectBeforeQuerying(){
        assertEquals("INVALID_PAGE",assertThrows(Fault.class,()->service.operationsPage(3,null,null,null,1,24)).code);
        assertEquals("INVALID_PAGE",assertThrows(Fault.class,()->service.operationsPage(null,"a".repeat(81),null,null,1,24)).code);
        assertEquals("INVALID_PAGE",assertThrows(Fault.class,()->service.operationsPage(null,null,null,null,Integer.MAX_VALUE,50)).code);
        verifyNoInteractions(mapper,tx,shop);
    }
}
