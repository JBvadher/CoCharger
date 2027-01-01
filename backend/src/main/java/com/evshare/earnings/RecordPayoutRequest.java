package com.evshare.earnings;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;

/**
 * A transfer the admin has made outside EVShare.
 *
 * @param earningIds        the AVAILABLE rows it pays
 * @param amount            what was transferred; must be exactly their sum
 * @param externalReference bank or UPI reference (UTR)
 */
public record RecordPayoutRequest(@NotNull Long hostProfileId, @NotEmpty @Size(max = 1000) Set<@NotNull Long> earningIds,
                                  @NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal amount,
                                  @NotNull PayoutMethod method, @NotBlank @Size(max = 100) String externalReference,
                                  @NotNull @PastOrPresent Instant paidAt, @Size(max = 1000) String notes) {
}
