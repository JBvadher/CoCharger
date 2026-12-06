package com.evshare.auth;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * The refresh-token cookie: {@code HttpOnly; Secure; SameSite=Strict; Path=/api/v1/auth}
 * (docs/api-conventions.md §8). Never readable by JavaScript and only sent to auth endpoints.
 */
@Component
class RefreshCookies {

    private final AuthProperties properties;

    RefreshCookies(AuthProperties properties) {
        this.properties = properties;
    }

    ResponseCookie create(String rawToken) {
        return base(rawToken).maxAge(properties.refreshTokenTtl()).build();
    }

    ResponseCookie clear() {
        return base("").maxAge(0).build();
    }

    String read(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (properties.refreshCookieName().equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private ResponseCookie.ResponseCookieBuilder base(String value) {
        return ResponseCookie.from(properties.refreshCookieName(), value)
                .httpOnly(true)
                .secure(properties.cookieSecure())
                .sameSite("Strict")
                .path(AuthProperties.REFRESH_COOKIE_PATH);
    }
}
