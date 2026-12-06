package com.evshare.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body of verify-email/resend and password-reset/request. */
public record EmailRequest(@NotBlank @Email @Size(max = 254) String email) {
}
