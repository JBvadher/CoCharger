package com.evshare.booking;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** One row of the append-only {@code booking_status_history}. */
@Entity
@Table(name = "booking_status_history")
class BookingStatusChange {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "booking_id", nullable = false, updatable = false)
    private Long bookingId;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", length = 32, updatable = false)
    private BookingStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", nullable = false, length = 32, updatable = false)
    private BookingStatus toStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "actor_type", nullable = false, length = 16, updatable = false)
    private BookingActor actor;

    @Column(name = "changed_by_user_id", updatable = false)
    private Long changedByUserId;

    @Column(length = 1000, updatable = false)
    private String reason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected BookingStatusChange() {
    }

    BookingStatusChange(long bookingId, BookingStatus fromStatus, BookingStatus toStatus, BookingActor actor,
                        Long changedByUserId, String reason, Instant now) {
        this.bookingId = bookingId;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.actor = actor;
        this.changedByUserId = changedByUserId;
        this.reason = reason;
        this.createdAt = now;
    }

    BookingStatus getFromStatus() {
        return fromStatus;
    }

    BookingStatus getToStatus() {
        return toStatus;
    }

    BookingActor getActor() {
        return actor;
    }

    String getReason() {
        return reason;
    }

    Instant getCreatedAt() {
        return createdAt;
    }
}
