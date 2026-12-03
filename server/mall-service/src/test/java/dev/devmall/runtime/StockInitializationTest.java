package dev.devmall.runtime;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.mapper.ProductMapper;
import dev.devmall.runtime.mapper.StockInitializationMapper;
import dev.devmall.runtime.service.StorePolicy;
import dev.devmall.runtime.service.impl.StockInitializationServiceImpl;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class StockInitializationTest {
    private final StorePolicy policy=mock(StorePolicy.class);
    private final ProductMapper products=mock(ProductMapper.class);
    private final StockInitializationMapper stock=mock(StockInitializationMapper.class);
    private final TransactionTemplate tx=mock(TransactionTemplate.class);
    private final StockInitializationServiceImpl service=new StockInitializationServiceImpl(policy,products,stock,tx);

    @BeforeEach void fixture(){
        when(policy.requiredShop()).thenReturn(11L);
        when(products.ownsDraftSku(11,21,31)).thenReturn(true);
        when(tx.execute(any())).thenAnswer(i->i.<TransactionCallback<?>>getArgument(0).doInTransaction(new SimpleTransactionStatus()));
        when(stock.record(any())).thenReturn(1);
        when(stock.initialize(any())).thenReturn(1);
    }

    @Test void checksShopAndProductBeforeWritingOnlyOneStockRow(){
        assertEquals(404,assertThrows(Fault.class,()->service.initialize(41,21,32,"key","nonce",5)).status);
        verifyNoInteractions(stock);
        var receipt=service.initialize(41,21,31,"key","nonce",5);
        assertEquals("31",receipt.skuId());assertEquals(5,receipt.initialQuantity());
        var command=ArgumentCaptor.forClass(StockInitializationMapper.Command.class);
        var order=inOrder(stock);order.verify(stock).find(11,21,31);
        order.verify(stock).record(command.capture());order.verify(stock).initialize(command.getValue());
        assertEquals(41,command.getValue().actor());assertEquals(11,command.getValue().shop());
    }

    @Test void quantityBoundariesRejectBeforeRepository(){
        for(long amount:new long[]{0,-1,100_001,Long.MAX_VALUE})
            assertEquals(400,assertThrows(Fault.class,()->service.initialize(41,21,31,"key","nonce",amount)).status);
        verifyNoInteractions(policy,products,stock,tx);
    }

    @Test void onlyExactActorKeyAndAmountReplayWithoutRewriting(){
        when(stock.find(11,21,31)).thenReturn(Optional.of(new StockInitializationMapper.Initialized(31,41,"key",5)));
        assertEquals(5,service.initialize(41,21,31,"key","fresh",5).initialQuantity());
        assertEquals(409,assertThrows(Fault.class,()->service.initialize(41,21,31,"key","nonce",6)).status);
        assertEquals(409,assertThrows(Fault.class,()->service.initialize(42,21,31,"key","nonce",5)).status);
        assertEquals(409,assertThrows(Fault.class,()->service.initialize(41,21,31,"different","nonce",5)).status);
        verify(stock,never()).record(any());verify(stock,never()).initialize(any());
    }

    @Test void duplicateClaimReadsCommittedWinnerNotFromTheRolledBackSnapshot(){
        when(stock.find(11,21,31)).thenReturn(Optional.empty())
            .thenReturn(Optional.of(new StockInitializationMapper.Initialized(31,41,"key",5)));
        when(stock.record(any())).thenThrow(new DuplicateKeyException("fixture race"));
        assertEquals(5,service.initialize(41,21,31,"key","nonce",5).initialQuantity());
        verify(stock,times(2)).find(11,21,31);verify(stock,never()).initialize(any());
    }

    @Test void readShowsInitialCountOnlyForSkusFromScopedProduct(){
        when(products.draftSkus(11,21)).thenReturn(List.of(new ProductMapper.DraftSku(31,"白色")));
        when(stock.rows(11,21)).thenReturn(List.of(new StockInitializationMapper.Initialized(31,41,"key",6)));
        var row=service.draftInventory(21).getFirst();
        assertEquals("白色",row.spec());assertEquals(6L,row.initialQuantity());
        assertEquals(404,assertThrows(Fault.class,()->service.draftInventory(22)).status);
        verify(stock,never()).rows(11,22);
    }
}
