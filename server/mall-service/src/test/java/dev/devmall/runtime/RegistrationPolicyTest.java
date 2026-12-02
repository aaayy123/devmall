package dev.devmall.runtime;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.common.Secrets;
import dev.devmall.runtime.mapper.AccountMapper;
import dev.devmall.runtime.mapper.ProductMapper;
import dev.devmall.runtime.service.RateLimitService;
import dev.devmall.runtime.service.StorePolicy;
import dev.devmall.runtime.service.impl.AccountServiceImpl;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RegistrationPolicyTest {
    private final AccountMapper mapper=mock(AccountMapper.class);
    private final RateLimitService limits=mock(RateLimitService.class);
    private final TransactionTemplate transaction=mock(TransactionTemplate.class);
    private final Secrets secrets=mock(Secrets.class);
    private static final String IP="127.0.0.1";
    private static final String PASSWORD="FixturePass124!";

    private AccountServiceImpl service(String mode) {
        return new AccountServiceImpl(mapper,mock(ProductMapper.class),transaction,mock(Ids.class),
            secrets,mock(JwtEncoder.class),limits,mock(StorePolicy.class),mode);
    }

    @Test void prodAndUnknownModesRejectContactsBeforeDatabaseAccess() {
        for(String mode:new String[]{"prod","preview","DEV","",null}) {
            var service=service(mode);
            assertEquals(List.of("username"),service.registrationOptions().channels());
            for(var fault:new Fault[]{
                assertThrows(Fault.class,()->service.register("测试昵称",null,"buyer@example.com",null,PASSWORD,IP)),
                assertThrows(Fault.class,()->service.register("测试昵称",null,null,"13800138000",PASSWORD,IP))}) {
                assertEquals(403,fault.status);
                assertEquals("CONTACT_REGISTRATION_DISABLED",fault.code);
            }
        }
        verifyNoInteractions(mapper,transaction,secrets);
        verify(limits,times(10)).hit("register-ip",IP,10,600);
    }

    @Test void devAdvertisesContactChannelsAndRegisterRejectsMobileShapedUsername() {
        var service=service("dev");
        assertEquals(List.of("email","phone"),service.registrationOptions().channels());
        var fault=assertThrows(Fault.class,()->service.register("测试昵称","13800138000",null,null,PASSWORD,IP));
        assertEquals("INVALID_REGISTER_IDENTIFIER",fault.code);
        verifyNoInteractions(mapper,transaction,secrets);
    }

    @Test void prodContactLoginStillUsesContactLookup() {
        var digest=new byte[32];
        when(secrets.contactLookup(any())).thenReturn(digest);
        when(secrets.privateKey(IP)).thenReturn("00".repeat(32));
        var fault=assertThrows(Fault.class,()->service("prod").login(null,"buyer@example.com",null,PASSWORD,IP));
        assertEquals("INVALID_CREDENTIALS",fault.code);
        verify(mapper).findByEmail(digest);
    }
}
