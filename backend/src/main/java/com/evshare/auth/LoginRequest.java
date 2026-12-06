package com.evshare.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank @Size(max = 254) String email,
        @NotBlank @Size(max = 200) @Schema(format = "password") String password) {

    @Override
    public String toString() {
        return "LoginRequest[email=" + email + "]";
    }
}
