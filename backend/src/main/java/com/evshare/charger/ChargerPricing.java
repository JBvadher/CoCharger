package com.evshare.charger;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * One row of a listing's price history ({@code charger_pricing}): time-based pricing per hour
 * with an optional minimum charge per booking. The current price has no {@code effectiveTo}.
 * Once a listing has been submitted a price change closes the current row and starts a new
 * one, so later bookings can keep the price they were created with (BR-CHG-06).
 */
@Entity
@Table(name = "charger_pricing")
class ChargerPricing {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "charger_id", nullable = false, updatable = false)
    private Long chargerId;

    @Column(nullable = false, length = 3, updatable = false)
    private String currency;

    @Column(name = "hourly_rate", nullable = false, precision = 12, scale = 2)
    private BigDecimal hourlyRate;

    @Column(name = "minimum_price", precision = 12, scale = 2)
    private BigDecimal minimumPrice;

    @Column(name = "effective_from", nullable = false)
    private Instant effectiveFrom;

    @Column(name = "effective_to")
    private Instant effectiveTo;

    @Column(name = "created_by_user_id")
    private Long createdByUserId;

    protected ChargerPricing() {
    }

    ChargerPricing(long chargerId, String currency, BigDecimal hourlyRate, BigDecimal minimumPrice,
                   Instant effectiveFrom, long createdByUserId) {
        this.chargerId = chargerId;
        this.currency = currency;
        this.hourlyRate = hourlyRate;
        this.minimumPrice = minimumPrice;
        this.effectiveFrom = effectiveFrom;
        this.createdByUserId = createdByUserId;
    }

    boolean sameAs(BigDecimal rate, BigDecimal minimum) {
        return hourlyRate.compareTo(rate) == 0
                && (minimumPrice == null ? minimum == null : minimum != null && minimumPrice.compareTo(minimum) == 0);
    }

    /** Draft prices were never offered to drivers, so they are corrected in place. */
    void correct(BigDecimal rate, BigDecimal minimum, long userId) {
        this.hourlyRate = rate;
        this.minimumPrice = minimum;
        this.createdByUserId = userId;
    }

    void close(Instant at) {
        this.effectiveTo = at;
    }

    Long getId() {
        return id;
    }

    Instant getEffectiveFrom() {
        return effectiveFrom;
    }

    String getCurrency() {
        return currency;
    }

    BigDecimal getHourlyRate() {
        return hourlyRate;
    }

    BigDecimal getMinimumPrice() {
        return minimumPrice;
    }
}
