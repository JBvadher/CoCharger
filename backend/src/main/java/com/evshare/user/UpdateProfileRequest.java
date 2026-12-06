package com.evshare.user;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Personal information (FR-PROF-01). Replaces name and city; {@code city} null or blank clears
 * it; {@code preferredLocale} null keeps the current value. Email is not editable here.
 */
public record UpdateProfileRequest(
        @NotBlank @Size(max = 100) String fullName,
        @Size(max = 100) String city,
        @Size(max = 10) @Pattern(regexp = "^[a-z]{2,3}(-[A-Z]{2})?$", message = "must look like en-IN")
        @Schema(example = "en-IN") String preferredLocale) {
}
