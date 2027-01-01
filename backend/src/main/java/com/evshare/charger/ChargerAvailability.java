package com.evshare.charger;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.zone.ZoneOffsetTransition;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * A listing's availability at one moment, as pure logic without database access: weekly
 * windows in the listing's time zone, booking rules, blocks, the temporary closure and the
 * occupied (booked) intervals. Checks a requested interval (BR-AVL-03) and lists the open
 * intervals of a local date for the calendar.
 *
 * <p>Time zones: requests and stored data are UTC instants; windows are wall-clock times in
 * {@link #zone}. Durations are real elapsed minutes. Across a DST change (BR-AVL-06) a local
 * time that does not exist (spring forward) is never inside a window, and a repeated local hour
 * (fall back) is covered by the windows of its wall-clock time, but a booking may only start at
 * its first occurrence.
 *
 * @param zone      the listing's time zone
 * @param windows   normalized weekly windows (disjoint per day)
 * @param rules     effective booking rules
 * @param blocks    blocked periods
 * @param closure   temporary closure, or {@code null}; an open-ended closure has {@code end = null}
 * @param occupied  intervals of bookings that still hold the charger
 */
record ChargerAvailability(ZoneId zone, List<WeeklyWindow> windows, BookingRules rules, List<Block> blocks,
                           Interval closure, List<Interval> occupied) {

    static final Duration SLOT = Duration.ofMinutes(WeeklyWindow.SLOT_MINUTES);

    /** {@code [start, end)}; {@code end == null} means open-ended. */
    record Interval(Instant start, Instant end) {
        boolean overlaps(Instant from, Instant to) {
            return start.isBefore(to) && (end == null || end.isAfter(from));
        }
    }

    record Block(long id, BlockType type, Instant start, Instant end, String reason) {
    }

    enum Violation {
        CHARGER_NOT_AVAILABLE,
        INVALID_TIME_STEP,
        INVALID_DURATION,
        LEAD_TIME_TOO_SHORT,
        BEYOND_BOOKING_HORIZON,
        OUTSIDE_AVAILABILITY,
        TEMPORARILY_CLOSED,
        SLOT_BLOCKED,
        SLOT_UNAVAILABLE
    }

    record Problem(Violation code, String message) {
    }

    /** A bookable start and the longest booking that fits from there. */
    record Slot(Instant start, int maxDurationMinutes) {
    }

    /**
     * Every rule {@code [start, end)} breaks, in a fixed order (empty = bookable as far as the
     * schedule goes). Does not check the listing status; the caller adds that.
     *
     * @throws IllegalArgumentException if {@code end} is not after {@code start}
     */
    List<Problem> check(Instant start, Instant end, Instant now) {
        if (!end.isAfter(start)) {
            throw new IllegalArgumentException("end must be after start");
        }
        List<Problem> problems = new ArrayList<>();
        boolean onGrid = onGrid(start) && onGrid(end);
        if (!onGrid) {
            problems.add(new Problem(Violation.INVALID_TIME_STEP,
                    "Start and end must be on the hour or half hour in the charger's time zone (" + zone + ")."));
        }
        long minutes = Duration.between(start, end).toMinutes();
        if (minutes < rules.minDurationMinutes() || minutes > rules.maxDurationMinutes()) {
            problems.add(new Problem(Violation.INVALID_DURATION, "Bookings must be between "
                    + rules.minDurationMinutes() + " and " + rules.maxDurationMinutes() + " minutes long; this is "
                    + minutes + "."));
        }
        Instant earliest = now.plus(Duration.ofMinutes(rules.minNoticeMinutes()));
        if (start.isBefore(earliest)) {
            problems.add(new Problem(Violation.LEAD_TIME_TOO_SHORT, "Bookings must start at least "
                    + rules.minNoticeMinutes() + " minutes from now."));
        }
        if (start.isAfter(now.plus(Duration.ofDays(rules.advanceBookingDays())))) {
            problems.add(new Problem(Violation.BEYOND_BOOKING_HORIZON, "Bookings can be made at most "
                    + rules.advanceBookingDays() + " days in advance."));
        }
        if (onGrid) {
            String outside = outsideWindows(start, end);
            if (outside != null) {
                problems.add(new Problem(Violation.OUTSIDE_AVAILABILITY, outside));
            }
        }
        if (closure != null && closure.overlaps(start, end)) {
            problems.add(new Problem(Violation.TEMPORARILY_CLOSED, "The charger is temporarily closed"
                    + (closure.end() == null ? "." : " until " + local(closure.end()) + ".")));
        }
        blocks.stream().filter(b -> new Interval(b.start(), b.end()).overlaps(start, end)).findFirst()
                .ifPresent(b -> problems.add(new Problem(Violation.SLOT_BLOCKED, (b.type() == BlockType.HOLIDAY
                        ? "The charger is closed for a holiday" : "The host has blocked this time")
                        + " (" + local(b.start()) + " – " + local(b.end()) + ").")));
        if (occupied.stream().anyMatch(i -> i.overlaps(start, end))) {
            problems.add(new Problem(Violation.SLOT_UNAVAILABLE, "This time is already booked."));
        }
        return problems;
    }

    /** True when every minute of {@code [start, end)} lies inside the weekly windows. */
    boolean coveredByWindows(Instant start, Instant end) {
        return outsideWindows(start, end) == null;
    }

    /**
     * Open intervals of one local date: the date's windows minus blocks and the closure (not
     * bookings, notice or advance window). Adjacent pieces are merged.
     */
    List<Interval> openIntervals(LocalDate date) {
        List<Interval> open = new ArrayList<>();
        for (WeeklyWindow w : windows) {
            if (w.day() != date.getDayOfWeek()) {
                continue;
            }
            Instant from = at(date, w.startMinute());
            Instant to = at(date, w.endMinute());
            if (from.isBefore(to)) {
                open.add(new Interval(from, to));
            }
        }
        List<Interval> closed = new ArrayList<>();
        blocks.forEach(b -> closed.add(new Interval(b.start(), b.end())));
        if (closure != null) {
            closed.add(closure);
        }
        return merge(subtract(open, closed));
    }

    /**
     * Bookable starts on one local date, every 30 minutes: inside the free time (open intervals
     * minus bookings, continuing into the next date), with room for the shortest booking, after
     * the minimum notice and within the advance window. Every returned start passes {@link #check}
     * for each allowed duration up to {@link Slot#maxDurationMinutes()}.
     */
    List<Slot> slots(LocalDate date, Instant now) {
        List<Interval> open = new ArrayList<>(openIntervals(date));
        open.addAll(openIntervals(date.plusDays(1)));
        List<Interval> free = subtract(merge(open), occupied);
        Instant earliest = now.plus(Duration.ofMinutes(rules.minNoticeMinutes()));
        Instant latest = now.plus(Duration.ofDays(rules.advanceBookingDays()));
        List<Slot> slots = new ArrayList<>();
        for (int minute = 0; minute < WeeklyWindow.DAY_MINUTES; minute += WeeklyWindow.SLOT_MINUTES) {
            LocalDateTime local = date.atTime(LocalTime.ofSecondOfDay(minute * 60L));
            Instant start = local.atZone(zone).toInstant();
            if (!start.atZone(zone).toLocalDateTime().equals(local)) {
                continue; // skipped by a daylight saving change
            }
            if (start.isBefore(earliest) || start.isAfter(latest)) {
                continue;
            }
            for (Interval f : free) {
                if (start.isBefore(f.start()) || !start.isBefore(f.end())) {
                    continue;
                }
                long room = Math.min(Duration.between(start, f.end()).toMinutes(), rules.maxDurationMinutes());
                int longest = (int) (room - room % WeeklyWindow.SLOT_MINUTES);
                if (longest >= rules.minDurationMinutes()) {
                    slots.add(new Slot(start, longest));
                }
            }
        }
        return slots;
    }

    private static List<Interval> subtract(List<Interval> open, List<Interval> closed) {
        for (Interval c : closed) {
            List<Interval> next = new ArrayList<>();
            for (Interval o : open) {
                if (!c.overlaps(o.start(), o.end())) {
                    next.add(o);
                    continue;
                }
                if (o.start().isBefore(c.start())) {
                    next.add(new Interval(o.start(), c.start()));
                }
                if (c.end() != null && c.end().isBefore(o.end())) {
                    next.add(new Interval(c.end(), o.end()));
                }
            }
            open = next;
        }
        return open;
    }

    /** Sorts and joins intervals that touch. */
    private static List<Interval> merge(List<Interval> intervals) {
        List<Interval> open = new ArrayList<>(intervals);
        open.sort(Comparator.comparing(Interval::start));
        List<Interval> merged = new ArrayList<>();
        for (Interval o : open) {
            Interval last = merged.isEmpty() ? null : merged.getLast();
            if (last != null && !o.start().isAfter(last.end())) {
                merged.set(merged.size() - 1, new Interval(last.start(), o.end().isAfter(last.end()) ? o.end()
                        : last.end()));
            } else {
                merged.add(o);
            }
        }
        return merged;
    }

    // ------------------------------------------------------------ internals

    /** Null when covered, otherwise the reason. Assumes start and end are on the local grid. */
    private String outsideWindows(Instant start, Instant end) {
        if (windows.isEmpty()) {
            return "The host has not set weekly availability for this charger.";
        }
        ZonedDateTime zonedStart = start.atZone(zone);
        if (!zonedStart.withEarlierOffsetAtOverlap().toInstant().equals(start)) {
            return "A repeated local hour (daylight saving change) can only be booked from its first occurrence.";
        }
        for (Instant t = start; t.isBefore(end); t = t.plus(SLOT)) {
            LocalDateTime local = t.atZone(zone).toLocalDateTime();
            int minute = local.getHour() * 60 + local.getMinute();
            if (!inWindow(local.getDayOfWeek(), minute, minute + WeeklyWindow.SLOT_MINUTES)) {
                return "The charger is not available at " + local.toLocalDate() + " "
                        + WeeklyWindow.format(minute) + " (" + zone + ").";
            }
        }
        return null;
    }

    private boolean inWindow(DayOfWeek day, int from, int to) {
        for (WeeklyWindow w : windows) {
            if (w.day() == day && w.contains(from, to)) {
                return true;
            }
        }
        return false;
    }

    private boolean onGrid(Instant instant) {
        LocalTime time = instant.atZone(zone).toLocalTime();
        return time.getSecond() == 0 && time.getNano() == 0 && time.getMinute() % WeeklyWindow.SLOT_MINUTES == 0;
    }

    /**
     * Local {@code date} plus {@code minute} as an instant. A time inside a DST gap becomes the
     * end of the gap; a repeated time uses its first occurrence.
     */
    private Instant at(LocalDate date, int minute) {
        if (minute >= WeeklyWindow.DAY_MINUTES) {
            return date.plusDays(1).atStartOfDay(zone).toInstant();
        }
        LocalDateTime local = date.atTime(LocalTime.ofSecondOfDay(minute * 60L));
        ZoneOffsetTransition transition = zone.getRules().getTransition(local);
        if (transition != null && transition.isGap()) {
            return transition.getInstant();
        }
        return ZonedDateTime.of(local, zone).toInstant();
    }

    private String local(Instant instant) {
        return instant.atZone(zone).toLocalDateTime().toString().replace('T', ' ');
    }
}
