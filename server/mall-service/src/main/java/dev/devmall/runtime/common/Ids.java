package dev.devmall.runtime.common;

import dev.devmall.runtime.config.DomainDatabase;
import java.security.*;
import java.time.Clock;
import java.util.*;
import org.springframework.http.*;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.*;

@Component
public class Ids {
    private static final long EPOCH = 1704067200000L;
    private final int worker;
    private long last = -1;
    private int initial, issued;
    public Ids(DomainDatabase db) {
        worker = Integer.parseInt(db.config("DEVMALL_WORKER_ID","0"));
        if (worker < 0 || worker > 1023) throw new IllegalArgumentException("Invalid worker ID");
    }
    public synchronized long next() {
        long ms = Clock.systemUTC().millis();
        if (ms < last) throw Fault.unavailable();
        if (ms != last) { last=ms; issued=0; initial=(int)(ms & 7); }
        if (issued == 4096) throw Fault.unavailable();
        return ((ms-EPOCH)<<22) | ((long)worker<<12) | ((initial+issued++) & 4095);
    }
    public static long read(String value) {
        if (value == null || !value.matches("[1-9][0-9]{0,18}")) throw Fault.bad("INVALID_ID");
        try { return Long.parseLong(value); } catch (NumberFormatException e) { throw Fault.bad("INVALID_ID"); }
    }
    public static long user(Jwt jwt) { return read(jwt.getSubject()); }
    public static String orderTable(String base,long id) {
        if (!Set.of("order","order_item","order_address_snapshot","order_status_log").contains(base))
            throw new IllegalArgumentException("Invalid order table");
        return base+"_0"+(id & 7);
    }
}
