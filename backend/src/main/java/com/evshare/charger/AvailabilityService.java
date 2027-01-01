package com.evshare.charger;

import com.evshare.common.audit.AuditLogService;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.host.HostDirectory;
import com.evshare.host.HostDirectory.HostInfo;
import com.evshare.host.HostStatus;
import com.evshare.security.CurrentUser;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Availability management of charger listings (FR-AVL-*, BR-AVL-*): weekly windows in the
 * listing's time zone, per-listing booking rules, blocked dates and holidays, a temporary
 * closure, a calendar of open hours and the check of a requested interval.
 *
 * <p>Who may change what: the weekly schedule, booking rules and time zone follow the listing
 * edit rules (VERIFIED host, editable status) and are a non-material change, so an approved
 * listing stays approved. Blocks and the closure only take time away, so a host may add them in
 * any status except ARCHIVED, also while their host profile is suspended. Admins may read and
 * replace availability (audited). Every change locks the charger row first, the same lock the
 * booking module takes, so a block can never slip in next to a new booking (BR-AVL-05).
 */
@Service
class AvailabilityService {

    static final int MAX_ACTIVE_BLOCKS = 100;
    static final int MAX_BLOCK_DAYS = 366;
    static final int MAX_CALENDAR_DAYS = 31;
    static final int NEXT_START_DAYS = 7;
    /** Listings loaded per round by {@link #forEachListing}. */
    private static final int FILTER_BATCH = 500;
    private static final Instant FAR_FUTURE = Instant.parse("9999-01-01T00:00:00Z");

    private final ChargerRepository chargers;
    private final AvailabilityRuleRepository rules;
    private final BlockedPeriodRepository blocks;
    private final PlatformBookingSettings settings;
    private final HostDirectory hosts;
    private final AuditLogService audit;
    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;

    AvailabilityService(ChargerRepository chargers, AvailabilityRuleRepository rules, BlockedPeriodRepository blocks,
                        PlatformBookingSettings settings, HostDirectory hosts, AuditLogService audit,
                        NamedParameterJdbcTemplate jdbc, Clock clock) {
        this.chargers = chargers;
        this.rules = rules;
        this.blocks = blocks;
        this.settings = settings;
        this.hosts = hosts;
        this.audit = audit;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    // ------------------------------------------------------------ host

    @Transactional(readOnly = true)
    AvailabilityResponse get(CurrentUser caller, long chargerId) {
        return view(hostCharger(caller, chargerId, false));
    }

    /** First-time setup; {@code 409 AVAILABILITY_ALREADY_SET} once windows exist (use {@link #replace}). */
    @Transactional
    AvailabilityResponse create(CurrentUser caller, long chargerId, AvailabilityRequest request) {
        Charger charger = scheduleEditable(caller, chargerId);
        if (rules.existsByChargerId(charger.getId())) {
            throw new ApiException(ErrorCode.AVAILABILITY_ALREADY_SET);
        }
        apply(charger, request);
        return view(charger);
    }

    @Transactional
    AvailabilityResponse replace(CurrentUser caller, long chargerId, AvailabilityRequest request) {
        Charger charger = scheduleEditable(caller, chargerId);
        apply(charger, request);
        return view(charger);
    }

    @Transactional
    AvailabilityResponse.Block addBlock(CurrentUser caller, long chargerId, BlockRequest request) {
        Charger charger = notArchived(hostCharger(caller, chargerId, true));
        ZoneId zone = zoneOf(charger);
        Instant now = now();
        Instant start;
        Instant end;
        LocalDate startDate = request.startDate();
        LocalDate endDate = request.endDate();
        if (startDate != null || endDate != null) {
            if (request.startAt() != null || request.endAt() != null) {
                throw ApiException.invalidField("startAt", "DATES_OR_TIMES",
                        "Send either startDate/endDate (whole days) or startAt/endAt (a time range), not both.");
            }
            if (startDate == null) {
                throw ApiException.invalidField("startDate", "REQUIRED", "startDate is required.");
            }
            endDate = endDate == null ? startDate : endDate;
            if (endDate.isBefore(startDate)) {
                throw ApiException.invalidField("endDate", "INVALID_INTERVAL", "endDate must not be before startDate.");
            }
            start = startDate.atStartOfDay(zone).toInstant();
            end = endDate.plusDays(1).atStartOfDay(zone).toInstant();
        } else {
            if (request.startAt() == null || request.endAt() == null) {
                throw ApiException.invalidField("startDate", "REQUIRED",
                        "Send startDate (whole days) or startAt and endAt (a time range).");
            }
            start = parseTime(request.startAt(), zone, "startAt");
            end = parseTime(request.endAt(), zone, "endAt");
            if (!end.isAfter(start)) {
                throw ApiException.invalidField("endAt", "INVALID_INTERVAL", "endAt must be after startAt.");
            }
            if (!onGrid(start, zone) || !onGrid(end, zone)) {
                throw ApiException.invalidField("startAt", "INVALID_TIME_STEP",
                        "Blocked times must be on the hour or half hour in the listing's time zone.");
            }
        }
        if (Duration.between(start, end).compareTo(Duration.ofDays(MAX_BLOCK_DAYS + 1)) > 0) {
            throw ApiException.invalidField(startDate != null ? "endDate" : "endAt", "BLOCK_TOO_LONG",
                    "A block can cover at most " + MAX_BLOCK_DAYS + " days.");
        }
        if (!end.isAfter(now)) {
            throw ApiException.invalidField(startDate != null ? "endDate" : "endAt", "BLOCK_IN_PAST",
                    "This period has already ended.");
        }
        if (blocks.countByChargerIdAndEndAtAfter(charger.getId(), now) >= MAX_ACTIVE_BLOCKS) {
            throw new ApiException(ErrorCode.AVAILABILITY_BLOCK_LIMIT_REACHED,
                    ErrorCode.AVAILABILITY_BLOCK_LIMIT_REACHED.defaultMessage(), Map.of("maxBlocks", MAX_ACTIVE_BLOCKS));
        }
        requireNoBookings(charger, start, end, now);
        BlockedPeriod block = blocks.saveAndFlush(new BlockedPeriod(charger.getId(), request.type(), start, end,
                startDate, endDate, clean(request.reason()), caller.id()));
        return block(block, zone);
    }

    @Transactional
    void removeBlock(CurrentUser caller, long chargerId, long blockId) {
        Charger charger = notArchived(hostCharger(caller, chargerId, true));
        BlockedPeriod block = blocks.findByIdAndChargerId(blockId, charger.getId())
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "Blocked period not found."));
        blocks.delete(block);
    }

    /** Temporary closure: no bookings from {@code from} (default now) until {@code until} or reopening. */
    @Transactional
    AvailabilityResponse close(CurrentUser caller, long chargerId, ClosureRequest request) {
        Charger charger = notArchived(hostCharger(caller, chargerId, true));
        ZoneId zone = zoneOf(charger);
        Instant now = now();
        Instant from = request.from() == null ? now : parseTime(request.from(), zone, "from");
        if (from.isBefore(now)) {
            from = now;
        }
        Instant until = request.until() == null ? null : parseTime(request.until(), zone, "until");
        if (until != null && !until.isAfter(from)) {
            throw ApiException.invalidField("until", "INVALID_INTERVAL", "until must be in the future and after from.");
        }
        requireNoBookings(charger, from, until == null ? FAR_FUTURE : until, now);
        charger.close(from, until, clean(request.reason()));
        chargers.flush();
        return view(charger);
    }

    @Transactional
    AvailabilityResponse reopen(CurrentUser caller, long chargerId) {
        Charger charger = notArchived(hostCharger(caller, chargerId, true));
        charger.reopen();
        chargers.flush();
        return view(charger);
    }

    @Transactional(readOnly = true)
    AvailabilityCalendarResponse calendar(CurrentUser caller, long chargerId, LocalDate from, int days) {
        return calendar(hostCharger(caller, chargerId, false), from, days);
    }

    @Transactional(readOnly = true)
    IntervalCheckResponse check(CurrentUser caller, long chargerId, IntervalCheckRequest request) {
        return check(hostCharger(caller, chargerId, false), request);
    }

    // ------------------------------------------------------------ admin

    @Transactional(readOnly = true)
    AvailabilityResponse getForAdmin(long chargerId) {
        return view(load(chargerId, false));
    }

    @Transactional
    AvailabilityResponse replaceByAdmin(CurrentUser admin, long chargerId, AvailabilityRequest request,
                                        String ipAddress) {
        Charger charger = requireEditable(load(chargerId, true));
        apply(charger, request);
        audit.record(admin.id(), "CHARGER_AVAILABILITY_UPDATED", "CHARGER", charger.getId(), null, ipAddress);
        return view(charger);
    }

    @Transactional(readOnly = true)
    AvailabilityCalendarResponse calendarForAdmin(long chargerId, LocalDate from, int days) {
        return calendar(load(chargerId, false), from, days);
    }

    @Transactional(readOnly = true)
    IntervalCheckResponse checkForAdmin(long chargerId, IntervalCheckRequest request) {
        return check(load(chargerId, false), request);
    }

    // ------------------------------------------------------------ any signed-in user

    /** Checks an interval on a bookable listing; anything else is {@code 404} (BR-CHG-07). */
    @Transactional(readOnly = true)
    IntervalCheckResponse checkPublic(long chargerId, IntervalCheckRequest request) {
        if (!chargers.isDiscoverable(chargerId)) {
            throw ChargerListingService.notFound();
        }
        return check(load(chargerId, false), request);
    }

    // ------------------------------------------------------------ public discovery

    /**
     * Bookable start times of a discoverable listing per local date (FR-DET-03): bookings, blocks,
     * the closure, notice and advance window are applied, but no reasons or booking details are
     * shown. Anything not discoverable is {@code 404}.
     */
    @Transactional(readOnly = true)
    PublicAvailabilityResponse publicSlots(long chargerId, LocalDate from, int days) {
        if (!chargers.isDiscoverable(chargerId)) {
            throw ChargerListingService.notFound();
        }
        Charger charger = load(chargerId, false);
        ZoneId zone = zoneOf(charger);
        LocalDate first = from == null ? LocalDate.now(clock.withZone(zone)) : requireNearDate(from, "from");
        Instant now = clock.instant();
        // Slots of the last date may run into the following day.
        ChargerAvailability availability = availability(charger, first.atStartOfDay(zone).toInstant(),
                first.plusDays(days + 1L).atStartOfDay(zone).toInstant(), true);
        List<PublicAvailabilityResponse.Day> result = new ArrayList<>();
        for (LocalDate date = first; date.isBefore(first.plusDays(days)); date = date.plusDays(1)) {
            result.add(new PublicAvailabilityResponse.Day(date, date.getDayOfWeek(),
                    availability.slots(date, now).stream().map(s -> new PublicAvailabilityResponse.Slot(s.start(),
                            local(s.start(), zone), s.maxDurationMinutes())).toList()));
        }
        return new PublicAvailabilityResponse(charger.getId(), zone.getId(), availability.rules(), result);
    }

    /**
     * Search filter: the given listings (order kept) that can be booked on {@code date}, in each
     * listing's own time zone. With {@code time} the booking must start then, otherwise any start
     * on the date counts. Without {@code durationMinutes} the listing's shortest booking is used.
     */
    @Transactional(readOnly = true)
    List<Long> filterBookable(List<Long> chargerIds, LocalDate date, LocalTime time, Integer durationMinutes) {
        BookingRules platform = settings.platform();
        Instant now = clock.instant();
        // Wide enough for the date and the day after it in every time zone.
        Instant from = date.minusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant to = date.plusDays(3).atStartOfDay(ZoneOffset.UTC).toInstant();
        List<Long> bookable = new ArrayList<>();
        forEachListing(chargerIds, from, to, platform, (id, availability) -> {
            if (isBookable(availability, date, time, durationMinutes, now)) {
                bookable.add(id);
            }
        });
        return bookable;
    }

    /**
     * First bookable start of each listing in the next {@link #NEXT_START_DAYS} local dates, today
     * included. Listings without one are missing from the map.
     */
    @Transactional(readOnly = true)
    Map<Long, PublicChargerSummary.NextAvailable> nextStarts(List<Long> chargerIds) {
        Instant now = clock.instant();
        Map<Long, PublicChargerSummary.NextAvailable> result = new HashMap<>();
        // Slots of the last date may run into the following day, in every time zone.
        forEachListing(chargerIds, now.minus(Duration.ofDays(1)), now.plus(Duration.ofDays(NEXT_START_DAYS + 2L)),
                settings.platform(), (id, availability) -> {
                    LocalDate today = LocalDate.ofInstant(now, availability.zone());
                    today.datesUntil(today.plusDays(NEXT_START_DAYS))
                            .flatMap(date -> availability.slots(date, now).stream()).findFirst()
                            .ifPresent(slot -> result.put(id, new PublicChargerSummary.NextAvailable(slot.start(),
                                    local(slot.start(), availability.zone()), availability.zone().getId())));
                });
        return result;
    }

    /** Loads schedules, blocks and bookings in {@code [from, to)} for many listings in few queries. */
    private void forEachListing(List<Long> chargerIds, Instant from, Instant to, BookingRules platform,
                                BiConsumer<Long, ChargerAvailability> action) {
        for (int i = 0; i < chargerIds.size(); i += FILTER_BATCH) {
            List<Long> ids = chargerIds.subList(i, Math.min(i + FILTER_BATCH, chargerIds.size()));
            Map<Long, Charger> listings = chargers.findAllById(ids).stream()
                    .collect(Collectors.toMap(Charger::getId, Function.identity()));
            Map<Long, List<WeeklyWindow>> windows = rules.findByChargerIdIn(ids).stream().collect(Collectors.groupingBy(
                    AvailabilityRule::getChargerId, Collectors.mapping(AvailabilityRule::toWindow, Collectors.toList())));
            Map<Long, List<ChargerAvailability.Block>> blocked = blocks.findOverlappingIn(ids, from, to).stream()
                    .collect(Collectors.groupingBy(BlockedPeriod::getChargerId,
                            Collectors.mapping(AvailabilityService::scheduleBlock, Collectors.toList())));
            Map<Long, List<ChargerAvailability.Interval>> booked = occupied(ids, from, to);
            for (Long id : ids) {
                Charger c = listings.get(id);
                if (c == null) {
                    continue;
                }
                action.accept(id, new ChargerAvailability(zoneOf(c), windows.getOrDefault(id, List.of()),
                        PlatformBookingSettings.effective(platform, c), blocked.getOrDefault(id, List.of()),
                        closure(c), booked.getOrDefault(id, List.of())));
            }
        }
    }

    private static boolean isBookable(ChargerAvailability a, LocalDate date, LocalTime time, Integer durationMinutes,
                                      Instant now) {
        int duration = durationMinutes == null ? a.rules().minDurationMinutes() : durationMinutes;
        if (time == null) {
            return duration >= a.rules().minDurationMinutes()
                    && a.slots(date, now).stream().anyMatch(s -> s.maxDurationMinutes() >= duration);
        }
        LocalDateTime local = date.atTime(time);
        Instant start = local.atZone(a.zone()).toInstant();
        return local(start, a.zone()).equals(local)
                && a.check(start, start.plus(Duration.ofMinutes(duration)), now).isEmpty();
    }

    /** Keeps public date parameters inside a range that every later calculation can handle. */
    LocalDate requireNearDate(LocalDate date, String field) {
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        if (date.isBefore(today.minusDays(MAX_BLOCK_DAYS)) || date.isAfter(today.plusDays(MAX_BLOCK_DAYS))) {
            throw ApiException.invalidField(field, "INVALID_RANGE", "The date must be within a year of today.");
        }
        return date;
    }

    // ------------------------------------------------------------ bookings

    /** Every schedule rule the interval breaks; the booking module calls this under the charger lock. */
    List<ChargerAvailability.Problem> problems(Charger charger, Instant start, Instant end) {
        return availability(charger, start, end, true).check(start, end, clock.instant());
    }

    // ------------------------------------------------------------ shared with listing submission

    boolean hasWeeklyWindows(long chargerId) {
        return rules.existsByChargerId(chargerId);
    }

    // ------------------------------------------------------------ internals

    private void apply(Charger charger, AvailabilityRequest r) {
        ZoneId current = zoneOf(charger);
        ZoneId zone = r.timeZone() == null ? current : parseZone(r.timeZone());
        List<WeeklyWindow> windows = new ArrayList<>();
        if (r.weeklySchedule() != null) {
            AvailabilityRequest.DailySchedule s = r.weeklySchedule();
            windows.addAll(WeeklyWindow.daily(s.operatingDays(),
                    WeeklyWindow.parse(s.dailyStart(), "weeklySchedule.dailyStart"),
                    WeeklyWindow.parse(s.dailyEnd(), "weeklySchedule.dailyEnd"), "weeklySchedule"));
        }
        if (r.customWindows() != null) {
            for (int i = 0; i < r.customWindows().size(); i++) {
                AvailabilityRequest.Window w = r.customWindows().get(i);
                String field = "customWindows[" + i + "]";
                windows.add(new WeeklyWindow(w.dayOfWeek(), WeeklyWindow.parse(w.start(), field + ".start"),
                        WeeklyWindow.parse(w.end(), field + ".end")));
            }
        }
        if (windows.isEmpty()) {
            throw ApiException.invalidField("weeklySchedule", "NO_AVAILABILITY_WINDOWS",
                    "Add a weekly schedule or at least one custom window.");
        }
        List<WeeklyWindow> normalized = WeeklyWindow.normalize(windows, "customWindows");
        validateRules(r, settings.platform());

        rules.deleteByChargerId(charger.getId());
        rules.saveAll(normalized.stream().map(w -> new AvailabilityRule(charger.getId(), w)).toList());
        rules.flush();
        charger.setBookingRules(r.minBookingMinutes(), r.maxBookingMinutes(), r.advanceBookingDays(),
                r.minNoticeMinutes());
        if (!zone.equals(current)) {
            charger.setTimeZone(zone.getId());
            // Whole-day blocks mean local dates: move the ones that have not ended to the new zone.
            for (BlockedPeriod b : blocks.findByChargerIdAndEndAtAfterOrderByStartAtAscIdAsc(charger.getId(), now())) {
                if (b.isWholeDays()) {
                    b.moveTo(b.getStartDate().atStartOfDay(zone).toInstant(),
                            b.getEndDate().plusDays(1).atStartOfDay(zone).toInstant());
                }
            }
        }
        chargers.flush();
    }

    /** A listing may only narrow the platform limits (BR-AVL-03, BR-BOOK-02). */
    static void validateRules(AvailabilityRequest r, BookingRules p) {
        Integer min = r.minBookingMinutes();
        Integer max = r.maxBookingMinutes();
        if (min != null && (min % WeeklyWindow.SLOT_MINUTES != 0 || min < p.minDurationMinutes()
                || min > p.maxDurationMinutes())) {
            throw ApiException.invalidField("minBookingMinutes", "INVALID_BOOKING_RULE", "Must be a multiple of 30 between "
                    + p.minDurationMinutes() + " and " + p.maxDurationMinutes() + ".");
        }
        int lowest = min == null ? p.minDurationMinutes() : min;
        if (max != null && (max % WeeklyWindow.SLOT_MINUTES != 0 || max < lowest || max > p.maxDurationMinutes())) {
            throw ApiException.invalidField("maxBookingMinutes", "INVALID_BOOKING_RULE", "Must be a multiple of 30 between "
                    + lowest + " and " + p.maxDurationMinutes() + ".");
        }
        if (r.advanceBookingDays() != null && r.advanceBookingDays() > p.advanceBookingDays()) {
            throw ApiException.invalidField("advanceBookingDays", "INVALID_BOOKING_RULE", "Must be between 1 and "
                    + p.advanceBookingDays() + ".");
        }
        Integer notice = r.minNoticeMinutes();
        int days = r.advanceBookingDays() == null ? p.advanceBookingDays() : r.advanceBookingDays();
        if (notice != null && (notice % WeeklyWindow.SLOT_MINUTES != 0 || notice < p.minNoticeMinutes()
                || notice >= days * 1440)) {
            throw ApiException.invalidField("minNoticeMinutes", "INVALID_BOOKING_RULE", "Must be a multiple of 30, at least "
                    + p.minNoticeMinutes() + " and shorter than the advance booking window.");
        }
    }

    private AvailabilityCalendarResponse calendar(Charger charger, LocalDate from, int days) {
        if (days < 1 || days > MAX_CALENDAR_DAYS) {
            throw ApiException.invalidField("days", "INVALID_RANGE", "days must be between 1 and " + MAX_CALENDAR_DAYS + ".");
        }
        ZoneId zone = zoneOf(charger);
        LocalDate first = from == null ? LocalDate.now(clock.withZone(zone)) : from;
        Instant rangeStart = first.atStartOfDay(zone).toInstant();
        Instant rangeEnd = first.plusDays(days).atStartOfDay(zone).toInstant();
        ChargerAvailability availability = availability(charger, rangeStart, rangeEnd, false);
        List<AvailabilityCalendarResponse.Day> result = new ArrayList<>();
        for (LocalDate date = first; date.isBefore(first.plusDays(days)); date = date.plusDays(1)) {
            List<AvailabilityCalendarResponse.Open> open = availability.openIntervals(date).stream()
                    .map(i -> new AvailabilityCalendarResponse.Open(i.start(), i.end(), local(i.start(), zone),
                            local(i.end(), zone)))
                    .toList();
            result.add(new AvailabilityCalendarResponse.Day(date, date.getDayOfWeek(), open));
        }
        return new AvailabilityCalendarResponse(charger.getId(), zone.getId(), result);
    }

    private IntervalCheckResponse check(Charger charger, IntervalCheckRequest request) {
        ZoneId zone = zoneOf(charger);
        Instant start = parseTime(request.start(), zone, "start");
        Instant end = parseTime(request.end(), zone, "end");
        if (!end.isAfter(start)) {
            throw ApiException.invalidField("end", "INVALID_INTERVAL", "end must be after start.");
        }
        if (Duration.between(start, end).toDays() > MAX_BLOCK_DAYS) {
            throw ApiException.invalidField("end", "INVALID_INTERVAL", "The interval is too long.");
        }
        ChargerAvailability availability = availability(charger, start, end, true);
        List<IntervalCheckResponse.Violation> violations = new ArrayList<>();
        if (charger.getStatus() != ChargerStatus.PUBLISHED) {
            violations.add(new IntervalCheckResponse.Violation(ChargerAvailability.Violation.CHARGER_NOT_AVAILABLE.name(),
                    "The listing is " + charger.getStatus() + "; only published listings can be booked."));
        }
        availability.check(start, end, clock.instant()).forEach(p ->
                violations.add(new IntervalCheckResponse.Violation(p.code().name(), p.message())));
        return new IntervalCheckResponse(charger.getId(), violations.isEmpty(), zone.getId(), start, end,
                local(start, zone), local(end, zone), Duration.between(start, end).toMinutes(), violations,
                availability.rules());
    }

    /** Loads windows, rules, blocks and closure for {@code [from, to)}; bookings only if asked. */
    private ChargerAvailability availability(Charger charger, Instant from, Instant to, boolean withBookings) {
        List<WeeklyWindow> windows = rules.findByChargerId(charger.getId()).stream().map(AvailabilityRule::toWindow)
                .sorted(WeeklyWindow.ORDER).toList();
        List<ChargerAvailability.Block> blocked = blocks.findOverlapping(charger.getId(), from, to).stream()
                .map(AvailabilityService::scheduleBlock).toList();
        List<ChargerAvailability.Interval> occupied = withBookings ? occupied(charger.getId(), from, to) : List.of();
        return new ChargerAvailability(zoneOf(charger), windows, settings.effective(charger), blocked,
                closure(charger), occupied);
    }

    private AvailabilityResponse view(Charger c) {
        ZoneId zone = zoneOf(c);
        Instant now = clock.instant();
        List<WeeklyWindow> windows = rules.findByChargerId(c.getId()).stream().map(AvailabilityRule::toWindow)
                .sorted(WeeklyWindow.ORDER).toList();
        List<AvailabilityResponse.Block> upcoming = blocks.findByChargerIdAndEndAtAfterOrderByStartAtAscIdAsc(
                c.getId(), now).stream().map(b -> block(b, zone)).toList();
        ChargerAvailability.Interval closure = closure(c);
        AvailabilityResponse.Closure closureView = closure == null ? null : new AvailabilityResponse.Closure(
                closure.start(), closure.end(), local(closure.start(), zone),
                closure.end() == null ? null : local(closure.end(), zone), c.getClosureReason());
        ChargerAvailability schedule = new ChargerAvailability(zone, windows, settings.effective(c), List.of(), null,
                List.of());
        long outside = occupied(c.getId(), now, FAR_FUTURE).stream()
                .filter(b -> b.end().isAfter(now) && !schedule.coveredByWindows(b.start(), b.end())).count();
        return new AvailabilityResponse(c.getId(), zone.getId(), !windows.isEmpty(),
                windows.stream().map(w -> new AvailabilityResponse.Window(w.day(), w.start(), w.end())).toList(),
                new AvailabilityResponse.Rules(c.getMinBookingMinutes(), c.getMaxBookingMinutes(),
                        c.getAdvanceBookingDays(), c.getMinNoticeMinutes()),
                settings.effective(c), settings.platform(), closureView, upcoming, outside);
    }

    /** The closure if it has not ended; an expired closure is ignored. */
    private ChargerAvailability.Interval closure(Charger c) {
        if (c.getClosedFrom() == null || (c.getClosedUntil() != null && !c.getClosedUntil().isAfter(clock.instant()))) {
            return null;
        }
        return new ChargerAvailability.Interval(c.getClosedFrom(), c.getClosedUntil());
    }

    /**
     * Bookings that hold the charger during {@code [from, to)}: CONFIRMED, IN_PROGRESS, DISPUTED, or
     * PENDING_PAYMENT with an unexpired hold (architecture §7.3).
     */
    private List<ChargerAvailability.Interval> occupied(long chargerId, Instant from, Instant to) {
        return occupied(List.of(chargerId), from, to).getOrDefault(chargerId, List.of());
    }

    private Map<Long, List<ChargerAvailability.Interval>> occupied(List<Long> chargerIds, Instant from, Instant to) {
        Map<Long, List<ChargerAvailability.Interval>> result = new HashMap<>();
        jdbc.query("""
                SELECT b.charger_id, b.start_at, b.end_at FROM bookings b
                 WHERE b.charger_id IN (:ids) AND b.start_at < :to AND b.end_at > :from
                   AND (b.status IN ('CONFIRMED', 'IN_PROGRESS', 'DISPUTED')
                        OR (b.status = 'PENDING_PAYMENT' AND EXISTS (SELECT 1 FROM booking_holds h
                             WHERE h.booking_id = b.id AND h.released_at IS NULL AND h.expires_at > :now)))
                 ORDER BY b.start_at""",
                Map.of("ids", chargerIds, "to", LocalDateTime.ofInstant(to, ZoneOffset.UTC),
                        "from", LocalDateTime.ofInstant(from, ZoneOffset.UTC),
                        "now", LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC)),
                rs -> {
                    result.computeIfAbsent(rs.getLong(1), id -> new ArrayList<>()).add(new ChargerAvailability.Interval(
                            rs.getObject(2, LocalDateTime.class).toInstant(ZoneOffset.UTC),
                            rs.getObject(3, LocalDateTime.class).toInstant(ZoneOffset.UTC)));
                });
        return result;
    }

    private static ChargerAvailability.Block scheduleBlock(BlockedPeriod b) {
        return new ChargerAvailability.Block(b.getId(), b.getType(), b.getStartAt(), b.getEndAt(), b.getReason());
    }

    private void requireNoBookings(Charger charger, Instant from, Instant to, Instant now) {
        int count = occupied(charger.getId(), from, to).size();
        if (count > 0) {
            throw new ApiException(ErrorCode.BLOCK_OVERLAPS_BOOKING, ErrorCode.BLOCK_OVERLAPS_BOOKING.defaultMessage(),
                    Map.of("bookingCount", count));
        }
    }

    private static AvailabilityResponse.Block block(BlockedPeriod b, ZoneId zone) {
        return new AvailabilityResponse.Block(b.getId(), b.getType(), b.getStartAt(), b.getEndAt(),
                local(b.getStartAt(), zone), local(b.getEndAt(), zone), b.getStartDate(), b.getEndDate(),
                b.getReason(), b.getCreatedAt());
    }

    /** The caller's own listing (other hosts' listings are 404), optionally locked. */
    private Charger hostCharger(CurrentUser caller, long chargerId, boolean lock) {
        HostInfo host = hosts.findByUserId(caller.id()).orElseThrow(() -> new ApiException(ErrorCode.HOST_NOT_VERIFIED));
        return (lock ? chargers.lockById(chargerId) : chargers.findById(chargerId))
                .filter(c -> c.getHostProfileId() == host.hostProfileId())
                .orElseThrow(ChargerListingService::notFound);
    }

    /** Schedule changes follow the listing edit rules: VERIFIED host (row locked), editable listing. */
    private Charger scheduleEditable(CurrentUser caller, long chargerId) {
        caller.requireVerifiedEmail();
        HostInfo host = hosts.lockByUserId(caller.id()).orElseThrow(() -> new ApiException(ErrorCode.HOST_NOT_VERIFIED));
        if (host.status() == HostStatus.SUSPENDED) {
            throw new ApiException(ErrorCode.HOST_CAPABILITY_SUSPENDED);
        }
        if (host.status() != HostStatus.VERIFIED) {
            throw new ApiException(ErrorCode.HOST_NOT_VERIFIED);
        }
        return requireEditable(hostCharger(caller, chargerId, true));
    }

    private Charger load(long chargerId, boolean lock) {
        return (lock ? chargers.lockById(chargerId) : chargers.findById(chargerId))
                .orElseThrow(ChargerListingService::notFound);
    }

    private static Charger requireEditable(Charger charger) {
        if (!charger.getStatus().editable()) {
            throw new ApiException(ErrorCode.CHARGER_LISTING_LOCKED,
                    "Availability cannot be changed while the listing is " + charger.getStatus() + ".");
        }
        return charger;
    }

    private static Charger notArchived(Charger charger) {
        if (charger.getStatus() == ChargerStatus.ARCHIVED) {
            throw new ApiException(ErrorCode.CHARGER_LISTING_LOCKED, "This listing is archived.");
        }
        return charger;
    }

    /** IANA region id (e.g. {@code Asia/Kolkata}); fixed offsets such as {@code +05:30} are refused. */
    static ZoneId parseZone(String id) {
        String trimmed = id.trim();
        if (!ZoneId.getAvailableZoneIds().contains(trimmed)) {
            throw ApiException.invalidField("timeZone", "INVALID_TIME_ZONE",
                    "Use an IANA time zone such as Asia/Kolkata.");
        }
        return ZoneId.of(trimmed);
    }

    /**
     * An instant with {@code Z} or an offset, or a local date-time read in {@code zone}. A local
     * time inside a DST gap is refused; a repeated local time means its first occurrence.
     */
    static Instant parseTime(String value, ZoneId zone, String field) {
        String text = value.trim();
        try {
            return OffsetDateTime.parse(text).toInstant();
        } catch (DateTimeParseException notOffset) {
            try {
                LocalDateTime local = LocalDateTime.parse(text);
                ZonedDateTime zoned = ZonedDateTime.ofLocal(local, zone, null);
                if (!zoned.toLocalDateTime().equals(local)) {
                    throw ApiException.invalidField(field, "INVALID_DATE_TIME",
                            local + " does not exist in " + zone + " (daylight saving change).");
                }
                return zoned.toInstant();
            } catch (DateTimeParseException notLocal) {
                throw ApiException.invalidField(field, "INVALID_DATE_TIME",
                        "Use ISO-8601, e.g. 2026-12-10T08:00:00Z, 2026-12-10T13:30:00+05:30 or 2026-12-10T13:30.");
            }
        }
    }

    private static boolean onGrid(Instant instant, ZoneId zone) {
        var time = instant.atZone(zone).toLocalTime();
        return time.getSecond() == 0 && time.getNano() == 0 && time.getMinute() % WeeklyWindow.SLOT_MINUTES == 0;
    }

    private static ZoneId zoneOf(Charger charger) {
        return ZoneId.of(charger.getTimeZone());
    }

    private static LocalDateTime local(Instant instant, ZoneId zone) {
        return LocalDateTime.ofInstant(instant, zone);
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
