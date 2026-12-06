package com.evshare.common.web;

import com.evshare.common.config.AppProperties;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * CORS allow-list from {@code CORS_ALLOWED_ORIGINS} (comma-separated). With no origins
 * configured nothing is registered, so cross-origin browser requests get no CORS headers
 * and are blocked by the browser. Applied by Spring Security ({@code http.cors()}), so
 * preflight requests are answered before authentication.
 */
@Configuration
public class CorsConfig {

    static final List<String> ALLOWED_METHODS = List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS");
    static final List<String> ALLOWED_HEADERS = List.of("Authorization", "Content-Type", "Idempotency-Key",
            RequestIdFilter.HEADER);
    static final List<String> EXPOSED_HEADERS = List.of(RequestIdFilter.HEADER, "Location", "Retry-After");

    @Bean
    CorsConfigurationSource corsConfigurationSource(AppProperties properties) {
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        List<String> origins = properties.cors().allowedOrigins();
        if (origins.isEmpty()) {
            return source;
        }
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(origins);
        config.setAllowedMethods(ALLOWED_METHODS);
        config.setAllowedHeaders(ALLOWED_HEADERS);
        config.setExposedHeaders(EXPOSED_HEADERS);
        config.setAllowCredentials(true);
        config.setMaxAge(properties.cors().maxAgeSeconds());
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }
}
