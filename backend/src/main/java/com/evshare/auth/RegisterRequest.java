package com.evshare.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** FR-AUTH-01. Password rules (BR-ACC-02) are checked by the service. */
public record RegisterRequest(
        @NotBlank @Size(max = 100) String fullName,
        @NotBlank @Email @Size(max = 254) String email,
        @NotNull @Size(max = 72) @Schema(format = "password") String password,
        @NotNull @AssertTrue(message = "You must accept the Terms of Service and Privacy Policy.")
        Boolean acceptTerms) {

    @Override
    public String toString() {
        return "RegisterRequest[email=" + email + "]";
    }
}
