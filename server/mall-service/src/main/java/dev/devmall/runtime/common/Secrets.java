package dev.devmall.runtime.common;

import dev.devmall.runtime.config.DomainDatabase;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.*;

@Component
public class Secrets {
    private final SecureRandom random=new SecureRandom();
    private final byte[] key;
    private final byte[] contactKey;
    public Secrets(DomainDatabase db) {
        key=HexFormat.of().parseHex(db.key("DEVMALL_DATA_KEY"));
        if (MessageDigest.isEqual(key,HexFormat.of().parseHex(db.key("DEVMALL_JWT_KEY"))))
            throw new IllegalStateException("Data and JWT keys must differ");
        contactKey=hmac(key,"devmall:account-lookup:v1");
    }
    public String token() {
        byte[] bytes=new byte[32]; random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
    public static byte[] digest(String text) {
        try { return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    public String privateKey(String value) {
        return HexFormat.of().formatHex(hmac(key,"limit:"+value));
    }
    public byte[] contactLookup(AccountInput.Identifier identifier) {
        return hmac(contactKey,identifier.kind().name()+":"+identifier.value());
    }
    private static byte[] hmac(byte[] secret,String message) {
        try {
            var mac=Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret,"HmacSHA256"));
            return mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
    public byte[] encrypt(long user,String field,String value) {
        try {
            byte[] nonce=new byte[12]; random.nextBytes(nonce);
            var c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,nonce));
            c.updateAAD((user+":"+field).getBytes(StandardCharsets.UTF_8));
            byte[] ciphertext=c.doFinal(value.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.allocate(nonce.length+ciphertext.length).put(nonce).put(ciphertext).array();
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
    public String decrypt(long user,String field,byte[] value) {
        try {
            var c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,Arrays.copyOf(value,12)));
            c.updateAAD((user+":"+field).getBytes(StandardCharsets.UTF_8));
            return new String(c.doFinal(value,12,value.length-12),StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) { throw new IllegalStateException("Encrypted value integrity failure"); }
    }
}
