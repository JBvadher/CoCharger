package com.evshare.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** FR-AUTH-07. */
public record ChangePasswordRequest(
        @NotBlank @Size(max = 200) @Schema(format = "password") String currentPassword,
        @NotNull @Size(max = 72) @Schema(format = "password") String newPassword) {

    @Override
    public String toString() {
        return "ChangePasswordRequest[***]";
    }
}
