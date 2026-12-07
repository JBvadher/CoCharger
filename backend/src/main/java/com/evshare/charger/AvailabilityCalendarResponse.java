package com.evshare.charger;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Open hours per local date: weekly windows minus blocks and the temporary closure. Bookings,
 * notice and the advance window are not applied here (the booking slots endpoint will).
 */
public record AvailabilityCalendarResponse(long chargerId, String timeZone, List<Day> days) {

    public record Day(LocalDate date, DayOfWeek dayOfWeek, List<Open> open) {
    }

    public record Open(Instant startAt, Instant endAt, LocalDateTime localStart, LocalDateTime localEnd) {
    }
}
