package com.evshare.security;

import java.util.Set;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Stateless API security (docs/architecture.md §5–6):
 * <ul>
 *   <li>Authentication: {@code Authorization: Bearer <JWT>} verified by the OAuth2 resource
 *       server support; the JWT is then checked against the database (status, token version,
 *       session) by the auth module's converter, which also loads the roles.</li>
 *   <li>Coarse URL rules (layer 1): auth endpoints, charger discovery GETs and signed webhooks public, {@code /admin/**} ADMIN,
 *       {@code /host/**} HOST, everything else authenticated. Finer rules use
 *       {@code @PreAuthorize} and service checks.</li>
 *   <li>CSRF: no cookie authenticates API calls, so Spring's CSRF token is disabled. The only
 *       cookie (refresh token) is {@code SameSite=Strict}, path-scoped to {@code /api/v1/auth}, and
 *       the endpoints that read it also verify the {@code Origin} header.</li>
 * </ul>
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    /** Public without authentication. OpenAPI paths only exist when OPENAPI_ENABLED=true. */
    static final String[] PUBLIC_PATHS = {
            "/api/v1/health", "/api/v1/health/**",
            "/api/v1/openapi.json", "/api/v1/openapi.json/**", "/api/v1/docs", "/api/v1/swagger-ui/**",
            "/api/v1/public/**",
            "/error"};

    /** Charger discovery: visitors may browse (FR-SRCH-01). Only these GETs, not the rest of /chargers. */
    static final String[] PUBLIC_DISCOVERY_GETS = {
            "/api/v1/chargers", "/api/v1/chargers/*", "/api/v1/chargers/*/availability",
            "/api/v1/chargers/*/photos/*"};

    /** Called by the payment provider; each request is authenticated by the signature over its body. */
    static final String WEBHOOKS = "/api/v1/webhooks/*";

    /** Auth endpoints that need no access token (they use credentials, a cookie or an emailed token). */
    static final String[] PUBLIC_AUTH_POSTS = {
            "/api/v1/auth/register", "/api/v1/auth/login", "/api/v1/auth/refresh", "/api/v1/auth/logout",
            "/api/v1/auth/verify-email", "/api/v1/auth/verify-email/resend",
            "/api/v1/auth/password-reset/request", "/api/v1/auth/password-reset/confirm"};

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, SecurityErrorHandlers handlers,
                                            AccessTokenAuthenticator accessTokenAuthenticator)
            throws Exception {
        http
                .cors(Customizer.withDefaults())
                .csrf(csrf -> csrf.disable())
                .httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable())
                .logout(logout -> logout.disable())
                .requestCache(cache -> cache.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(PUBLIC_PATHS).permitAll()
                        .requestMatchers(HttpMethod.GET, PUBLIC_DISCOVERY_GETS).permitAll()
                        .requestMatchers(HttpMethod.POST, PUBLIC_AUTH_POSTS).permitAll()
                        .requestMatchers(HttpMethod.POST, WEBHOOKS).permitAll()
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/host/**").hasRole("HOST")
                        .anyRequest().authenticated())
                .oauth2ResourceServer(rs -> rs
                        .bearerTokenResolver(bearerTokenResolver())
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(accessTokenAuthenticator::authenticate))
                        .authenticationEntryPoint(handlers.entryPoint())
                        .accessDeniedHandler(handlers.accessDeniedHandler()))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(handlers.entryPoint())
                        .accessDeniedHandler(handlers.accessDeniedHandler()));
        return http.build();
    }

    /**
     * Reads {@code Authorization: Bearer}, except on the public auth endpoints: a stale access
     * token sent to login, refresh or logout must not turn those calls into 401s (logout works
     * from the refresh cookie, and revoking its session also rejects that session's access tokens).
     */
    static BearerTokenResolver bearerTokenResolver() {
        DefaultBearerTokenResolver header = new DefaultBearerTokenResolver();
        Set<String> publicAuth = Set.of(PUBLIC_AUTH_POSTS);
        return request -> "POST".equals(request.getMethod()) && publicAuth.contains(request.getRequestURI())
                ? null : header.resolve(request);
    }

    /** BCrypt cost 12 (docs/architecture.md §5.1, NFR-01). Weaker stored hashes are upgraded at login. */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    /** Users are authenticated by the auth module; prevents Boot's generated default user. */
    @Bean
    UserDetailsService userDetailsService() {
        return new InMemoryUserDetailsManager();
    }
}
