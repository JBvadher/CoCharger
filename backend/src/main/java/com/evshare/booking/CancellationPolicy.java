package com.evshare.booking;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;

/**
 * Driver cancellation terms (BR-CANC-01), snapshotted per booking. Thresholds are inclusive:
 * cancelling exactly {@code fullRefundMinHours} before the start still refunds everything (E16).
 */
public record CancellationPolicy(int fullRefundMinHours, int partialRefundMinHours, BigDecimal partialRefundPercent) {

    static final BigDecimal FULL = new BigDecimal("100.00");
    static final BigDecimal NONE = new BigDecimal("0.00");

    BigDecimal driverRefundPercent(Instant start, Instant now) {
        Duration notice = Duration.between(now, start);
        if (notice.compareTo(Duration.ofHours(fullRefundMinHours)) >= 0) {
            return FULL;
        }
        return notice.compareTo(Duration.ofHours(partialRefundMinHours)) >= 0 ? partialRefundPercent : NONE;
    }

    /** BR-REF-01. */
    static BigDecimal refundAmount(BigDecimal paid, BigDecimal percent) {
        return paid.multiply(percent).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }
}
