package com.evshare.host;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Host onboarding settings ({@code app.host.*}).
 *
 * @param agreementVersion current Host Agreement version ({@code HOST_AGREEMENT_VERSION}); a host who
 *                         accepted an older version must accept again before submitting
 * @param maxDocumentBytes largest verification document accepted (default 5 MB)
 */
@Validated
@ConfigurationProperties("app.host")
public record HostProperties(
        @NotBlank @DefaultValue("2026-12-01") String agreementVersion,
        @Min(1024) @Max(20 * 1024 * 1024) @DefaultValue("5242880") int maxDocumentBytes) {
}
