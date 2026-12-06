package com.evshare.auth;

import com.evshare.common.error.ErrorCode;
import com.evshare.common.error.ErrorResponseFactory;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

/**
 * Per-client-IP fixed-window limit (default 10 per minute) on the public auth endpoints that
 * check credentials or send emails (docs/api-conventions.md §11, NFR-06). In memory: correct
 * for the single-instance MVP; Nginx {@code limit_req} adds the same limit in production.
 * Over the limit → 429 RATE_LIMITED with {@code Retry-After}.
 */
@Component
class AuthRateLimitFilter extends OncePerRequestFilter {

    static final Set<String> LIMITED_PATHS = Set.of(
            "/api/v1/auth/login", "/api/v1/auth/register", "/api/v1/auth/verify-email",
            "/api/v1/auth/verify-email/resend", "/api/v1/auth/password-reset/request",
            "/api/v1/auth/password-reset/confirm");
    private static final int MAX_TRACKED_CLIENTS = 10_000;

    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final AuthProperties properties;
    private final ErrorResponseFactory errors;
    private final JsonMapper json;
    private final Clock clock;

    AuthRateLimitFilter(AuthProperties properties, ErrorResponseFactory errors, JsonMapper json, Clock clock) {
        this.properties = properties;
        this.errors = errors;
        this.json = json;
        this.clock = clock;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equals(request.getMethod()) || !LIMITED_PATHS.contains(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long nowMillis = clock.millis();
        long minute = nowMillis / 60_000;
        if (windows.size() > MAX_TRACKED_CLIENTS) {
            windows.values().removeIf(w -> w.minute < minute);
        }
        Window window = windows.compute(request.getRemoteAddr(),
                (ip, w) -> w == null || w.minute != minute ? new Window(minute, 1) : new Window(minute, w.count + 1));
        if (window.count > properties.rateLimitPerMinute()) {
            long retryAfter = Math.max(1, ((minute + 1) * 60_000 - nowMillis + 999) / 1000);
            response.setStatus(ErrorCode.RATE_LIMITED.status().value());
            response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(retryAfter));
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            json.writeValue(response.getOutputStream(), errors.create(ErrorCode.RATE_LIMITED));
            return;
        }
        chain.doFilter(request, response);
    }

    private record Window(long minute, int count) {
    }
}
