package dev.devmall.runtime.config;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.LocalCacheScope;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.core.io.ClassPathResource;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.core.env.Environment;
import com.baomidou.mybatisplus.core.toolkit.GlobalConfigUtils;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class DomainDatabase {
    private static final Set<String> DOMAINS = Set.of("user","product","stock","cart","order","payment","promotion","search","message","ai");
    private final Map<String, Pool> pools = new ConcurrentHashMap<>();
    private final Environment env;
    private record Pool(HikariDataSource data, TransactionTemplate tx, SqlSessionTemplate mybatis) {}
    public DomainDatabase(Environment env) { this.env = env; }
    public String config(String key, String def) { return env.getProperty(key, def); }
    public String key(String name) {
        var value = config(name,"");
        if (!value.matches("[0-9a-fA-F]{64}")) throw new IllegalStateException(name+" must be 32 bytes as hex");
        return value;
    }
    private Pool pool(String domain) {
        if (!DOMAINS.contains(domain)) throw new IllegalArgumentException("Unknown database domain");
        return pools.computeIfAbsent(domain, d -> {
            var prefix = config("DEVMALL_DB_PREFIX","devmall");
            var host = config("DEVMALL_DB_HOST","127.0.0.1");
            var port = Integer.parseInt(config("DEVMALL_DB_PORT","3306"));
            var ssl = config("DEVMALL_DB_SSL_MODE", "VERIFY_IDENTITY");
            if (!prefix.matches("[a-z][a-z0-9]{1,7}") || !host.matches("[A-Za-z0-9.\\-]+")
                || port < 1 || port > 65535 || !Set.of("VERIFY_IDENTITY","DISABLED").contains(ssl)
                || (ssl.equals("DISABLED") && !Set.of("127.0.0.1","localhost").contains(host)
                    && !config("DEVMALL_LOCAL_CONTAINER","false").equals("true"))) {
                throw new IllegalStateException("Invalid database connection configuration");
            }
            var schema = prefix+"_"+d;
            var cfg = new HikariConfig();
            cfg.setPoolName("domain-"+d);
            cfg.setJdbcUrl("jdbc:mysql://"+host+":"+port+"/"+schema+"?sslMode="+ssl
                +"&connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&connectTimeout=3000&socketTimeout=8000"
                +(ssl.equals("DISABLED")?"&allowPublicKeyRetrieval=true":""));
            cfg.setUsername(schema+"_app");
            cfg.setPassword(env.getRequiredProperty("DEVMALL_"+d.toUpperCase(Locale.ROOT)+"_APP_PASSWORD"));
            cfg.setMinimumIdle(0);
            cfg.setInitializationFailTimeout(-1);
            cfg.setMaximumPoolSize(12);
            cfg.setConnectionTimeout(2500);
            cfg.setConnectionInitSql("SET SESSION innodb_lock_wait_timeout=3");
            var ds = new HikariDataSource(cfg);
            var tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
            tx.setTimeout(5);
            try {
                var mybatis = new MybatisConfiguration();
                mybatis.setDefaultStatementTimeout(5);
                mybatis.setLocalCacheScope(LocalCacheScope.STATEMENT);
                var factory = new MybatisSqlSessionFactoryBean();
                factory.setDataSource(ds);
                factory.setConfiguration(mybatis);
                factory.setGlobalConfig(GlobalConfigUtils.defaults().setBanner(false));
                if(d.equals("order")) factory.setMapperLocations(new ClassPathResource("mapper/OrderShardTables.xml"));
                return new Pool(ds,tx,new SqlSessionTemplate(Objects.requireNonNull(factory.getObject())));
            } catch (Exception e) {
                ds.close();
                throw new IllegalStateException("Cannot create session factory for "+d,e);
            }
        });
    }
    TransactionTemplate transactions(String domain) { return pool(domain).tx(); }
    <T> T mapper(String domain,Class<T> type) {
        var session=pool(domain).mybatis();
        var configuration=session.getConfiguration();
        synchronized(configuration) {
            if(!configuration.hasMapper(type)) {
                String name="mapper/"+type.getSimpleName()+".xml";
                var resource=new ClassPathResource(name);
                try(var source=resource.getInputStream()) {
                    new XMLMapperBuilder(source,configuration,name,configuration.getSqlFragments()).parse();
                } catch(IOException e) { throw new IllegalStateException("Missing mapper XML: "+name,e); }
            }
        }
        return session.getMapper(type);
    }
    @PreDestroy void close() { pools.values().forEach(p -> p.data().close()); }
}
