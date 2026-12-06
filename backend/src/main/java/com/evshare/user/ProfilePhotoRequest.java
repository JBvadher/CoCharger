package com.evshare.user;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Reference to an already stored profile photo. Keys must be in the caller's own namespace,
 * {@code avatars/{userId}/{uuid}.jpg} (the naming of docs/architecture.md §9), so a profile can
 * never point at another user's file or at a private document.
 */
public record ProfilePhotoRequest(
        @NotBlank @Size(max = 255)
        @Schema(example = "avatars/42/3f2a1c9e-8d4b-4e7a-9c1d-2b5e6f7a8b9c.jpg") String photoKey) {
}
