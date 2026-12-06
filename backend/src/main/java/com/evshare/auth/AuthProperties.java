package com.evshare.auth;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Authentication settings ({@code app.auth.*}, from environment variables; see .env.example).
 * Business-tunable login lockout values live in {@code system_settings} instead
 * ({@code auth.max_failed_logins}, {@code auth.lockout_minutes}).
 *
 * @param jwtSecret              base64 HMAC key, at least 32 bytes after decoding. Required in prod.
 * @param allowEphemeralJwtSecret dev/test only: generate a random key at startup when no secret is set
 * @param cookieSecure           {@code Secure} attribute on the refresh cookie (false only for plain-HTTP dev)
 * @param rateLimitPerMinute     requests per client IP per minute on public auth endpoints (NFR-06)
 * @param logTokenLinks          dev only: write verification/reset links to the log while no mail sender exists
 */
@Validated
@ConfigurationProperties("app.auth")
public record AuthProperties(
        String jwtSecret,
        @DefaultValue("false") boolean allowEphemeralJwtSecret,
        @NotBlank @DefaultValue("evshare") String jwtIssuer,
        @NotNull @DefaultValue("15m") Duration accessTokenTtl,
        @NotNull @DefaultValue("14d") Duration refreshTokenTtl,
        @NotNull @DefaultValue("24h") Duration emailVerificationTtl,
        @NotNull @DefaultValue("30m") Duration passwordResetTtl,
        @Min(1) @Max(100) @DefaultValue("5") int maxTokenEmailsPerHour,
        @NotBlank @DefaultValue("evs_refresh") String refreshCookieName,
        @DefaultValue("true") boolean cookieSecure,
        @Min(1) @DefaultValue("10") int rateLimitPerMinute,
        @DefaultValue("false") boolean logTokenLinks,
        String adminBootstrapEmail,
        @NotBlank @DefaultValue("2026-12-01") String termsVersion,
        @NotBlank @DefaultValue("2026-12-01") String privacyVersion) {

    /** Path of the refresh cookie: sent by the browser only to the auth endpoints. */
    public static final String REFRESH_COOKIE_PATH = "/api/v1/auth";
}
