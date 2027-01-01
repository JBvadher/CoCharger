package com.evshare.earnings;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One earnings row. Refund adjustments have negative amounts.
 *
 * @param entryType   BOOKING_PAYMENT or REFUND_ADJUSTMENT
 * @param availableAt when it can be paid out, null until the booking is over
 */
public record EarningResponse(long id, String bookingReference, long chargerId, String chargerName, String entryType,
                              BigDecimal grossAmount, BigDecimal commissionRate, BigDecimal commissionAmount,
                              BigDecimal netAmount, String currency, EarningStatus status, Instant availableAt,
                              Long payoutId, Instant createdAt) {
}
