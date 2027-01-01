package com.evshare.charger;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

/**
 * A blocked period of a listing ({@code charger_blocked_periods}), stored as UTC instants with
 * an exclusive end. Whole-day blocks also keep their local dates ({@code startDate}..{@code
 * endDate}, inclusive) so the instants can be derived again if the listing's time zone changes.
 */
@Entity
@Table(name = "charger_blocked_periods")
class BlockedPeriod {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "charger_id", nullable = false, updatable = false)
    private Long chargerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "block_type", nullable = false, length = 16, updatable = false)
    private BlockType type;

    @Column(name = "start_at", nullable = false)
    private Instant startAt;

    @Column(name = "end_at", nullable = false)
    private Instant endAt;

    @Column(name = "start_date", updatable = false)
    private LocalDate startDate;

    @Column(name = "end_date", updatable = false)
    private LocalDate endDate;

    @Column(length = 255, updatable = false)
    private String reason;

    @Column(name = "created_by_user_id", nullable = false, updatable = false)
    private Long createdByUserId;

    @Column(name = "created_at", insertable = false, updatable = false)
    private Instant createdAt;

    protected BlockedPeriod() {
    }

    BlockedPeriod(long chargerId, BlockType type, Instant startAt, Instant endAt, LocalDate startDate,
                  LocalDate endDate, String reason, long createdByUserId) {
        this.chargerId = chargerId;
        this.type = type;
        this.startAt = startAt;
        this.endAt = endAt;
        this.startDate = startDate;
        this.endDate = endDate;
        this.reason = reason;
        this.createdByUserId = createdByUserId;
    }

    boolean isWholeDays() {
        return startDate != null;
    }

    /** Re-derives a whole-day block's instants after a time zone change. */
    void moveTo(Instant startAt, Instant endAt) {
        this.startAt = startAt;
        this.endAt = endAt;
    }

    Long getId() {
        return id;
    }

    Long getChargerId() {
        return chargerId;
    }

    BlockType getType() {
        return type;
    }

    Instant getStartAt() {
        return startAt;
    }

    Instant getEndAt() {
        return endAt;
    }

    LocalDate getStartDate() {
        return startDate;
    }

    LocalDate getEndDate() {
        return endDate;
    }

    String getReason() {
        return reason;
    }

    Instant getCreatedAt() {
        return createdAt;
    }
}
