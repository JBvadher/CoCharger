package com.evshare.charger;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Bookable start times of a listing, per local date in {@code timeZone}. Advisory: nothing is
 * reserved. Carries no block reasons, closure reasons or booking details.
 */
public record PublicAvailabilityResponse(long chargerId, String timeZone, BookingRules rules, List<Day> days) {

    public record Day(LocalDate date, DayOfWeek dayOfWeek, List<Slot> slots) {
    }

    /** Any duration from {@code rules.minDurationMinutes} to {@code maxDurationMinutes}, in 30-minute steps. */
    public record Slot(Instant startAt, LocalDateTime localStart, int maxDurationMinutes) {
    }
}
