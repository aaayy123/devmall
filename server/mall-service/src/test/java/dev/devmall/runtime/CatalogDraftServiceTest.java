package dev.devmall.runtime;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.common.Secrets;
import dev.devmall.runtime.mapper.CatalogDraftMapper;
import dev.devmall.runtime.service.CatalogDraftService.DraftInput;
import dev.devmall.runtime.service.StorePolicy;
import dev.devmall.runtime.service.impl.CatalogDraftServiceImpl;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class CatalogDraftServiceTest {
    private final CatalogDraftMapper mapper=mock(CatalogDraftMapper.class);
    private final TransactionTemplate tx=mock(TransactionTemplate.class);
    private final StorePolicy policy=mock(StorePolicy.class);
    private final Ids ids=mock(Ids.class);
    private final CatalogDraftServiceImpl service=new CatalogDraftServiceImpl(mapper,tx,policy,ids);
    private final DraftInput input=new DraftInput(5,null,"  咖啡 ☕  ","","原味",100,150);

    @BeforeEach void storage(){
        when(tx.execute(any())).thenAnswer(invocation->invocation.<TransactionCallback<?>>getArgument(0).doInTransaction(new SimpleTransactionStatus()));
        when(policy.requiredShop()).thenReturn(31L);
        when(ids.next()).thenReturn(90L,91L);
        when(mapper.claim(any())).thenReturn(1);
        when(mapper.insertProduct(any(),any())).thenReturn(1);
        when(mapper.insertSku(any(),any())).thenReturn(1);
    }

    @Test void assignsResourcesOnlyFromStorePolicyAndAuthenticatedActor(){
        var result=service.create(21,"command","nonce",input);
        assertEquals("90",result.productId());assertEquals("91",result.skuId());
        var command=ArgumentCaptor.forClass(CatalogDraftMapper.Command.class);
        var fields=ArgumentCaptor.forClass(CatalogDraftMapper.Fields.class);
        var order=inOrder(mapper);
        order.verify(mapper).recorded(31,21,"command");
        order.verify(mapper).claim(command.capture());
        order.verify(mapper).insertProduct(eq(command.getValue()),fields.capture());
        order.verify(mapper).insertSku(eq(command.getValue()),eq(fields.getValue()));
        assertEquals(31,command.getValue().shop());assertEquals(21,command.getValue().actor());
        assertEquals("咖啡 ☕",fields.getValue().name());assertEquals(5,fields.getValue().category());
    }

    @Test void validatesMoneyAndWhitespaceBeforePersistence(){
        for(var bad:new DraftInput[]{new DraftInput(5,null,"x","","x",0,150),new DraftInput(5,null,"x","","x",151,150),
            new DraftInput(5,null,"x","","x",1,Long.MAX_VALUE),new DraftInput(5,null,"\u00a0\u200b","","x",1,1),
            new DraftInput(5,null,"a\nb","","x",1,1),new DraftInput(5,null,"a".repeat(129),"","x",1,1)}){
            assertEquals("INVALID_INPUT",assertThrows(Fault.class,()->service.create(21,"key","nonce",bad)).code);
        }
        verifyNoInteractions(mapper);
    }

    @Test void invalidCategoryDoesNotInsertSku(){
        when(mapper.insertProduct(any(),any())).thenReturn(0);
        assertEquals("INVALID_DRAFT_CATEGORY",assertThrows(Fault.class,()->service.create(21,"key","nonce",input)).code);
        verify(mapper,never()).insertSku(any(),any());
    }

    @Test void sameNormalizedSubmissionReadsOnlyRecordedResultAndDifferentBodyConflicts(){
        service.create(21,"key","nonce",input);
        var command=ArgumentCaptor.forClass(CatalogDraftMapper.Command.class);
        verify(mapper).claim(command.capture());
        var oldHash=Secrets.digest(String.join("\u001f","5","咖啡 ☕","","原味","100","150"));
        assertArrayEquals(oldHash,command.getValue().hash());
        when(mapper.recorded(31,21,"key")).thenReturn(Optional.of(new CatalogDraftMapper.Recorded("90","91",command.getValue().hash())));
        assertEquals("90",service.create(21,"key","fresh",new DraftInput(5,null,"咖啡 ☕","","原味",100,150)).productId());
        assertEquals("DRAFT_REQUEST_CONFLICT",assertThrows(Fault.class,()->service.create(21,"key","fresh",
            new DraftInput(5,null,"咖啡 ☕","","原味",101,150))).code);
        assertEquals("DRAFT_REQUEST_CONFLICT",assertThrows(Fault.class,()->service.create(21,"key","fresh",
            new DraftInput(5,7L,"咖啡 ☕","","原味",100,150))).code);
        verify(mapper,times(1)).claim(any());verify(mapper,times(1)).insertProduct(any(),any());
    }

    @Test void nonceClaimedByDifferentRequestDoesNotWriteProducts(){
        when(mapper.claim(any())).thenThrow(new DuplicateKeyException("already claimed"));
        assertEquals("DRAFT_REQUEST_CONFLICT",assertThrows(Fault.class,()->service.create(21,"key","nonce",input)).code);
        verify(mapper,times(2)).recorded(31,21,"key");
        verify(mapper,never()).insertProduct(any(),any());
    }
}
