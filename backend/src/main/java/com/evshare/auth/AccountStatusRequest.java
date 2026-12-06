package com.evshare.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Reason recorded in the admin audit log. */
public record AccountStatusRequest(@NotBlank @Size(max = 1000) String reason) {
}
