package com.evshare.common.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.ZoneId;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Typed, validated {@code app.*} settings (bound from environment variables, see
 * .env.example). Invalid values stop the application at startup instead of failing later.
 */
@Validated
@ConfigurationProperties("app")
public record AppProperties(
        @NotBlank String baseUrl,
        @NotBlank @Pattern(regexp = "[A-Z]{3}", message = "must be an ISO 4217 code such as INR") String currency,
        @NotNull ZoneId defaultTimeZone,
        @Valid @NotNull @DefaultValue Cors cors) {

    /**
     * Cross-origin access for browsers. Empty by default: the SPA is served from the same
     * origin (docs/api-conventions.md §1), so no CORS headers are sent. Each entry must be an
     * exact origin such as {@code https://admin.example.com}; wildcards are rejected because
     * credentials (the refresh cookie) are allowed for listed origins.
     */
    public record Cors(
            @DefaultValue List<@Pattern(regexp = "https?://[A-Za-z0-9.-]+(:\\d{1,5})?",
                    message = "must be an exact origin like https://app.example.com (no path, no wildcard)")
                    String> allowedOrigins,
            @DefaultValue("3600") long maxAgeSeconds) {
    }
}
