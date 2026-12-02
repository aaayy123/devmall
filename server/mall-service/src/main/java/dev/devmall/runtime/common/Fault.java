package dev.devmall.runtime.common;

import java.security.*;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

public final class Fault extends RuntimeException {
    public final int status;
    public final String code;
    public Fault(int status, String code) { super(code); this.status = status; this.code = code; }
    public static Fault bad(String code) { return new Fault(400,code); }
    public static Fault auth() { return new Fault(401,"AUTH_REQUIRED"); }
    public static Fault missing() { return new Fault(404,"NOT_FOUND"); }
    public static Fault conflict(String code) { return new Fault(409,code); }
    public static Fault unavailable() { return new Fault(503,"TRY_AGAIN"); }
}
