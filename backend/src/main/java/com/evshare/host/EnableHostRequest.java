package com.evshare.host;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Enables the host capability on the caller's account (FR-HOST-01/03). */
public record EnableHostRequest(
        @NotBlank @Size(max = 60) String displayName,
        @Size(max = 1000) String bio,
        @AssertTrue(message = "must accept the Host Terms") boolean acceptHostTerms) {
}
