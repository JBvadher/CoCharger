package com.evshare.charger;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * One weekly availability window ({@code availability_rules}): a day of week (ISO 1 = Monday)
 * and minutes from local midnight in the listing's time zone, end exclusive, {@code 1440} = 24:00.
 */
@Entity
@Table(name = "availability_rules")
class AvailabilityRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "charger_id", nullable = false, updatable = false)
    private Long chargerId;

    @Column(name = "day_of_week", nullable = false, updatable = false)
    private byte dayOfWeek;

    @Column(name = "start_minute", nullable = false, updatable = false)
    private short startMinute;

    @Column(name = "end_minute", nullable = false, updatable = false)
    private short endMinute;

    protected AvailabilityRule() {
    }

    AvailabilityRule(long chargerId, WeeklyWindow window) {
        this.chargerId = chargerId;
        this.dayOfWeek = (byte) window.day().getValue();
        this.startMinute = (short) window.startMinute();
        this.endMinute = (short) window.endMinute();
    }

    Long getChargerId() {
        return chargerId;
    }

    WeeklyWindow toWindow() {
        return new WeeklyWindow(java.time.DayOfWeek.of(dayOfWeek), startMinute, endMinute);
    }
}
