package dev.devmall.runtime.config;

import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import dev.devmall.runtime.common.ApiError;
import dev.devmall.runtime.service.AccountService;
import dev.devmall.runtime.service.StorePolicy;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.web.cors.*;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {
    public static final String ISSUER="devmall-auth";
    public static final String AUDIENCE="devmall-api";

    @Bean JwtEncoder jwtEncoder(DomainDatabase db) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(key(db)));
    }
    @Bean JwtDecoder jwtDecoder(DomainDatabase db, AccountService accounts) {
        var d=NimbusJwtDecoder.withSecretKey(key(db)).macAlgorithm(MacAlgorithm.HS256).build();
        d.setJwtValidator(new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefaultWithIssuer(ISSUER), jwt -> {
            if (jwt.getExpiresAt()==null || jwt.getIssuedAt()==null || jwt.getAudience()==null || !jwt.getAudience().contains(AUDIENCE)
                || !accounts.active(jwt))
                return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
            return OAuth2TokenValidatorResult.success();
        }));
        return d;
    }
    private SecretKeySpec key(DomainDatabase db) {
        return new SecretKeySpec(HexFormat.of().parseHex(db.key("DEVMALL_JWT_KEY")),"HmacSHA256");
    }
    @Bean CorsConfigurationSource cors(DomainDatabase db) {
        var conf=new CorsConfiguration();
        var origins=Arrays.stream(db.config("DEVMALL_WEB_ORIGINS","http://localhost:5173,http://127.0.0.1:5173").split(","))
            .map(String::strip).filter(s->!s.isEmpty()).toList();
        for (String s:origins) if (!s.matches("https?://[a-zA-Z0-9.\\-]+(:[0-9]{1,5})?"))
            throw new IllegalStateException("Provide explicit HTTP origins");
        conf.setAllowedOrigins(origins);
        conf.setAllowedMethods(List.of("GET","POST","PUT","PATCH","DELETE","OPTIONS"));
        conf.setAllowedHeaders(List.of("Authorization","Content-Type","Idempotency-Key","X-Request-Time","X-Request-Nonce","X-DevMall-Session"));
        conf.setExposedHeaders(List.of("X-Next-Cursor"));
        conf.setAllowCredentials(true);
        conf.setMaxAge(600L);
        var src=new UrlBasedCorsConfigurationSource();
        src.registerCorsConfiguration("/api/v1/**",conf);
        return src;
    }
    @Bean Jackson2ObjectMapperBuilderCustomizer jsonLimits() {
        return b -> b.failOnUnknownProperties(true).featuresToDisable(DeserializationFeature.ACCEPT_FLOAT_AS_INT).postConfigurer(m -> m.getFactory().setStreamReadConstraints(
            StreamReadConstraints.builder().maxDocumentLength(65536).maxNestingDepth(32)
                .maxStringLength(8192).maxNumberLength(32).build()));
    }
    @Bean SecurityFilterChain securityChain(HttpSecurity http, JwtDecoder decoder, CorsConfigurationSource cors,
            StorePolicy policy, ObjectMapper json) throws Exception {
        return http.cors(c->c.configurationSource(cors)).csrf(c->c.disable())
            // Auth cookie endpoints additionally enforce same-site cookie, a non-simple header and trusted Origin.
            .sessionManagement(c->c.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .requestCache(c->c.disable()).logout(c->c.disable()).formLogin(c->c.disable()).httpBasic(c->c.disable())
            .headers(c->c.contentSecurityPolicy(p->p.policyDirectives("default-src 'none'; frame-ancestors 'none'; base-uri 'none'"))
                .referrerPolicy(Customizer.withDefaults()))
            .exceptionHandling(c->c.authenticationEntryPoint((rq,rs,e)->error(rs,json,401,"AUTH_REQUIRED"))
                .accessDeniedHandler((rq,rs,e)->error(rs,json,403,"FORBIDDEN")))
            .authorizeHttpRequests(c->c
                .requestMatchers(HttpMethod.GET,"/api/v1/health","/api/v1/catalog","/api/v1/catalog/products","/api/v1/catalog/products/**","/api/v1/search/hot","/api/v1/flash-sales").permitAll()
                .requestMatchers(HttpMethod.POST,"/api/v1/auth/login","/api/v1/auth/register","/api/v1/auth/refresh","/api/v1/auth/logout").permitAll()
                .requestMatchers("/api/v1/admin/**").hasRole("SUPER_ADMIN")
                .requestMatchers("/api/v1/operations/**").hasAnyRole("OPERATOR","SUPER_ADMIN")
                .requestMatchers("/api/v1/support/**").hasAnyRole("SUPPORT","SUPER_ADMIN")
                .requestMatchers("/api/v1/merchant/**").access((auth,context)->new AuthorizationDecision(policy.legacy()
                    && auth.get().getAuthorities().stream().anyMatch(a->a.getAuthority().equals("ROLE_MERCHANT"))))
                .requestMatchers("/api/v1/**").authenticated()
                .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                .anyRequest().denyAll())
            .oauth2ResourceServer(c->c.authenticationEntryPoint((rq,rs,e)->error(rs,json,401,"AUTH_REQUIRED"))
                .jwt(j->j.decoder(decoder).jwtAuthenticationConverter(jwt ->
                    new JwtAuthenticationToken(jwt,List.of(new SimpleGrantedAuthority("ROLE_"+jwt.getClaimAsString("role")))))))
            .addFilterBefore(new OncePerRequestFilter() {
                @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)
                    throws ServletException,IOException {
                    if (req.getContentLengthLong()>65536) { error(res,json,413,"BODY_TOO_LARGE"); return; }
                    chain.doFilter(req,res);
                }
            },AuthorizationFilter.class).build();
    }
    private static void error(HttpServletResponse response, ObjectMapper json, int status, String code) throws IOException {
        response.setStatus(status);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(json.writeValueAsString(new ApiError(code)));
    }
}
