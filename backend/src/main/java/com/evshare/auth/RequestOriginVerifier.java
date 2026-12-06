package com.evshare.auth;

import com.evshare.common.config.AppProperties;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

/**
 * CSRF defence for the endpoints that use the refresh cookie (login, refresh, logout), on top
 * of {@code SameSite=Strict} (docs/architecture.md §5.1). Browsers send {@code Origin} on every
 * cross-origin POST; when it is present it must be {@code APP_BASE_URL}'s origin or one of
 * {@code CORS_ALLOWED_ORIGINS}. Requests without {@code Origin} (non-browser clients, which can
 * only send a cookie they already hold) fall back to {@code Referer}, and are accepted if both
 * are absent.
 */
@Component
class RequestOriginVerifier {

    private final Set<String> allowed = new LinkedHashSet<>();

    RequestOriginVerifier(AppProperties app) {
        allowed.add(originOf(app.baseUrl()));
        app.cors().allowedOrigins().forEach(o -> allowed.add(originOf(o)));
        allowed.remove(null);
    }

    void verify(HttpServletRequest request) {
        String origin = request.getHeader(HttpHeaders.ORIGIN);
        if (origin == null) {
            String referer = request.getHeader(HttpHeaders.REFERER);
            if (referer == null) {
                return;
            }
            origin = referer;
        }
        String normalized = originOf(origin);
        if (normalized == null || !allowed.contains(normalized)) {
            throw new ApiException(ErrorCode.ORIGIN_NOT_ALLOWED);
        }
    }

    /** {@code scheme://host[:port]} in lower case, default ports removed; null if unparseable. */
    static String originOf(String url) {
        try {
            URI uri = URI.create(url.trim());
            if (uri.getScheme() == null || uri.getHost() == null) {
                return null;
            }
            String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
            int port = uri.getPort();
            boolean defaultPort = port == -1 || ("http".equals(scheme) && port == 80)
                    || ("https".equals(scheme) && port == 443);
            return scheme + "://" + uri.getHost().toLowerCase(Locale.ROOT) + (defaultPort ? "" : ":" + port);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
