package com.evshare.host;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Acceptance of the Host Agreement; {@code version} must be the current version shown by GET /host/onboarding. */
public record AgreementRequest(
        @NotBlank @Size(max = 32) String version,
        @AssertTrue(message = "must accept the Host Agreement") boolean accept) {
}
