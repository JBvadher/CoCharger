package com.evshare.host;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * "Become a host" on the caller's existing account (FR-HOST-01, BR-ACC-04). Starts onboarding in
 * DRAFT. The Host Agreement can be accepted here or later with {@code POST /host/onboarding/agreement}.
 */
public record EnableHostRequest(
        @NotBlank @Size(max = 60) String displayName,
        @Size(max = 1000) String bio,
        @Schema(description = "INDIVIDUAL (default) or BUSINESS") HostType hostType,
        @Schema(description = "true accepts the current Host Agreement version now") Boolean acceptHostTerms) {
}
