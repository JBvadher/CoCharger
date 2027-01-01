package com.evshare.charger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.evshare.charger.ChargerAvailability.Block;
import com.evshare.charger.ChargerAvailability.Interval;
import com.evshare.charger.ChargerAvailability.Problem;
import com.evshare.charger.ChargerAvailability.Violation;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Interval validation (BR-AVL-01..06): grid, duration, notice, advance window, weekly windows
 * (also across midnight), blocks, holidays, temporary closure, existing bookings and time zones
 * including DST changes. Pure logic, no Spring.
 */
class ChargerAvailabilityTest {

    static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    /** Monday 2026-12-07 10:00 IST. */
    static final Instant NOW = Instant.parse("2026-12-07T04:30:00Z");
    static final BookingRules RULES = new BookingRules(60, 240, 14, 60);

    /** Mon–Fri 08:00–20:00, Saturday night 20:00–24:00 continuing Sunday 00:00–06:00. */
    static final List<WeeklyWindow> WINDOWS = weekdaysPlusSaturdayNight();

    static List<WeeklyWindow> weekdaysPlusSaturdayNight() {
        List<WeeklyWindow> windows = new ArrayList<>(WeeklyWindow.daily(Set.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY,
                DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY), 480, 1200, "w"));
        windows.addAll(WeeklyWindow.daily(Set.of(DayOfWeek.SATURDAY), 1200, 360, "w"));
        return WeeklyWindow.normalize(windows, "w");
    }

    static ChargerAvailability schedule() {
        return new ChargerAvailability(IST, WINDOWS, RULES, List.of(), null, List.of());
    }

    static Instant ist(String localDateTime) {
        return LocalDateTime.parse(localDateTime).atZone(IST).toInstant();
    }

    static List<Violation> codes(ChargerAvailability a, String start, String end) {
        return a.check(ist(start), ist(end), NOW).stream().map(Problem::code).toList();
    }

    @Nested
    class WeeklyWindows {

        @ParameterizedTest(name = "{0} – {1} is bookable")
        @CsvSource({
                "2026-12-08T10:00, 2026-12-08T12:00",   // Tuesday, inside
                "2026-12-08T08:00, 2026-12-08T12:00",   // starts at window start
                "2026-12-08T16:00, 2026-12-08T20:00",   // ends at window end
                "2026-12-12T22:00, 2026-12-13T02:00",   // Saturday night into Sunday (continuous)
                "2026-12-12T20:00, 2026-12-12T21:00",   // Saturday 20:00
                "2026-12-13T05:00, 2026-12-13T06:00",   // Sunday until 06:00
                "2026-12-07T11:00, 2026-12-07T12:00"})  // today, exactly the minimum notice
        void inside(String start, String end) {
            assertThat(codes(schedule(), start, end)).isEmpty();
        }

        @ParameterizedTest(name = "{0} – {1} is outside")
        @CsvSource({
                "2026-12-08T07:30, 2026-12-08T09:00",   // starts before opening
                "2026-12-08T19:00, 2026-12-08T20:30",   // ends after closing
                "2026-12-12T10:00, 2026-12-12T11:00",   // Saturday daytime: closed
                "2026-12-13T05:30, 2026-12-13T06:30",   // Sunday past 06:00
                "2026-12-08T19:30, 2026-12-08T21:00"})  // weekday evening
        void outside(String start, String end) {
            assertThat(codes(schedule(), start, end)).containsExactly(Violation.OUTSIDE_AVAILABILITY);
        }

        @Test
        void midnightIsOnlyContinuousWhenBothDaysAreOpen() {
            ChargerAvailability longRules = new ChargerAvailability(IST, WINDOWS, new BookingRules(30, 720, 14, 60),
                    List.of(), null, List.of());
            // Friday 19:00 → Saturday 01:00: Friday closes at 20:00 and Saturday opens at 20:00.
            assertThat(codes(longRules, "2026-12-11T19:00", "2026-12-12T01:00"))
                    .containsExactly(Violation.OUTSIDE_AVAILABILITY);
            assertThat(codes(longRules, "2026-12-12T20:00", "2026-12-13T06:00")).isEmpty();
        }

        @Test
        void noWindowsMeansNothingIsBookable() {
            ChargerAvailability empty = new ChargerAvailability(IST, List.of(), RULES, List.of(), null, List.of());
            List<Problem> problems = empty.check(ist("2026-12-08T10:00"), ist("2026-12-08T11:00"), NOW);
            assertThat(problems).extracting(Problem::code).containsExactly(Violation.OUTSIDE_AVAILABILITY);
            assertThat(problems.getFirst().message()).contains("not set weekly availability");
        }

        @Test
        void coveredByWindowsIgnoresEverythingElse() {
            assertThat(schedule().coveredByWindows(ist("2026-12-08T09:00"), ist("2026-12-08T19:00"))).isTrue();
            assertThat(schedule().coveredByWindows(ist("2026-12-08T09:00"), ist("2026-12-08T20:30"))).isFalse();
        }
    }

    @Nested
    class GridDurationNoticeAndHorizon {

        @ParameterizedTest(name = "{0} – {1} is off the 30-minute grid")
        @CsvSource({
                "2026-12-08T10:15, 2026-12-08T11:15",
                "2026-12-08T10:00, 2026-12-08T11:10",
                "2026-12-08T10:00:30, 2026-12-08T11:00"})
        void offGrid(String start, String end) {
            // The window check is skipped for off-grid times; only the grid problem is reported.
            assertThat(codes(schedule(), start, end)).contains(Violation.INVALID_TIME_STEP)
                    .doesNotContain(Violation.OUTSIDE_AVAILABILITY);
        }

        @ParameterizedTest(name = "{0} minutes → valid = {1}")
        @CsvSource({"30, false", "60, true", "90, true", "240, true", "270, false"})
        void durationLimitsAreInclusive(int minutes, boolean valid) {
            Instant start = ist("2026-12-08T09:00");
            List<Problem> problems = schedule().check(start, start.plus(Duration.ofMinutes(minutes)), NOW);
            assertThat(problems.isEmpty()).isEqualTo(valid);
            if (!valid) {
                assertThat(problems).extracting(Problem::code).containsExactly(Violation.INVALID_DURATION);
            }
        }

        @Test
        void minimumNotice() {
            assertThat(codes(schedule(), "2026-12-07T10:30", "2026-12-07T11:30"))
                    .containsExactly(Violation.LEAD_TIME_TOO_SHORT);
            assertThat(codes(schedule(), "2026-12-07T11:00", "2026-12-07T12:00")).isEmpty();
            // A start in the past is also too short notice.
            assertThat(codes(schedule(), "2026-12-07T08:00", "2026-12-07T09:00"))
                    .containsExactly(Violation.LEAD_TIME_TOO_SHORT);
        }

        @Test
        void advanceBookingWindowIsInclusive() {
            Instant limit = NOW.plus(Duration.ofDays(14)); // Monday 2026-12-21 10:00 IST
            assertThat(schedule().check(limit, limit.plus(Duration.ofHours(1)), NOW)).isEmpty();
            Instant later = limit.plus(Duration.ofMinutes(30));
            assertThat(schedule().check(later, later.plus(Duration.ofHours(1)), NOW)).extracting(Problem::code)
                    .containsExactly(Violation.BEYOND_BOOKING_HORIZON);
        }

        @Test
        void everyBrokenRuleIsReportedInOrder() {
            ChargerAvailability a = new ChargerAvailability(IST, WINDOWS, RULES,
                    List.of(new Block(1, BlockType.HOLIDAY, ist("2026-12-07T00:00"), ist("2026-12-08T00:00"), null)),
                    new Interval(ist("2026-12-07T09:00"), null), List.of(new Interval(ist("2026-12-07T10:00"),
                            ist("2026-12-07T10:30"))));
            // Today 10:00–10:30 IST: too short, too soon, closed, holiday and booked.
            assertThat(codes(a, "2026-12-07T10:00", "2026-12-07T10:30")).containsExactly(
                    Violation.INVALID_DURATION, Violation.LEAD_TIME_TOO_SHORT, Violation.TEMPORARILY_CLOSED,
                    Violation.SLOT_BLOCKED, Violation.SLOT_UNAVAILABLE);
        }

        @Test
        void endMustBeAfterStart() {
            Instant t = ist("2026-12-08T10:00");
            assertThatThrownBy(() -> schedule().check(t, t, NOW)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> schedule().check(t, t.minusSeconds(1800), NOW))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    class BlocksClosureAndBookings {

        static final Block BLOCK = new Block(1, BlockType.BLOCKED, ist("2026-12-08T12:00"), ist("2026-12-08T14:00"),
                "Maintenance");
        static final Block HOLIDAY = new Block(2, BlockType.HOLIDAY, ist("2026-12-25T00:00"), ist("2026-12-26T00:00"),
                "Christmas");

        static ChargerAvailability with(List<Block> blocks, Interval closure, List<Interval> bookings) {
            return new ChargerAvailability(IST, WINDOWS, new BookingRules(60, 240, 30, 60), blocks, closure, bookings);
        }

        @ParameterizedTest(name = "{0} – {1} blocked = {2}")
        @CsvSource({
                "2026-12-08T11:00, 2026-12-08T13:00, true",    // overlaps the start
                "2026-12-08T13:00, 2026-12-08T15:00, true",    // overlaps the end
                "2026-12-08T12:30, 2026-12-08T13:30, true",    // inside
                "2026-12-08T11:00, 2026-12-08T15:00, true",    // contains
                "2026-12-08T10:00, 2026-12-08T12:00, false",   // ends when the block starts
                "2026-12-08T14:00, 2026-12-08T16:00, false"})  // starts when the block ends
        void blockOverlapUsesHalfOpenIntervals(String start, String end, boolean blocked) {
            List<Violation> codes = codes(with(List.of(BLOCK), null, List.of()), start, end);
            assertThat(codes.contains(Violation.SLOT_BLOCKED)).isEqualTo(blocked);
        }

        @Test
        void holidayBlocksTheWholeLocalDay() {
            ChargerAvailability a = with(List.of(HOLIDAY), null, List.of());
            List<Problem> problems = a.check(ist("2026-12-25T08:00"), ist("2026-12-25T09:00"), NOW);
            assertThat(problems).extracting(Problem::code).containsExactly(Violation.SLOT_BLOCKED);
            assertThat(problems.getFirst().message()).contains("holiday").contains("2026-12-25 00:00");
            assertThat(codes(a, "2026-12-24T19:00", "2026-12-24T20:00")).isEmpty();
            assertThat(codes(a, "2026-12-28T08:00", "2026-12-28T09:00")).isEmpty();
        }

        @Test
        void temporaryClosure() {
            Interval untilFurtherNotice = new Interval(ist("2026-12-09T00:00"), null);
            assertThat(codes(with(List.of(), untilFurtherNotice, List.of()), "2026-12-08T10:00", "2026-12-08T11:00"))
                    .isEmpty();
            assertThat(codes(with(List.of(), untilFurtherNotice, List.of()), "2026-12-30T10:00", "2026-12-30T11:00"))
                    .containsExactly(Violation.TEMPORARILY_CLOSED);
            Interval untilFriday = new Interval(ist("2026-12-09T00:00"), ist("2026-12-11T12:00"));
            assertThat(codes(with(List.of(), untilFriday, List.of()), "2026-12-11T11:00", "2026-12-11T12:00"))
                    .containsExactly(Violation.TEMPORARILY_CLOSED);
            assertThat(codes(with(List.of(), untilFriday, List.of()), "2026-12-11T12:00", "2026-12-11T13:00"))
                    .isEmpty();
        }

        @Test
        void existingBookingsAllowBackToBack() {
            List<Interval> booked = List.of(new Interval(ist("2026-12-08T10:00"), ist("2026-12-08T12:00")));
            ChargerAvailability a = with(List.of(), null, booked);
            assertThat(codes(a, "2026-12-08T11:30", "2026-12-08T12:30")).containsExactly(Violation.SLOT_UNAVAILABLE);
            assertThat(codes(a, "2026-12-08T09:00", "2026-12-08T10:00")).isEmpty();
            assertThat(codes(a, "2026-12-08T12:00", "2026-12-08T13:00")).isEmpty();
        }
    }

    @Nested
    class TimeZones {

        @Test
        void utcInstantsAreCheckedAgainstLocalWindows() {
            // 02:30Z is 08:00 IST (opening); 02:00Z is 07:30 IST (before opening).
            assertThat(schedule().check(Instant.parse("2026-12-08T02:30:00Z"), Instant.parse("2026-12-08T03:30:00Z"),
                    NOW)).isEmpty();
            assertThat(schedule().check(Instant.parse("2026-12-08T02:00:00Z"), Instant.parse("2026-12-08T03:00:00Z"),
                    NOW)).extracting(Problem::code).containsExactly(Violation.OUTSIDE_AVAILABILITY);
        }

        @Test
        void gridIsCheckedInLocalTime() {
            // Kathmandu is UTC+05:45: 04:15Z is 10:00 local (on the grid), 04:30Z is 10:15 local (off it).
            ZoneId kathmandu = ZoneId.of("Asia/Kathmandu");
            ChargerAvailability a = new ChargerAvailability(kathmandu, WINDOWS, RULES, List.of(), null, List.of());
            assertThat(a.check(Instant.parse("2026-12-08T04:15:00Z"), Instant.parse("2026-12-08T05:15:00Z"), NOW))
                    .isEmpty();
            assertThat(a.check(Instant.parse("2026-12-08T04:30:00Z"), Instant.parse("2026-12-08T05:30:00Z"), NOW))
                    .extracting(Problem::code).containsExactly(Violation.INVALID_TIME_STEP);
        }

        @Test
        void sameInstantIsInsideInOneZoneAndOutsideInAnother() {
            // One instant, two listings: closed in Kolkata, open in New York.
            Instant start = Instant.parse("2026-12-08T15:00:00Z"); // 20:30 IST, 10:00 New York
            Instant end = start.plus(Duration.ofHours(1));
            Instant now = Instant.parse("2026-12-07T00:00:00Z");
            assertThat(schedule().check(start, end, now)).extracting(Problem::code)
                    .containsExactly(Violation.OUTSIDE_AVAILABILITY);
            ChargerAvailability newYork = new ChargerAvailability(ZoneId.of("America/New_York"), WINDOWS, RULES,
                    List.of(), null, List.of());
            assertThat(newYork.check(start, end, now)).isEmpty();
        }

        static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
        static final List<WeeklyWindow> ALL_WEEK = WeeklyWindow.daily(Set.of(DayOfWeek.values()), 0, 1440, "w");
        static final BookingRules ANY = new BookingRules(30, 720, 365, 0);
        static final Instant BEFORE = Instant.parse("2026-01-01T00:00:00Z");

        static Instant ny(String local, boolean later) {
            var zoned = LocalDateTime.parse(local).atZone(NEW_YORK);
            return (later ? zoned.withLaterOffsetAtOverlap() : zoned.withEarlierOffsetAtOverlap()).toInstant();
        }

        @Test
        void springForwardDurationIsRealElapsedTime() {
            // 2026-03-08: 02:00 EST jumps to 03:00 EDT. 01:00 → 03:30 local is only 90 real minutes.
            ChargerAvailability a = new ChargerAvailability(NEW_YORK, ALL_WEEK, new BookingRules(120, 720, 365, 0),
                    List.of(), null, List.of());
            assertThat(a.check(ny("2026-03-08T01:00", false), ny("2026-03-08T03:30", false), BEFORE))
                    .extracting(Problem::code).containsExactly(Violation.INVALID_DURATION);
            assertThat(a.check(ny("2026-03-08T01:00", false), ny("2026-03-08T04:00", false), BEFORE)).isEmpty();
        }

        @Test
        void springForwardSkipsWindowsThatDoNotExist() {
            // A Sunday window 02:00–03:00 does not exist on 2026-03-08; 01:30–03:30 crosses the gap.
            List<WeeklyWindow> windows = List.of(new WeeklyWindow(DayOfWeek.SUNDAY, 90, 210));
            ChargerAvailability a = new ChargerAvailability(NEW_YORK, windows, ANY, List.of(), null, List.of());
            assertThat(a.check(ny("2026-03-08T01:30", false), ny("2026-03-08T03:30", false), BEFORE)).isEmpty();
            assertThat(a.openIntervals(LocalDate.parse("2026-03-08")))
                    .containsExactly(new Interval(ny("2026-03-08T01:30", false), ny("2026-03-08T03:30", false)));
            List<WeeklyWindow> onlyGap = List.of(new WeeklyWindow(DayOfWeek.SUNDAY, 120, 180));
            assertThat(new ChargerAvailability(NEW_YORK, onlyGap, ANY, List.of(), null, List.of())
                    .openIntervals(LocalDate.parse("2026-03-08"))).isEmpty();
        }

        @Test
        void fallBackRepeatedHourIsOfferedFromItsFirstOccurrenceOnly() {
            // 2026-11-01: 02:00 EDT falls back to 01:00 EST, so 01:00–02:00 happens twice.
            ChargerAvailability a = new ChargerAvailability(NEW_YORK, ALL_WEEK, ANY, List.of(), null, List.of());
            assertThat(a.check(ny("2026-11-01T01:00", false), ny("2026-11-01T01:00", true), BEFORE)).isEmpty();
            List<Problem> second = a.check(ny("2026-11-01T01:00", true), ny("2026-11-01T02:00", false), BEFORE);
            assertThat(second).extracting(Problem::code).containsExactly(Violation.OUTSIDE_AVAILABILITY);
            assertThat(second.getFirst().message()).contains("repeated local hour");
            // A booking through the repeated hour is fine and lasts 150 real minutes.
            Instant start = ny("2026-11-01T00:30", false);
            Instant end = ny("2026-11-01T02:00", false);
            assertThat(Duration.between(start, end).toMinutes()).isEqualTo(150);
            assertThat(a.check(start, end, BEFORE)).isEmpty();
        }
    }

    @Nested
    class Calendar {

        @Test
        void openHoursOfALocalDateInUtc() {
            assertThat(schedule().openIntervals(LocalDate.parse("2026-12-08")))
                    .containsExactly(new Interval(Instant.parse("2026-12-08T02:30:00Z"),
                            Instant.parse("2026-12-08T14:30:00Z")));
            assertThat(schedule().openIntervals(LocalDate.parse("2026-12-12")))
                    .containsExactly(new Interval(ist("2026-12-12T20:00"), ist("2026-12-13T00:00")));
            assertThat(schedule().openIntervals(LocalDate.parse("2026-12-13")))
                    .containsExactly(new Interval(ist("2026-12-13T00:00"), ist("2026-12-13T06:00")));
        }

        @Test
        void blocksAndClosureAreSubtracted() {
            Block lunch = new Block(1, BlockType.BLOCKED, ist("2026-12-08T12:00"), ist("2026-12-08T13:00"), null);
            ChargerAvailability a = new ChargerAvailability(IST, WINDOWS, RULES, List.of(lunch),
                    new Interval(ist("2026-12-08T18:00"), ist("2026-12-09T10:00")), List.of());
            assertThat(a.openIntervals(LocalDate.parse("2026-12-08"))).containsExactly(
                    new Interval(ist("2026-12-08T08:00"), ist("2026-12-08T12:00")),
                    new Interval(ist("2026-12-08T13:00"), ist("2026-12-08T18:00")));
            assertThat(a.openIntervals(LocalDate.parse("2026-12-09")))
                    .containsExactly(new Interval(ist("2026-12-09T10:00"), ist("2026-12-09T20:00")));
            Block holiday = new Block(2, BlockType.HOLIDAY, ist("2026-12-10T00:00"), ist("2026-12-11T00:00"), null);
            assertThat(new ChargerAvailability(IST, WINDOWS, RULES, List.of(holiday), null, List.of())
                    .openIntervals(LocalDate.parse("2026-12-10"))).isEmpty();
            assertThat(new ChargerAvailability(IST, WINDOWS, RULES, List.of(), new Interval(NOW, null), List.of())
                    .openIntervals(LocalDate.parse("2027-01-04"))).isEmpty();
        }
    }

    @Nested
    class Slots {

        /** Slots and the booking check must agree: same starts, and the longest duration is really the longest. */
        private void assertMatchesCheck(ChargerAvailability a, LocalDate date, Instant now) {
            Map<Instant, Integer> expected = new LinkedHashMap<>();
            for (Instant t = date.atStartOfDay(a.zone()).toInstant();
                    t.isBefore(date.plusDays(1).atStartOfDay(a.zone()).toInstant()); t = t.plusSeconds(1800)) {
                for (int d = a.rules().minDurationMinutes(); d <= a.rules().maxDurationMinutes(); d += 30) {
                    if (a.check(t, t.plusSeconds(d * 60L), now).isEmpty()) {
                        expected.put(t, d);
                    }
                }
            }
            Map<Instant, Integer> actual = new LinkedHashMap<>();
            a.slots(date, now).forEach(s -> actual.put(s.start(), s.maxDurationMinutes()));
            assertThat(actual).as("%s %s", a.zone(), date).isEqualTo(expected);
        }

        @Test
        void matchTheIntervalCheckAroundBlocksBookingsClosureNoticeAndMidnight() {
            ChargerAvailability busy = new ChargerAvailability(IST, WINDOWS, RULES,
                    List.of(new ChargerAvailability.Block(1, BlockType.BLOCKED, ist("2026-12-08T12:00"),
                            ist("2026-12-08T13:30"), null)),
                    new ChargerAvailability.Interval(ist("2026-12-10T10:00"), ist("2026-12-11T09:00")),
                    List.of(new ChargerAvailability.Interval(ist("2026-12-08T15:00"), ist("2026-12-08T16:00")),
                            new ChargerAvailability.Interval(ist("2026-12-13T01:00"), ist("2026-12-13T02:00"))));
            for (LocalDate date = LocalDate.of(2026, 12, 6); date.isBefore(LocalDate.of(2026, 12, 24));
                    date = date.plusDays(1)) {
                assertMatchesCheck(schedule(), date, NOW);
                assertMatchesCheck(busy, date, NOW);
            }
            assertThat(busy.slots(LocalDate.of(2026, 12, 8), NOW)).isNotEmpty();
        }

        @Test
        void matchTheIntervalCheckWhenClocksSpringForward() {
            ChargerAvailability berlin = new ChargerAvailability(ZoneId.of("Europe/Berlin"),
                    WeeklyWindow.daily(Set.of(DayOfWeek.values()), 0, 1440, "w"), new BookingRules(30, 240, 30, 30),
                    List.of(), null, List.of());
            Instant now = Instant.parse("2027-03-20T00:00:00Z");
            assertMatchesCheck(berlin, LocalDate.of(2027, 3, 27), now);
            assertMatchesCheck(berlin, LocalDate.of(2027, 3, 28), now);
            assertThat(berlin.slots(LocalDate.of(2027, 3, 28), now)).hasSize(46);
        }
    }
}
