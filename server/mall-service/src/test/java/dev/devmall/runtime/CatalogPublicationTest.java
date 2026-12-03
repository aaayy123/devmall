package dev.devmall.runtime;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.mapper.CatalogPublicationMapper;
import dev.devmall.runtime.mapper.CatalogPublicationMapper.Variant;
import dev.devmall.runtime.mapper.StockInitializationMapper;
import dev.devmall.runtime.service.StorePolicy;
import dev.devmall.runtime.service.impl.CatalogPublicationServiceImpl;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class CatalogPublicationTest {
    private final CatalogPublicationMapper m=mock(CatalogPublicationMapper.class);
    private final StockInitializationMapper stock=mock(StockInitializationMapper.class);
    private final StorePolicy store=mock(StorePolicy.class);
    private final TransactionTemplate tx=mock(TransactionTemplate.class);
    private final CatalogPublicationServiceImpl service=new CatalogPublicationServiceImpl(m,stock,store,tx);
    private final List<Variant> variants=List.of(new Variant(31,1500,0),new Variant(32,1000,0));

    @BeforeEach void defaults(){
        when(store.requiredShop()).thenReturn(11L);
        when(m.state(11,21)).thenReturn(Optional.of(0));
        when(m.lockState(11,21)).thenReturn(Optional.of(0));
        when(m.variants(11,21)).thenReturn(variants);
        when(m.lockVariants(11,21)).thenReturn(variants);
        when(stock.readySkus(11,21)).thenReturn(List.of(31L,32L));
        when(m.record(any())).thenReturn(1);
        when(m.enableVariants(11,21)).thenReturn(2);
        when(m.publish(11,21,1000)).thenReturn(1);
        when(tx.execute(any())).thenAnswer(i->i.<TransactionCallback<?>>getArgument(0).doInTransaction(new SimpleTransactionStatus()));
    }

    @Test void foreignProductDoesNotReachInventoryOrTransaction(){
        assertEquals(404,assertThrows(Fault.class,()->service.publish(41,22,"key","nonce")).status);
        verifyNoInteractions(stock,tx);verify(m,never()).record(any());
    }

    @Test void notEveryDraftSkuHasStockSoNoTransactionBegins(){
        when(stock.readySkus(11,21)).thenReturn(List.of(31L));
        assertEquals("DRAFT_STOCK_REQUIRED",assertThrows(Fault.class,()->service.publish(41,21,"key","nonce")).code);
        verifyNoInteractions(tx);verify(m,never()).publish(anyLong(),anyLong(),anyLong());
    }

    @Test void verifiedInventoryPrecedesLockedCatalogWriteWithMinimumVariantPrice(){
        var receipt=service.publish(41,21,"key","nonce");
        assertEquals("21",receipt.productId());assertEquals(2,receipt.activatedSkus());
        var sequence=inOrder(stock,tx,m);
        sequence.verify(stock).readySkus(11,21);
        sequence.verify(tx).execute(any());
        sequence.verify(m).lockState(11,21);
        sequence.verify(m).lockVariants(11,21);
        sequence.verify(m).record(argThat(c->c.actor()==41 && c.shop()==11 && c.skuCount()==2));
        sequence.verify(m).enableVariants(11,21);
        sequence.verify(m).publish(11,21,1000);
    }

    @Test void changedDraftUnderLockCannotPublish(){
        when(m.lockVariants(11,21)).thenReturn(List.of(variants.getFirst()));
        assertEquals("DRAFT_SKUS_CHANGED",assertThrows(Fault.class,()->service.publish(41,21,"key","nonce")).code);
        verify(m,never()).record(any());verify(m,never()).enableVariants(anyLong(),anyLong());
    }

    @Test void exactReplayReturnsHistoricalReceiptEvenIfProductWasTakenDown(){
        when(m.state(11,21)).thenReturn(Optional.of(2));
        when(m.recorded(11,21)).thenReturn(Optional.of(new CatalogPublicationMapper.Publication(41,"key",2)));
        assertEquals(2,service.publish(41,21,"key","fresh").activatedSkus());
        assertEquals(409,assertThrows(Fault.class,()->service.publish(42,21,"key","nonce")).status);
        verifyNoInteractions(stock,tx);verify(m,never()).publish(anyLong(),anyLong(),anyLong());
    }

    @Test void returnsConcurrentMatchingReceiptIfStatusChangedDuringSnapshot(){
        when(m.variants(11,21)).thenReturn(List.of(new Variant(31,1000,1)));
        when(m.recorded(11,21)).thenReturn(Optional.empty())
            .thenReturn(Optional.of(new CatalogPublicationMapper.Publication(41,"key",1)));
        assertEquals(1,service.publish(41,21,"key","nonce").activatedSkus());
        verifyNoInteractions(stock,tx);
    }
}
