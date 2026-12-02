package dev.devmall.runtime.common;

import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Shared normalization for account and address inputs. */
public final class AccountInput {
    private static final Pattern USERNAME=Pattern.compile("[a-z0-9][a-z0-9_.-]{2,63}");
    private static final Pattern EMAIL=Pattern.compile("[a-z0-9_+%-]+(?:\\.[a-z0-9_+%-]+)*@[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)*\\.(?:[a-z]{2,63}|xn--[a-z0-9-]{2,59})");
    private static final Pattern PHONE=Pattern.compile("(?:\\+86)?1[3-9][0-9]{9}");

    public enum Kind { USERNAME, EMAIL, PHONE }
    public record Identifier(Kind kind, String value) {}

    private AccountInput() {}

    /** A single, typed identifier; leading/trailing whitespace and common full-width characters normalize. */
    public static Identifier identifier(String username,String email,String phone) {
        int supplied=(username!=null?1:0)+(email!=null?1:0)+(phone!=null?1:0);
        if(supplied!=1) return null;
        if(username!=null){
            var value=username(username);
            return USERNAME.matcher(value).matches()?new Identifier(Kind.USERNAME,value):null;
        }
        if(email!=null){
            var value=username(email);
            int localEnd=value.indexOf('@');
            return value.length()<=254 && localEnd>0 && localEnd<=64 && EMAIL.matcher(value).matches()
                ?new Identifier(Kind.EMAIL,value):null;
        }
        var value=username(phone);
        return PHONE.matcher(value).matches()?new Identifier(Kind.PHONE,value.startsWith("+86")?value.substring(3):value):null;
    }

    public static String username(String text) {
        return Normalizer.normalize(text,Normalizer.Form.NFKC).strip().toLowerCase(Locale.ROOT);
    }
    public static String nickname(String text) {
        var result=Normalizer.normalize(text,Normalizer.Form.NFC).strip();
        if (result.codePointCount(0,result.length())<2 || result.length()>60)
            throw Fault.bad("INVALID_NICKNAME");
        if (result.codePoints().anyMatch(Character::isISOControl)) throw Fault.bad("INVALID_NICKNAME");
        return result;
    }
    public static boolean validPassword(String s) {
        return s.length()>=12 && s.getBytes(StandardCharsets.UTF_8).length<=72
            && s.codePoints().anyMatch(Character::isLetter) && s.codePoints().anyMatch(Character::isDigit)
            && s.codePoints().noneMatch(Character::isISOControl);
    }
}
