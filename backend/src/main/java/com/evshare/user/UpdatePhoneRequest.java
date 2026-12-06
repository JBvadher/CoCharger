package com.evshare.user;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * New mobile number in international format. Spaces, dots, hyphens and brackets are ignored
 * and a leading {@code 00} is read as {@code +}; the result must be E.164 (FR-PROF-01).
 */
public record UpdatePhoneRequest(
        @NotBlank @Size(max = 32) @Schema(example = "+91 98765 43210") String phone) {

    @Override
    public String toString() {
        return "UpdatePhoneRequest[***]";
    }
}
