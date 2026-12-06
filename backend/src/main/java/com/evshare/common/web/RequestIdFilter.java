package com.evshare.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Assigns every request an id (docs/api-conventions.md §10): reuses a valid client
 * {@code X-Request-Id}, otherwise generates one. Exposed in the response header,
 * the logging MDC and error bodies. Runs before Spring Security.
 *
 * <p>Also writes one access-log line per request (method, path without query string,
 * status, duration) so every log line can be tied to a request. Query strings are left
 * out because they may contain personal data (NFR-22). Health checks log at DEBUG.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Request-Id";
    public static final String MDC_KEY = "requestId";
    private static final Logger log = LoggerFactory.getLogger(RequestIdFilter.class);
    private static final Pattern VALID = Pattern.compile("[A-Za-z0-9-]{1,64}");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String requestId = resolve(request.getHeader(HEADER));
        MDC.put(MDC_KEY, requestId);
        response.setHeader(HEADER, requestId);
        long start = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            logRequest(request, response, (System.nanoTime() - start) / 1_000_000);
            MDC.remove(MDC_KEY);
        }
    }

    private static void logRequest(HttpServletRequest request, HttpServletResponse response, long millis) {
        String path = request.getRequestURI();
        if (path.startsWith("/api/v1/health")) {
            log.debug("{} {} -> {} ({} ms)", request.getMethod(), path, response.getStatus(), millis);
        } else {
            log.info("{} {} -> {} ({} ms)", request.getMethod(), path, response.getStatus(), millis);
        }
    }

    static String resolve(String incoming) {
        if (incoming != null && VALID.matcher(incoming).matches()) {
            return incoming;
        }
        return UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }
}
