package com.evshare.security;

import com.evshare.common.error.ErrorCode;
import com.evshare.common.error.ErrorResponseFactory;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.context.annotation.Bean;
import org.springframework.security.config.Customizer;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.json.JsonMapper;

/**
 * Baseline security: stateless, CORS from the configured allow-list, only health and
 * (when enabled) the OpenAPI document and Swagger UI are public; every other request is
 * rejected with the standard error body. Authentication (JWT) and per-role rules are
 * added by the auth module (docs/architecture.md §5–6).
 */
@Configuration
public class SecurityConfig {

    /** Public without authentication. OpenAPI paths only exist when OPENAPI_ENABLED=true. */
    static final String[] PUBLIC_PATHS = {
            "/api/v1/health", "/api/v1/health/**",
            "/api/v1/openapi.json", "/api/v1/openapi.json/**", "/api/v1/docs", "/api/v1/swagger-ui/**",
            "/error"};

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, ErrorResponseFactory errors, JsonMapper json)
            throws Exception {
        http
                .cors(Customizer.withDefaults())
                .csrf(csrf -> csrf.disable())
                .httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable())
                .logout(logout -> logout.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(PUBLIC_PATHS).permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((req, res, e) -> write(res, ErrorCode.UNAUTHENTICATED, errors, json))
                        .accessDeniedHandler((req, res, e) -> write(res, ErrorCode.FORBIDDEN, errors, json)));
        return http.build();
    }

    /** No users yet; prevents Spring Boot from creating a default user with a generated password. */
    @Bean
    UserDetailsService userDetailsService() {
        return new InMemoryUserDetailsManager();
    }

    private static void write(HttpServletResponse res, ErrorCode code, ErrorResponseFactory errors, JsonMapper json)
            throws IOException {
        res.setStatus(code.status().value());
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        json.writeValue(res.getOutputStream(), errors.create(code));
    }
}
