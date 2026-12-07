package com.evshare.charger;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.DayOfWeek;
import java.util.List;
import java.util.Set;

/**
 * A listing's availability rules (create or full replacement). The weekly schedule is the union
 * of {@code weeklySchedule} (same hours on every operating day) and {@code customWindows}
 * (any further intervals); at least one window is required and windows on the same day must not
 * overlap. Times are {@code HH:mm} in the listing's time zone on the 30-minute grid, {@code 24:00}
 * allowed as an end. Booking rules left {@code null} use the platform defaults; a listing may
 * only narrow the platform limits.
 *
 * @param timeZone           IANA zone id such as {@code Asia/Kolkata}; {@code null} keeps the current zone
 * @param minBookingMinutes  minimum booking duration (multiple of 30)
 * @param maxBookingMinutes  maximum booking duration (multiple of 30)
 * @param advanceBookingDays how many days ahead a booking may start
 * @param minNoticeMinutes   how long before its start a booking must be made (multiple of 30)
 */
public record AvailabilityRequest(
        @Size(max = 64) String timeZone,
        @Valid DailySchedule weeklySchedule,
        @Size(max = 100) List<@Valid @NotNull Window> customWindows,
        @Min(30) @Max(1440) Integer minBookingMinutes,
        @Min(30) @Max(1440) Integer maxBookingMinutes,
        @Min(1) @Max(365) Integer advanceBookingDays,
        @Min(0) @Max(PlatformBookingSettings.MAX_NOTICE_MINUTES) Integer minNoticeMinutes) {

    /**
     * Weekly operating days with one daily start and end time. An end earlier than the start
     * runs overnight into the next day; {@code 00:00–24:00} is open all day.
     */
    public record DailySchedule(@NotEmpty Set<@NotNull DayOfWeek> operatingDays, @NotBlank String dailyStart,
                                @NotBlank String dailyEnd) {
    }

    /** One custom availability interval on a day of the week. */
    public record Window(@NotNull DayOfWeek dayOfWeek, @NotBlank String start, @NotBlank String end) {
    }
}
