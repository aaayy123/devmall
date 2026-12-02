package dev.devmall.runtime.service.impl;

import dev.devmall.runtime.service.AccountService;
import dev.devmall.runtime.service.RateLimitService;
import dev.devmall.runtime.service.StorePolicy;
import dev.devmall.runtime.common.Fault;
import dev.devmall.runtime.common.AccountInput;
import dev.devmall.runtime.common.AccountInput.Identifier;
import dev.devmall.runtime.common.AccountInput.Kind;
import dev.devmall.runtime.common.Ids;
import dev.devmall.runtime.common.Secrets;
import dev.devmall.runtime.config.SecurityConfig;
import dev.devmall.runtime.mapper.AccountMapper;
import dev.devmall.runtime.mapper.AccountMapper.User;
import dev.devmall.runtime.mapper.ProductMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.support.TransactionTemplate;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;

@Service
public class AccountServiceImpl implements AccountService {
    private static final BCryptPasswordEncoder BCRYPT=new BCryptPasswordEncoder(12);
    private static final String DUMMY=BCRYPT.encode("no-reference-account");
    private static final Duration REFRESH=Duration.ofDays(7);
    private final AccountMapper accounts;
    private final ProductMapper products;
    private final TransactionTemplate transactions;
    private final Ids ids;
    private final Secrets secrets;
    private final JwtEncoder encoder;
    private final RateLimitService limits;
    private final StorePolicy policy;
    private final boolean development;
    private record Mint(User user,long family,String refresh) {}
    public AccountServiceImpl(AccountMapper accounts, ProductMapper products, @Qualifier("userTx") TransactionTemplate transactions, Ids ids,Secrets secrets,JwtEncoder encoder,RateLimitService limits,StorePolicy policy,
                              @Value("${DEVMALL_DB_MODE:prod}") String mode) {
        this.accounts=accounts; this.products=products; this.transactions=transactions; this.ids=ids; this.secrets=secrets; this.encoder=encoder; this.limits=limits; this.policy=policy;
        this.development="dev".equals(mode);
    }
    @Override
    public Tokens login(String username,String email,String phone,String password,String ip) {
        var login=AccountInput.identifier(username,email,phone);
        var scope=login==null?"invalid:"+ip:scope(login);
        limits.hit("login-ip",ip,35,60);
        limits.hit("login-name",scope,20,300);
        var identity=ip+"|"+scope;
        limits.mayLogin(identity);
        var user=login==null?null:switch(login.kind()){
            case USERNAME -> accounts.findByUsername(login.value());
            case EMAIL -> accounts.findByEmail(secrets.contactLookup(login));
            case PHONE -> accounts.findByPhone(secrets.contactLookup(login));
        };
        var hash=user==null?DUMMY:user.password();
        var fits=password.getBytes(StandardCharsets.UTF_8).length<=72;
        var matches=BCRYPT.matches(fits?password:"oversize-secret",hash);
        if (!fits || !matches || user==null || user.status()!=1 || !validRole(user.role())) {
            limits.loginFailure(identity);
            recordLogin(user==null?null:user.id(),ip,false);
            throw new Fault(401,"INVALID_CREDENTIALS");
        }
        var result=session(user.id());
        recordLogin(user.id(),ip,true);
        return result;
    }
    private void recordLogin(Long user,String ip,boolean success) {
        try { accounts.recordLogin(ids.next(),user,HexFormat.of().parseHex(secrets.privateKey(ip)),
            success?1:0,success?"OK":"INVALID_CREDENTIALS"); }
        catch(org.springframework.dao.DataAccessException ignored) {
            org.slf4j.LoggerFactory.getLogger(AccountServiceImpl.class).warn("Login audit temporarily unavailable");
        }
    }
    @Override
    public RegistrationOptions registrationOptions() {
        return new RegistrationOptions(development?List.of("email","phone"):List.of("username"));
    }
    @Override
    public void register(String rawName,String username,String email,String phone,String password,String ip) {
        limits.hit("register-ip",ip,10,600);
        var name=AccountInput.nickname(rawName);
        var login=AccountInput.identifier(username,email,phone);
        if(login==null) throw Fault.bad("INVALID_REGISTER_IDENTIFIER");
        if(!development && login.kind()!=Kind.USERNAME)
            throw new Fault(403,"CONTACT_REGISTRATION_DISABLED");
        if(login.kind()==Kind.USERNAME && AccountInput.identifier(null,null,login.value())!=null)
            throw Fault.bad("INVALID_REGISTER_IDENTIFIER");
        limits.hit("register-name",scope(login),4,600);
        if(!AccountInput.validPassword(password)) throw Fault.bad("INVALID_PASSWORD");
        var hash=BCRYPT.encode(password);
        try {
            transactions.execute(tx->{
                long id=ids.next();
                var internalUsername=login.kind()==Kind.USERNAME?login.value():"contact-"+UUID.randomUUID();
                accounts.ensureCustomerRole();
                accounts.register(id,internalUsername,hash,name,contact(id,login));
                if(accounts.assignRole(id,"CUSTOMER")!=1)
                    throw Fault.unavailable();
                return null;
            });
        } catch (DuplicateKeyException ignored) { /* Same public result for existing identifiers. */ }
    }
    private static String scope(Identifier login){
        return login.kind()==Kind.USERNAME?login.value():login.kind().name()+":"+login.value();
    }
    private AccountMapper.Contact contact(long id,Identifier login){
        return switch(login.kind()){
            case USERNAME -> new AccountMapper.Contact(null,null,null,null,null);
            case EMAIL -> new AccountMapper.Contact(secrets.encrypt(id,"account-email",login.value()),
                secrets.contactLookup(login),null,null,"v1");
            case PHONE -> new AccountMapper.Contact(null,null,secrets.encrypt(id,"account-phone",login.value()),
                secrets.contactLookup(login),"v1");
        };
    }
    private boolean validRole(String role) {
        return role!=null && (Set.of("CUSTOMER","OPERATOR","SUPPORT","SUPER_ADMIN").contains(role)
            || ("MERCHANT".equals(role)&&policy.legacy()));
    }
    private Tokens session(long userId) {
        return publish(transactions.execute(tx->{
            accounts.lockUser(userId);
            var user=accounts.findById(userId);
            if (user==null || user.status()!=1 || !validRole(user.role())) throw Fault.auth();
            long family=ids.next();
            String raw=secrets.token();
            var end=java.sql.Timestamp.from(Instant.now().plus(REFRESH));
            accounts.createFamily(family,userId,end);
            accounts.createToken(ids.next(),userId,family,Secrets.digest(raw),end);
            return new Mint(user,family,raw);
        }));
    }
    private Tokens publish(Mint mint) {
        var user=mint.user();
        var now=Instant.now();
        var claims=JwtClaimsSet.builder().issuer(SecurityConfig.ISSUER).audience(List.of(SecurityConfig.AUDIENCE))
            .subject(Long.toString(user.id())).issuedAt(now).expiresAt(now.plusSeconds(1200))
            .claim("ver",user.version()).claim("sid",Long.toString(mint.family())).claim("role",user.role()).build();
        var token=encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),claims));
        return new Tokens(token.getTokenValue(),mint.refresh(),view(user));
    }
    private AccountView view(User user) {
        String shop="MERCHANT".equals(user.role()) ? products.firstOwnedShop(user.id()) : null;
        return view(user.id(),user.username(),user.name(),user.role(),user.registeredAt().getTime(),shop,user.status(),user.email(),user.phone());
    }
    private AccountView view(long id,String username,String name,String role,long registeredAt,String shop,int status,
                             byte[] email,byte[] phone){
        String maskedEmail=null, maskedPhone=null;
        if(email!=null){
            var value=secrets.decrypt(id,"account-email",email);
            maskedEmail=value.charAt(0)+"***"+value.substring(value.indexOf('@'));
        }
        if(phone!=null){
            var value=secrets.decrypt(id,"account-phone",phone);
            maskedPhone=value.substring(0,3)+"****"+value.substring(value.length()-4);
        }
        return new AccountView(Long.toString(id),email==null&&phone==null?username:null,name,role,registeredAt,shop,status,maskedEmail,maskedPhone);
    }
    @Override
    public AccountView account(long userId) {
        var user=accounts.findById(userId);
        if(user==null || user.status()!=1) throw Fault.auth();
        return view(user);
    }
    @Override
    public AccountView rename(long userId,String name) {
        accounts.rename(userId,AccountInput.nickname(name));
        return account(userId);
    }
    private static boolean validRefresh(String token) { return token!=null && token.matches("[A-Za-z0-9_-]{43}"); }
    @Override
    public Tokens refresh(String token,String ip) {
        limits.hit("refresh-ip",ip,50,60);
        if(!validRefresh(token)) throw Fault.auth();
        var mint=transactions.execute(tx->{
            var session=accounts.lockSession(Secrets.digest(token));
            if(session==null) return null;
            if(session.status()==1) {
                accounts.revokeFamily(session.family());
                return null;
            }
            if(session.status()!=0 || !session.live()) return null;
            var user=accounts.findById(session.user());
            if(user==null || user.status()!=1 || !validRole(user.role())) return null;
            accounts.consumeToken(session.id());
            var fresh=secrets.token();
            accounts.rotateToken(ids.next(),user.id(),session.family(),session.id(),Secrets.digest(fresh),session.expiresAt());
            return new Mint(user,session.family(),fresh);
        });
        if(mint==null) throw Fault.auth();
        return publish(mint);
    }
    @Override
    public void logout(String refresh, Jwt jwt) {
        if(jwt!=null) accounts.revokeOwnedFamily(Ids.read(jwt.getClaimAsString("sid")),Ids.user(jwt));
        if(validRefresh(refresh)) accounts.revokeByToken(Secrets.digest(refresh));
    }
    @Override
    public boolean active(Jwt jwt) {
        var ver=jwt.getClaims().get("ver");
        if(!(ver instanceof Number v)||!validRole(jwt.getClaimAsString("role"))) return false;
        try {
            return accounts.activeFamily(Ids.read(jwt.getClaimAsString("sid")),Ids.user(jwt),v.longValue());
        } catch (Fault | org.springframework.dao.DataAccessException e) { return false; }
    }
    @Override
    public void changePassword(long id,String current,String next) {
        limits.hit("change-password",Long.toString(id),5,300);
        if(!AccountInput.validPassword(next)) throw Fault.bad("INVALID_PASSWORD");
        var user=accounts.findById(id);
        if(user==null || current.getBytes(StandardCharsets.UTF_8).length>72 || !BCRYPT.matches(current,user.password()))
            throw new Fault(401,"INVALID_CREDENTIALS");
        var hash=BCRYPT.encode(next);
        transactions.execute(tx->{
            if(accounts.changePassword(id,user.version(),hash)!=1) throw Fault.conflict("ACCOUNT_CHANGED");
            accounts.revokeUserFamilies(id);
            return null;
        });
    }
    @Override
    public List<AccountView> users() {
        return accounts.users().stream().map(r->view(Ids.read(r.id()),r.username(),r.name(),r.role(),
            r.registeredAt().getTime(),null,r.status(),r.email(),r.phone())).toList();
    }
    @Override
    public void staffRole(long admin,long user,String role){
        var labels=Map.of("CUSTOMER","顾客","OPERATOR","运营","SUPPORT","客服");
        if(!labels.containsKey(role)) throw Fault.bad("INVALID_ROLE");
        if(admin==user) throw Fault.conflict("SELF_MODIFICATION");
        transactions.execute(tx->{
            if(accounts.lockManageableUser(user)==null) throw Fault.missing();
            if(accounts.isSuperAdmin(user)) throw Fault.conflict("PROTECTED_ROLE");
            accounts.ensureStaffRole(ids.next(),role,labels.get(role));
            accounts.deleteRoles(user);
            if(accounts.assignRole(user,role)!=1) throw Fault.unavailable();
            accounts.invalidateTokens(user);
            accounts.revokeUserFamilies(user);
            accounts.audit(ids.next(),admin,"ROLE_"+role,user,UUID.randomUUID().toString());
            return null;
        });
    }
    @Override
    public void userStatus(long admin,long user,boolean enabled) {
        if(admin==user) throw Fault.conflict("SELF_MODIFICATION");
        transactions.execute(tx->{
            if(accounts.setUserStatus(user,enabled?1:0)==0) throw Fault.missing();
            accounts.revokeUserFamilies(user);
            accounts.audit(ids.next(),admin,enabled?"ENABLE_USER":"BAN_USER",user,UUID.randomUUID().toString());
            return null;
        });
    }
}
