package com.evshare.host;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Admin decision with a reason shown to the host (reject, suspend, reinstate). */
public record ReasonRequest(@NotBlank @Size(max = 1000) String reason) {
}
