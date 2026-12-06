package com.evshare.host;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Bank account for host payouts (FR-HOST-02). The account number is encrypted before it is
 * stored and is never returned; responses show the last 4 digits only.
 */
public record PayoutDetailsRequest(
        @NotBlank @Size(max = 100) String accountHolderName,
        @NotBlank @Size(max = 100) String bankName,
        @NotBlank @Size(max = 30) @Schema(description = "9–18 digits; spaces are ignored") String accountNumber,
        @NotBlank @Size(max = 20) @Schema(example = "HDFC0001234") String ifsc) {

    /** Never log the account number. */
    @Override
    public String toString() {
        return "PayoutDetailsRequest[accountHolderName=" + accountHolderName + ", bankName=" + bankName
                + ", accountNumber=****, ifsc=" + ifsc + "]";
    }
}
