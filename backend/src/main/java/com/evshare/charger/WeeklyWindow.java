package com.evshare.charger;

import com.evshare.common.error.ApiException;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A weekly availability window in the listing's local time: {@code [startMinute, endMinute)}
 * minutes after local midnight on {@code day}, on the 30-minute grid (BR-AVL-01); {@code 1440}
 * is 24:00. Also holds the rules for turning host input into stored windows (BR-AVL-02).
 */
record WeeklyWindow(DayOfWeek day, int startMinute, int endMinute) {

    static final int SLOT_MINUTES = 30;
    static final int DAY_MINUTES = 1440;
    private static final Pattern TIME = Pattern.compile("([01]\\d|2[0-3]):([0-5]\\d)|24:00");
    static final Comparator<WeeklyWindow> ORDER =
            Comparator.comparing(WeeklyWindow::day).thenComparingInt(WeeklyWindow::startMinute);

    String start() {
        return format(startMinute);
    }

    String end() {
        return format(endMinute);
    }

    boolean contains(int fromMinute, int toMinute) {
        return startMinute <= fromMinute && toMinute <= endMinute;
    }

    /** {@code HH:mm} → minutes after midnight; {@code 24:00} → 1440. Must be on the 30-minute grid. */
    static int parse(String value, String field) {
        Matcher m = value == null ? null : TIME.matcher(value.trim());
        if (m == null || !m.matches()) {
            throw ApiException.invalidField(field, "INVALID_TIME", "Use HH:mm (00:00–23:59, or 24:00 as an end time).");
        }
        int minutes = m.group(1) == null ? DAY_MINUTES
                : Integer.parseInt(m.group(1)) * 60 + Integer.parseInt(m.group(2));
        if (minutes % SLOT_MINUTES != 0) {
            throw ApiException.invalidField(field, "INVALID_TIME_STEP", "Times must be on the hour or half hour.");
        }
        return minutes;
    }

    static String format(int minutes) {
        return String.format("%02d:%02d", minutes / 60, minutes % 60);
    }

    /**
     * The simple weekly schedule: the same daily hours on every operating day. An end before
     * the start runs overnight into the next day (e.g. 20:00–06:00 is 20:00–24:00 plus 00:00–06:00
     * of the following day); 00:00 as an end means midnight.
     */
    static List<WeeklyWindow> daily(Set<DayOfWeek> days, int start, int end, String field) {
        if (start == end && start != 0) {
            throw ApiException.invalidField(field, "EMPTY_WINDOW", "Daily start and end time must differ.");
        }
        int effectiveEnd = end == 0 ? DAY_MINUTES : end;
        if (start == DAY_MINUTES) {
            throw ApiException.invalidField(field, "INVALID_TIME", "24:00 can only be an end time.");
        }
        List<WeeklyWindow> windows = new ArrayList<>();
        for (DayOfWeek day : EnumSet.copyOf(days)) {
            if (effectiveEnd > start) {
                windows.add(new WeeklyWindow(day, start, effectiveEnd));
            } else {
                windows.add(new WeeklyWindow(day, start, DAY_MINUTES));
                windows.add(new WeeklyWindow(day.plus(1), 0, effectiveEnd));
            }
        }
        return windows;
    }

    /**
     * Sorts windows, rejects overlaps on the same day and merges windows that touch
     * (08:00–12:00 + 12:00–14:00 → 08:00–14:00), so each day is a list of disjoint windows.
     */
    static List<WeeklyWindow> normalize(List<WeeklyWindow> windows, String field) {
        List<WeeklyWindow> sorted = new ArrayList<>(windows);
        sorted.sort(ORDER);
        List<WeeklyWindow> result = new ArrayList<>();
        for (WeeklyWindow w : sorted) {
            if (w.startMinute < 0 || w.endMinute > DAY_MINUTES || w.startMinute >= w.endMinute) {
                throw ApiException.invalidField(field, "INVALID_WINDOW", "A window must end after it starts ("
                        + w.day + " " + w.start() + "–" + w.end() + ").");
            }
            WeeklyWindow last = result.isEmpty() ? null : result.getLast();
            if (last != null && last.day == w.day && w.startMinute < last.endMinute) {
                throw ApiException.invalidField(field, "OVERLAPPING_WINDOWS", "Windows on " + w.day + " overlap ("
                        + last.start() + "–" + last.end() + " and " + w.start() + "–" + w.end() + ").");
            }
            if (last != null && last.day == w.day && w.startMinute == last.endMinute) {
                result.set(result.size() - 1, new WeeklyWindow(w.day, last.startMinute, w.endMinute));
            } else {
                result.add(w);
            }
        }
        return result;
    }
}
