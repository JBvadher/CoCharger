package com.evshare.charger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.evshare.common.error.ApiException;
import java.time.DayOfWeek;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** Turning host input (operating days, daily hours, custom intervals) into weekly windows. */
class WeeklyWindowTest {

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({"00:00, 0", "08:00, 480", "08:30, 510", "23:30, 1410", "24:00, 1440", "' 20:00 ', 1200"})
    void parsesTimesOnTheGrid(String value, int minutes) {
        assertThat(WeeklyWindow.parse(value, "f")).isEqualTo(minutes);
        assertThat(WeeklyWindow.format(minutes)).isEqualTo(value.trim());
    }

    @ParameterizedTest(name = "{0} is not a time")
    @NullAndEmptySource
    @ValueSource(strings = {"8:00", "24:30", "25:00", "12:60", "noon", "12.00", "T12:00"})
    void rejectsMalformedTimes(String value) {
        assertThat(fieldCode(() -> WeeklyWindow.parse(value, "f"))).isEqualTo("INVALID_TIME");
    }

    @ParameterizedTest(name = "{0} is off the grid")
    @ValueSource(strings = {"08:15", "08:01", "23:59"})
    void rejectsOffGridTimes(String value) {
        assertThat(fieldCode(() -> WeeklyWindow.parse(value, "f"))).isEqualTo("INVALID_TIME_STEP");
    }

    @Test
    void sameHoursOnEveryOperatingDay() {
        List<WeeklyWindow> windows = WeeklyWindow.daily(Set.of(DayOfWeek.FRIDAY, DayOfWeek.MONDAY), 480, 1200, "s");
        assertThat(windows).containsExactly(new WeeklyWindow(DayOfWeek.MONDAY, 480, 1200),
                new WeeklyWindow(DayOfWeek.FRIDAY, 480, 1200));
    }

    @Test
    void overnightHoursContinueOnTheNextDayIncludingSundayToMonday() {
        List<WeeklyWindow> windows = WeeklyWindow.daily(Set.of(DayOfWeek.SUNDAY), 1320, 120, "s");
        assertThat(windows).containsExactly(new WeeklyWindow(DayOfWeek.SUNDAY, 1320, 1440),
                new WeeklyWindow(DayOfWeek.MONDAY, 0, 120));
    }

    @Test
    void midnightAsEndMeansEndOfDayAndAllDayIsAllowed() {
        assertThat(WeeklyWindow.daily(Set.of(DayOfWeek.TUESDAY), 480, 0, "s"))
                .containsExactly(new WeeklyWindow(DayOfWeek.TUESDAY, 480, 1440));
        assertThat(WeeklyWindow.daily(Set.of(DayOfWeek.TUESDAY), 0, 1440, "s"))
                .containsExactly(new WeeklyWindow(DayOfWeek.TUESDAY, 0, 1440));
        assertThat(WeeklyWindow.daily(Set.of(DayOfWeek.TUESDAY), 0, 0, "s"))
                .containsExactly(new WeeklyWindow(DayOfWeek.TUESDAY, 0, 1440));
    }

    @Test
    void rejectsEmptyDailyHoursAndTwentyFourAsStart() {
        assertThat(fieldCode(() -> WeeklyWindow.daily(Set.of(DayOfWeek.MONDAY), 480, 480, "s")))
                .isEqualTo("EMPTY_WINDOW");
        assertThat(fieldCode(() -> WeeklyWindow.daily(Set.of(DayOfWeek.MONDAY), 1440, 60, "s")))
                .isEqualTo("INVALID_TIME");
    }

    @Test
    void normalizeSortsAndMergesTouchingWindows() {
        List<WeeklyWindow> result = WeeklyWindow.normalize(List.of(
                new WeeklyWindow(DayOfWeek.WEDNESDAY, 720, 840),
                new WeeklyWindow(DayOfWeek.MONDAY, 600, 660),
                new WeeklyWindow(DayOfWeek.WEDNESDAY, 480, 720),
                new WeeklyWindow(DayOfWeek.MONDAY, 480, 540)), "c");
        assertThat(result).containsExactly(new WeeklyWindow(DayOfWeek.MONDAY, 480, 540),
                new WeeklyWindow(DayOfWeek.MONDAY, 600, 660), new WeeklyWindow(DayOfWeek.WEDNESDAY, 480, 840));
    }

    @ParameterizedTest(name = "{0}–{1} overlaps 08:00–12:00")
    @CsvSource({"600, 780", "420, 540", "480, 720", "540, 600", "0, 1440"})
    void rejectsOverlapsOnTheSameDay(int start, int end) {
        ApiException e = catchThrowableOfType(ApiException.class, () -> WeeklyWindow.normalize(List.of(
                new WeeklyWindow(DayOfWeek.MONDAY, 480, 720), new WeeklyWindow(DayOfWeek.MONDAY, start, end)), "c"));
        assertThat(e.fieldErrors().getFirst().code()).isEqualTo("OVERLAPPING_WINDOWS");
    }

    @Test
    void sameHoursOnDifferentDaysDoNotOverlap() {
        assertThat(WeeklyWindow.normalize(List.of(new WeeklyWindow(DayOfWeek.MONDAY, 480, 720),
                new WeeklyWindow(DayOfWeek.TUESDAY, 480, 720)), "c")).hasSize(2);
    }

    @Test
    void customAndOvernightWindowsMayOverlapAndAreRejected() {
        // Daily 20:00–06:00 adds Tuesday 00:00–06:00; a custom Tuesday 05:00–07:00 overlaps it.
        List<WeeklyWindow> windows = new java.util.ArrayList<>(
                WeeklyWindow.daily(Set.of(DayOfWeek.MONDAY), 1200, 360, "s"));
        windows.add(new WeeklyWindow(DayOfWeek.TUESDAY, 300, 420));
        assertThat(fieldCode(() -> WeeklyWindow.normalize(windows, "c"))).isEqualTo("OVERLAPPING_WINDOWS");
    }

    @ParameterizedTest(name = "{0}–{1} is not a window")
    @CsvSource({"720, 720", "720, 600", "-30, 60", "1410, 1470"})
    void rejectsEmptyOrReversedWindows(int start, int end) {
        assertThat(fieldCode(() -> WeeklyWindow.normalize(List.of(new WeeklyWindow(DayOfWeek.MONDAY, start, end)),
                "c"))).isEqualTo("INVALID_WINDOW");
    }

    static String fieldCode(Runnable action) {
        ApiException e = catchThrowableOfType(ApiException.class, action::run);
        assertThat(e).as("expected a validation error").isNotNull();
        return e.fieldErrors().getFirst().code();
    }
}
