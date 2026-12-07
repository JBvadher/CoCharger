package com.evshare.charger;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Result of checking a requested interval: {@code valid} when no rule is broken. Times are
 * returned as UTC instants and in the listing's time zone. Nothing is reserved: the booking
 * module repeats the check under the charger lock.
 */
public record IntervalCheckResponse(long chargerId, boolean valid, String timeZone, Instant startAt, Instant endAt,
                                    LocalDateTime localStart, LocalDateTime localEnd, long durationMinutes,
                                    List<Violation> violations, BookingRules rules) {

    public record Violation(String code, String message) {
    }
}
