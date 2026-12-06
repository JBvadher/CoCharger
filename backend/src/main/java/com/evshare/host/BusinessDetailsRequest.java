package com.evshare.host;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * Host address and, for BUSINESS hosts, the registered business. The address is one of the
 * caller's own HOME or BILLING addresses managed at {@code /api/v1/addresses}; it is private and
 * shown only to the host and admins.
 */
public record BusinessDetailsRequest(
        @NotNull @Positive @Schema(description = "Id of one of my HOME/BILLING addresses") Long addressId,
        @Size(max = 150) @Schema(description = "Registered business name; required for BUSINESS hosts") String legalName,
        @Size(max = 20) @Schema(description = "GSTIN, optional; BUSINESS hosts only", example = "29ABCDE1234F1Z5")
        String gstin) {
}
