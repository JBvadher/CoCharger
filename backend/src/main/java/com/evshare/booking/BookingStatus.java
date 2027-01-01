package com.evshare.booking;

import java.util.EnumSet;
import java.util.Set;

/**
 * Booking lifecycle ({@code bookings.status}, BR-BOOK-01/10).
 * <pre>
 * PENDING_PAYMENT → CONFIRMED | EXPIRED | CANCELLED
 * CONFIRMED       → IN_PROGRESS | COMPLETED | CANCELLED
 * IN_PROGRESS     → COMPLETED | DISPUTED
 * COMPLETED       → DISPUTED
 * DISPUTED        → COMPLETED | REFUND_PENDING
 * EXPIRED         → CONFIRMED | REFUND_PENDING                  (late payment, BR-PAY-07)
 * CANCELLED       → REFUND_PENDING → REFUNDED
 * </pre>
 */
public enum BookingStatus {
    PENDING_PAYMENT,
    CONFIRMED,
    CANCELLED,
    IN_PROGRESS,
    COMPLETED,
    EXPIRED,
    REFUND_PENDING,
    REFUNDED,
    DISPUTED;

    Set<BookingStatus> next() {
        return switch (this) {
            case PENDING_PAYMENT -> EnumSet.of(CONFIRMED, EXPIRED, CANCELLED);
            case CONFIRMED -> EnumSet.of(IN_PROGRESS, COMPLETED, CANCELLED);
            case IN_PROGRESS -> EnumSet.of(COMPLETED, DISPUTED);
            case COMPLETED -> EnumSet.of(DISPUTED);
            case DISPUTED -> EnumSet.of(COMPLETED, REFUND_PENDING);
            case EXPIRED -> EnumSet.of(CONFIRMED, REFUND_PENDING);
            case CANCELLED -> EnumSet.of(REFUND_PENDING);
            case REFUND_PENDING -> EnumSet.of(REFUNDED);
            case REFUNDED -> EnumSet.noneOf(BookingStatus.class);
        };
    }
}
