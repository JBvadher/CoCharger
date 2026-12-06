package com.evshare.auth;

import java.time.Duration;

/** Shared fixtures for auth unit tests. */
final class AuthTestData {

    static final String SECRET = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="; // 32 bytes, tests only

    private AuthTestData() {
    }

    static AuthProperties properties(int rateLimitPerMinute) {
        return new AuthProperties(SECRET, false, "evshare", Duration.ofMinutes(15), Duration.ofDays(14),
                Duration.ofHours(24), Duration.ofMinutes(30), 5, "evs_refresh", true, rateLimitPerMinute, false,
                null, "2026-12-01", "2026-12-01");
    }

    static AuthProperties properties() {
        return properties(10);
    }
}
