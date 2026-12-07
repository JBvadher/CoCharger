package com.evshare.charger;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * A listing's availability as its host and admins see it.
 *
 * @param configured              at least one weekly window exists (required to submit, BR-CHG-04)
 * @param bookingRules            the listing's own values ({@code null} = platform default)
 * @param effectiveRules          what applies now (own values kept inside the platform limits)
 * @param platformLimits          the platform settings the own values must stay within
 * @param closure                 the current or upcoming temporary closure, or {@code null}
 * @param blocks                  blocked dates and holidays that have not ended, earliest first
 * @param bookingsOutsideSchedule active future bookings no longer inside the weekly windows; they
 *                                stay valid (FR-AVL-05) and are shown so the host can act
 */
public record AvailabilityResponse(long chargerId, String timeZone, boolean configured, List<Window> weeklyWindows,
                                   Rules bookingRules, BookingRules effectiveRules, BookingRules platformLimits,
                                   Closure closure, List<Block> blocks, long bookingsOutsideSchedule) {

    public record Window(DayOfWeek dayOfWeek, String start, String end) {
    }

    public record Rules(Integer minBookingMinutes, Integer maxBookingMinutes, Integer advanceBookingDays,
                        Integer minNoticeMinutes) {
    }

    /** {@code until}/{@code localUntil} are {@code null} for a closure until further notice. */
    public record Closure(Instant from, Instant until, LocalDateTime localFrom, LocalDateTime localUntil,
                          String reason) {
    }

    /**
     * A block: UTC instants, the same times in the listing's zone, and for whole-day blocks the
     * local dates ({@code endDate} inclusive).
     */
    public record Block(long id, BlockType type, Instant startAt, Instant endAt, LocalDateTime localStart,
                        LocalDateTime localEnd, LocalDate startDate, LocalDate endDate, String reason,
                        Instant createdAt) {
    }
}
