package com.evshare.host;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Host type and public host profile. Changing the type of a VERIFIED host is not allowed. */
public record HostProfileRequest(
        @NotNull HostType hostType,
        @NotBlank @Size(max = 60) String displayName,
        @Size(max = 1000) String bio) {
}
