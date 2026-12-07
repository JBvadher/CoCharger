package com.evshare.charger;

import static com.evshare.charger.WeeklyWindowTest.fieldCode;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Booking rule limits, time zone ids and the parsing of requested times. */
class AvailabilityRulesTest {

    static final BookingRules PLATFORM = new BookingRules(30, 720, 30, 30);
    static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    static final ZoneId NEW_YORK = ZoneId.of("America/New_York");

    static AvailabilityRequest rules(Integer min, Integer max, Integer days, Integer notice) {
        return new AvailabilityRequest(null, null, null, min, max, days, notice);
    }

    @ParameterizedTest(name = "min {0}, max {1}, days {2}, notice {3} accepted")
    @CsvSource(nullValues = "-", value = {
            "-, -, -, -", "30, 720, 30, 30", "60, 240, 14, 60", "120, 120, 1, 1410", "-, 90, -, -", "360, -, -, -"})
    void acceptsRulesInsidePlatformLimits(Integer min, Integer max, Integer days, Integer notice) {
        AvailabilityService.validateRules(rules(min, max, days, notice), PLATFORM);
    }

    @ParameterizedTest(name = "min {0}, max {1}, days {2}, notice {3} → {4} rejected")
    @CsvSource(nullValues = "-", value = {
            "45, -, -, -, minBookingMinutes",       // not a multiple of 30
            "750, -, -, -, minBookingMinutes",      // above the platform maximum
            "-, 750, -, -, maxBookingMinutes",
            "120, 90, -, -, maxBookingMinutes",     // max below min
            "-, 100, -, -, maxBookingMinutes",
            "-, -, 31, -, advanceBookingDays",      // beyond the platform horizon
            "-, -, -, 0, minNoticeMinutes",         // shorter than the platform minimum notice
            "-, -, -, 45, minNoticeMinutes",
            "-, -, 1, 1440, minNoticeMinutes"})     // notice must be shorter than the advance window
    void rejectsRulesOutsidePlatformLimits(Integer min, Integer max, Integer days, Integer notice, String field) {
        var e = org.assertj.core.api.Assertions.catchThrowableOfType(com.evshare.common.error.ApiException.class,
                () -> AvailabilityService.validateRules(rules(min, max, days, notice), PLATFORM));
        assertThat(e.fieldErrors().getFirst().field()).isEqualTo(field);
        assertThat(e.fieldErrors().getFirst().code()).isEqualTo("INVALID_BOOKING_RULE");
    }

    @Test
    void effectiveRulesFallBackToAndStayInsideThePlatformLimits() {
        assertThat(PlatformBookingSettings.effective(PLATFORM, null, null, null, null)).isEqualTo(PLATFORM);
        assertThat(PlatformBookingSettings.effective(PLATFORM, 60, 240, 14, 120))
                .isEqualTo(new BookingRules(60, 240, 14, 120));
        // The platform later tightened its limits: stored listing values are clamped.
        BookingRules tighter = new BookingRules(60, 480, 7, 60);
        assertThat(PlatformBookingSettings.effective(tighter, 30, 600, 14, 30))
                .isEqualTo(new BookingRules(60, 480, 7, 60));
    }

    @ParameterizedTest(name = "{0} is a valid time zone")
    @ValueSource(strings = {"Asia/Kolkata", "Asia/Calcutta", "Asia/Kathmandu", "America/New_York", "UTC",
            " Asia/Kolkata "})
    void acceptsIanaZones(String id) {
        assertThat(AvailabilityService.parseZone(id).getId()).isEqualTo(id.trim());
    }

    @ParameterizedTest(name = "{0} is not accepted")
    @ValueSource(strings = {"+05:30", "UTC+05:30", "IST", "Mars/Olympus", "asia/kolkata", ""})
    void rejectsOffsetsAbbreviationsAndUnknownZones(String id) {
        assertThat(fieldCode(() -> AvailabilityService.parseZone(id))).isEqualTo("INVALID_TIME_ZONE");
    }

    @ParameterizedTest(name = "{0} in Kolkata → {1}")
    @CsvSource({
            "2026-12-08T10:00, 2026-12-08T04:30:00Z",              // local, read in the listing's zone
            "2026-12-08T10:00:00, 2026-12-08T04:30:00Z",
            "2026-12-08T10:00:00+05:30, 2026-12-08T04:30:00Z",     // explicit offset
            "2026-12-08T04:30:00Z, 2026-12-08T04:30:00Z",          // UTC
            "2026-12-08T00:00:00-05:00, 2026-12-08T05:00:00Z",     // another offset
            "2026-12-08T04:30:00.000Z, 2026-12-08T04:30:00Z"})
    void parsesInstantsAndLocalTimes(String value, String expected) {
        assertThat(AvailabilityService.parseTime(value, IST, "start")).isEqualTo(Instant.parse(expected));
    }

    @ParameterizedTest(name = "{0} is rejected")
    @ValueSource(strings = {"2026-12-08", "10:00", "2026-12-08 10:00", "tomorrow", "2026-13-01T10:00",
            "2026-12-08T10:00+5:30"})
    void rejectsMalformedTimes(String value) {
        assertThat(fieldCode(() -> AvailabilityService.parseTime(value, IST, "start"))).isEqualTo("INVALID_DATE_TIME");
    }

    @Test
    void localTimesAroundDaylightSavingChanges() {
        // 02:30 does not exist in New York on 2026-03-08.
        assertThat(fieldCode(() -> AvailabilityService.parseTime("2026-03-08T02:30", NEW_YORK, "start")))
                .isEqualTo("INVALID_DATE_TIME");
        // 01:30 happens twice on 2026-11-01: the first occurrence (EDT, UTC-4) is used.
        assertThat(AvailabilityService.parseTime("2026-11-01T01:30", NEW_YORK, "start"))
                .isEqualTo(Instant.parse("2026-11-01T05:30:00Z"));
        // With an explicit offset the second occurrence can still be named.
        assertThat(AvailabilityService.parseTime("2026-11-01T01:30-05:00", NEW_YORK, "start"))
                .isEqualTo(Instant.parse("2026-11-01T06:30:00Z"));
    }
}
