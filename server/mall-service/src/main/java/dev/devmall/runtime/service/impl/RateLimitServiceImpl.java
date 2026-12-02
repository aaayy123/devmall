package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.service.RateLimitService;
import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.Secrets;
import dev.devmall.runtime.config.DomainDatabase;
import java.time.*;
import java.util.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;

@Service
public class RateLimitServiceImpl implements RateLimitService {
    private static final DefaultRedisScript<Long> BUCKET=new DefaultRedisScript<>(
        "local n=redis.call('INCR',KEYS[1]); if n==1 then redis.call('EXPIRE',KEYS[1],ARGV[1]) end; return n",Long.class);
    private final StringRedisTemplate redis;
    private final Secrets secrets;
    private final String namespace;
    public RateLimitServiceImpl(StringRedisTemplate redis, Secrets secrets,DomainDatabase db) {
        this.redis=redis; this.secrets=secrets; namespace="devmall:"+db.config("DEVMALL_DB_PREFIX","devmall")+":";
    }
    private String key(String purpose,String scope) { return namespace+purpose+":"+secrets.privateKey(scope); }
    @Override
    public void hit(String purpose,String scope,int max,int seconds) {
        var n=redis.execute(BUCKET,List.of(key(purpose,scope)),Integer.toString(seconds));
        if (n==null) throw Fault.unavailable();
        if (n>max) throw new Fault(429,"RATE_LIMITED");
    }
    @Override
    public void mayLogin(String identity) {
        if (Boolean.TRUE.equals(redis.hasKey(key("login-delay",identity)))) throw new Fault(429,"RATE_LIMITED");
    }
    @Override
    public void loginFailure(String identity) {
        var n=redis.execute(BUCKET,List.of(key("login-fail",identity)),"900");
        if (n==null) throw Fault.unavailable();
        if(n>=3) redis.opsForValue().set(key("login-delay",identity),"1",Duration.ofSeconds(Math.min(300,1L<<Math.min(8,n.intValue()))));
    }
    @Override
    public void health() { redis.execute((org.springframework.data.redis.core.RedisCallback<String>) c -> c.ping()); }
}
