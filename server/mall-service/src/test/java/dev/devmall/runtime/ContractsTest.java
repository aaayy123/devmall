package dev.devmall.runtime;

import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.common.Secrets;
import dev.devmall.runtime.config.DomainDatabase;
import dev.devmall.runtime.common.AccountInput;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class ContractsTest {
    @Test void rejectsInvalidOrOverflowingIds() {
        for (String id : Arrays.asList(null,"0","-1","+1","1.0","1e2"," 1","092","9223372036854775808","１１")) {
            var ex=assertThrows(Fault.class,()->Ids.read(id)); assertEquals("INVALID_ID",ex.code);
        }
        assertEquals(Long.MAX_VALUE,Ids.read(Long.toString(Long.MAX_VALUE)));
    }
    @Test void restrictsShardIdentifiersAndAlignsAllEightBuckets() {
        Set<String> names=new HashSet<>();
        for(long id=800;id<808;id++){
            names.add(Ids.orderTable("order",id));
            assertEquals(Ids.orderTable("order",id).substring(6),Ids.orderTable("order_item",id).substring(11));
        }
        assertEquals(8,names.size());
        assertThrows(IllegalArgumentException.class,()->Ids.orderTable("order template",800));
    }
    @Test void passwordPolicyUsesUtf8BcryptBoundaryAndRejectsWhitespaceOnlyNickname() {
        assertFalse(AccountInput.validPassword("123456789012"));
        assertFalse(AccountInput.validPassword("Test1234567"));
        assertFalse(AccountInput.validPassword("A7"+"测".repeat(24)));
        assertTrue(AccountInput.validPassword("A7"+"测".repeat(23)));
        assertThrows(Fault.class,()->AccountInput.nickname("  \u3000  "));
        assertThrows(Fault.class,()->AccountInput.nickname("正常\n昵称"));
        assertEquals("dev-buyer",AccountInput.username(" ＤＥＶ-BUYER "));
    }
    @Test void registrationIdentifiersNormalizeByChannelAndRejectAmbiguousInputs() {
        usingIdentifier(AccountInput.Kind.USERNAME,"dev-admin",AccountInput.identifier(" ＤＥＶ-ADMIN ",null,null));
        usingIdentifier(AccountInput.Kind.EMAIL,"a.li+mall@example.com",AccountInput.identifier(null," A.LI+mall@EXAMPLE.com ",null));
        usingIdentifier(AccountInput.Kind.PHONE,"13800138000",AccountInput.identifier(null,null," ＋８６１３８００１３８０００ "));
        assertNull(AccountInput.identifier(null,null,null));
        assertNull(AccountInput.identifier("dev-admin","a@example.com",null));
        assertNull(AccountInput.identifier(null,"a@example.com","13800138000"));
        for(String email:List.of("","a..b@example.com","a@-demo.com","a@test","a\n@demo.com","a".repeat(65)+"@example.com")){
            assertNull(AccountInput.identifier(null,email,null),email);
        }
        for(String phone:List.of("","12345678901","1380013800","8613800138000","+113800138000","1380013800😀")){
            assertNull(AccountInput.identifier(null,null,phone),phone);
        }
    }

    private static void usingIdentifier(AccountInput.Kind kind,String value,AccountInput.Identifier actual){
        assertEquals(new AccountInput.Identifier(kind,value),actual);
    }

    @Test void ciphertextRequiresSameOwnerAndFieldAndNonReusedNonce() {
        DomainDatabase db=mock(DomainDatabase.class);
        when(db.key("DEVMALL_DATA_KEY")).thenReturn("ab".repeat(32));
        when(db.key("DEVMALL_JWT_KEY")).thenReturn("cd".repeat(32));
        Secrets c=new Secrets(db);
        var email = new AccountInput.Identifier(AccountInput.Kind.EMAIL,"person@example.com");
        var emailLookup = c.contactLookup(email);
        assertEquals(32,emailLookup.length);
        assertArrayEquals(emailLookup,c.contactLookup(email));
        assertFalse(Arrays.equals(emailLookup,c.contactLookup(new AccountInput.Identifier(AccountInput.Kind.PHONE,email.value()))));
        assertFalse(Arrays.equals(emailLookup,Secrets.digest(email.value())));
        var first=c.encrypt(8,"phone","15500000000");
        assertFalse(Arrays.equals(first,c.encrypt(8,"phone","15500000000")));
        assertEquals("15500000000",c.decrypt(8,"phone",first));
        assertThrows(IllegalStateException.class,()->c.decrypt(9,"phone",first));
        assertThrows(IllegalStateException.class,()->c.decrypt(8,"address",first));
    }
}
