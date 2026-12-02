package dev.devmall.runtime;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.common.Secrets;
import dev.devmall.runtime.config.SecurityConfig;
import dev.devmall.runtime.mapper.AccountMapper;
import dev.devmall.runtime.mapper.ProductMapper;
import dev.devmall.runtime.service.RateLimitService;
import dev.devmall.runtime.service.StorePolicy;
import dev.devmall.runtime.service.impl.AccountServiceImpl;
import java.sql.Timestamp;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AccountSessionContractsTest {
    private static final String COOKIE="a".repeat(43), REPLACEMENT="b".repeat(43);
    private static final Timestamp EXPIRY=Timestamp.from(Instant.parse("2030-01-20T12:00:00Z"));
    private final AccountMapper mapper=mock(AccountMapper.class);
    private final TransactionTemplate tx=mock(TransactionTemplate.class);
    private final Ids ids=mock(Ids.class);
    private final Secrets secrets=mock(Secrets.class);
    private final JwtEncoder encoder=mock(JwtEncoder.class);
    private final RateLimitService limits=mock(RateLimitService.class);
    private final AccountServiceImpl service=new AccountServiceImpl(mapper,mock(ProductMapper.class),tx,ids,secrets,
        encoder,limits,mock(StorePolicy.class),"dev");

    @BeforeEach void transaction(){
        when(tx.execute(any())).thenAnswer(invocation->invocation.<TransactionCallback<?>>getArgument(0).doInTransaction(new SimpleTransactionStatus()));
    }

    @Test void aUsedRefreshRevokesFamilyBeforeReturningUnauthorized(){
        when(mapper.lockSession(Secrets.digest(COOKIE))).thenReturn(new AccountMapper.Session(31,43,56,1,EXPIRY,true));
        assertEquals(401,assertThrows(Fault.class,()->service.refresh(COOKIE,"loopback-test")).status);
        var order=inOrder(mapper);
        order.verify(mapper).lockSession(Secrets.digest(COOKIE));order.verify(mapper).revokeFamily(56);
        verifyNoMoreInteractions(mapper);verifyNoInteractions(encoder,secrets);
    }

    @Test void validRefreshConsumesBeforeIssuingAndDoesNotExtendFamilyExpiry(){
        when(mapper.lockSession(Secrets.digest(COOKIE))).thenReturn(new AccountMapper.Session(31,43,56,0,EXPIRY,true));
        when(mapper.findById(43)).thenReturn(new AccountMapper.User(43,"qa-user","QA",null,1,12,EXPIRY,"CUSTOMER",null,null));
        when(ids.next()).thenReturn(73L);when(secrets.token()).thenReturn(REPLACEMENT);
        when(encoder.encode(any())).thenReturn(token("56","43",12));
        var result=service.refresh(COOKIE,"loopback-test");
        assertEquals(REPLACEMENT,result.refresh());assertEquals("43",result.account().id());
        var order=inOrder(mapper);
        order.verify(mapper).consumeToken(31);
        order.verify(mapper).rotateToken(73,43,56,31,Secrets.digest(REPLACEMENT),EXPIRY);
        var encoded=ArgumentCaptor.forClass(JwtEncoderParameters.class);verify(encoder).encode(encoded.capture());
        var claims=encoded.getValue().getClaims();
        assertEquals("56",claims.getClaimAsString("sid"));assertEquals("43",claims.getSubject());
        assertEquals(SecurityConfig.AUDIENCE,claims.getAudience().getFirst());
        assertEquals(1200,claims.getExpiresAt().getEpochSecond()-claims.getIssuedAt().getEpochSecond());
    }

    @Test void expiredFamilyAndMalformedCookieCannotWriteRotation(){
        when(mapper.lockSession(Secrets.digest(COOKIE))).thenReturn(new AccountMapper.Session(31,43,56,0,EXPIRY,false));
        assertEquals(401,assertThrows(Fault.class,()->service.refresh("malformed","loopback-test")).status);
        assertEquals(401,assertThrows(Fault.class,()->service.refresh(COOKIE,"loopback-test")).status);
        verify(mapper).lockSession(Secrets.digest(COOKIE));verifyNoMoreInteractions(mapper);verifyNoInteractions(encoder,secrets);
    }

    @Test void logoutUsesBothFamilyAndAuthenticatedAccountAndDoesNotTreatBadCookieAsAToken(){
        service.logout("malformed",token("56","43",12));
        verify(mapper).revokeOwnedFamily(56,43);verifyNoMoreInteractions(mapper);
    }

    @Test void accessRequiresAccountFamilyAndTokenVersionAndFailsClosedOnStoreFailure(){
        when(mapper.activeFamily(56,43,12)).thenReturn(true).thenThrow(new DataAccessResourceFailureException("fixture offline"));
        assertTrue(service.active(token("56","43",12)));
        assertFalse(service.active(token("56","43",12)));
        assertFalse(service.active(token("56","43","12")));assertFalse(service.active(token("invalid","43",12)));
        verify(mapper,times(2)).activeFamily(56,43,12);verifyNoMoreInteractions(mapper);
    }

    private static Jwt token(String sid,String subject,Object version){
        return Jwt.withTokenValue("unit-test-encoded-token").header("alg","HS256")
            .subject(subject).claim("sid",sid).claim("ver",version).claim("role","CUSTOMER").build();
    }
}
