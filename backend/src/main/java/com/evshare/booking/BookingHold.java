package com.evshare.booking;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** The time limit of an unpaid booking. The slot is free as soon as the hold is no longer active. */
@Entity
@Table(name = "booking_holds")
class BookingHold {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "booking_id", nullable = false, updatable = false)
    private Long bookingId;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "released_at")
    private Instant releasedAt;

    /** CONFIRMED, EXPIRED or CANCELLED. */
    @Column(name = "release_reason", length = 16)
    private String releaseReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected BookingHold() {
    }

    BookingHold(long bookingId, Instant now, Instant expiresAt) {
        this.bookingId = bookingId;
        this.createdAt = now;
        this.expiresAt = expiresAt;
    }

    boolean isActive(Instant now) {
        return releasedAt == null && expiresAt.isAfter(now);
    }

    void release(BookingStatus reason, Instant now) {
        if (releasedAt == null) {
            this.releasedAt = now;
            this.releaseReason = reason.name();
        }
    }

    Instant getExpiresAt() {
        return expiresAt;
    }
}
