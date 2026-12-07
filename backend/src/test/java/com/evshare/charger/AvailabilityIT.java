package com.evshare.charger;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Availability management end to end against MySQL 8.4 (Testcontainers) with real tokens: rules
 * (create, replace, validation errors), blocked dates and holidays, temporary closure, calendar,
 * interval validation for hosts, admins and drivers, time zone changes, ownership and the
 * booking conflict rule (BR-AVL-05). Dates are computed from today in Asia/Kolkata so the test
 * stays inside the advance booking window. Skipped without Docker.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class AvailabilityIT {

    static final String PASSWORD = "Charge-2026";
    static final String ORIGIN = "http://localhost:5173";
    static final AtomicInteger SEQ = new AtomicInteger();
    static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @TempDir
    static Path storageDir;

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry registry) {
        registry.add("app.storage.dir", () -> storageDir.toString());
    }

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    final JsonMapper json = JsonMapper.builder().build();
    final HttpClient client = HttpClient.newHttpClient();

    /** Tuesday and Wednesday of next week (1–8 days ahead), always within a 14-day window. */
    final LocalDate tuesday = LocalDate.now(IST).with(TemporalAdjusters.next(DayOfWeek.TUESDAY));
    final LocalDate wednesday = tuesday.plusDays(1);

    @Test
    void hostConfiguresRulesBlocksClosureAndValidatesIntervals() throws Exception {
        Account host = host();
        long id = post("/api/v1/host/chargers", Map.of("name", "Koramangala wall box"), host.token).body.get("id")
                .asLong();
        String base = "/api/v1/host/chargers/" + id + "/availability";

        Res initial = get(base, host.token);
        assertThat(initial.status).as(initial.raw).isEqualTo(200);
        assertThat(initial.body.get("configured").asBoolean()).isFalse();
        assertThat(initial.body.get("timeZone").asString()).isEqualTo("Asia/Kolkata");
        assertThat(initial.body.get("platformLimits").get("maxDurationMinutes").asInt()).isEqualTo(720);
        assertThat(initial.body.get("effectiveRules").get("minNoticeMinutes").asInt()).isEqualTo(30);

        // Validation errors.
        assertThat(post(base, Map.of(), host.token).raw).contains("NO_AVAILABILITY_WINDOWS");
        assertThat(post(base, rules("+05:30"), host.token).raw).contains("INVALID_TIME_ZONE");
        Map<String, Object> overlap = rules(null);
        overlap.put("customWindows", List.of(Map.of("dayOfWeek", "MONDAY", "start", "19:00", "end", "21:00")));
        assertThat(post(base, overlap, host.token).raw).contains("OVERLAPPING_WINDOWS");
        Map<String, Object> offGrid = rules(null);
        offGrid.put("weeklySchedule", Map.of("operatingDays", List.of("MONDAY"), "dailyStart", "08:15",
                "dailyEnd", "20:00"));
        assertThat(post(base, offGrid, host.token).raw).contains("INVALID_TIME_STEP");
        Map<String, Object> badRule = rules(null);
        badRule.put("minBookingMinutes", 45);
        assertThat(post(base, badRule, host.token).raw).contains("INVALID_BOOKING_RULE");
        Map<String, Object> tooLong = rules(null);
        tooLong.put("maxBookingMinutes", 1440);
        assertThat(post(base, tooLong, host.token).raw).contains("maxBookingMinutes");

        // Create: Mon–Fri 08:00–20:00 + Saturday night into Sunday, 1–4 h, 14 days ahead, 1 h notice.
        Res created = post(base, rules(null), host.token);
        assertThat(created.status).as(created.raw).isEqualTo(201);
        assertThat(created.body.get("configured").asBoolean()).isTrue();
        assertThat(created.body.get("weeklyWindows").size()).isEqualTo(7);
        assertThat(created.body.get("weeklyWindows").get(5).toString())
                .contains("SATURDAY").contains("20:00").contains("24:00");
        assertThat(created.body.get("effectiveRules").get("maxDurationMinutes").asInt()).isEqualTo(240);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM availability_rules WHERE charger_id = ?", Integer.class,
                id)).isEqualTo(7);
        Res again = post(base, rules(null), host.token);
        assertThat(again.status).isEqualTo(409);
        assertThat(again.code()).isEqualTo("AVAILABILITY_ALREADY_SET");

        // Replace: open every night 22:00–06:00, then back.
        Map<String, Object> nights = new HashMap<>(Map.of("weeklySchedule", Map.of("operatingDays",
                List.of("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY"),
                "dailyStart", "22:00", "dailyEnd", "06:00")));
        Res replaced = put(base, nights, host.token);
        assertThat(replaced.status).as(replaced.raw).isEqualTo(200);
        assertThat(replaced.body.get("weeklyWindows").size()).isEqualTo(14);
        assertThat(replaced.body.get("bookingRules").has("minBookingMinutes")).as("platform default").isFalse();
        assertThat(put(base, rules(null), host.token).status).isEqualTo(200);

        // Ownership and roles.
        Account other = host();
        assertThat(get(base, other.token).status).isEqualTo(404);
        assertThat(put(base, rules(null), other.token).status).isEqualTo(404);
        assertThat(get(base, account().token).status).isEqualTo(403);
        assertThat(get(base, null).status).isEqualTo(401);

        // Interval validation in the listing's time zone (the listing is still a draft).
        Res ok = validate(base, tuesday + "T10:00", tuesday + "T12:00", host);
        assertThat(ok.status).as(ok.raw).isEqualTo(200);
        assertThat(codes(ok)).containsExactly("CHARGER_NOT_AVAILABLE");
        assertThat(ok.body.get("startAt").asString()).isEqualTo(tuesday + "T04:30:00Z");
        assertThat(ok.body.get("localStart").asString()).startsWith(tuesday + "T10:00");
        assertThat(ok.body.get("durationMinutes").asInt()).isEqualTo(120);
        Res sameAsUtc = validate(base, tuesday + "T04:30:00Z", tuesday + "T06:30:00+00:00", host);
        assertThat(sameAsUtc.body.get("localStart").asString()).isEqualTo(ok.body.get("localStart").asString());
        assertThat(codes(validate(base, tuesday + "T07:30", tuesday + "T09:00", host)))
                .contains("OUTSIDE_AVAILABILITY");
        assertThat(codes(validate(base, tuesday + "T10:15", tuesday + "T11:15", host))).contains("INVALID_TIME_STEP");
        assertThat(codes(validate(base, tuesday + "T10:00", tuesday + "T15:00", host))).contains("INVALID_DURATION");
        Res reversed = validate(base, tuesday + "T12:00", tuesday + "T10:00", host);
        assertThat(reversed.status).isEqualTo(400);
        assertThat(reversed.raw).contains("INVALID_INTERVAL");
        assertThat(validate(base, "next tuesday", tuesday + "T10:00", host).raw).contains("INVALID_DATE_TIME");

        // Blocks: a holiday (whole local day) and a time range given with an offset.
        Res holiday = post(base + "/blocks", Map.of("type", "HOLIDAY", "startDate", wednesday.toString(),
                "reason", "Festival"), host.token);
        assertThat(holiday.status).as(holiday.raw).isEqualTo(201);
        assertThat(holiday.body.get("startAt").asString()).isEqualTo(tuesday + "T18:30:00Z");
        assertThat(holiday.body.get("endAt").asString()).isEqualTo(wednesday + "T18:30:00Z");
        assertThat(holiday.body.get("endDate").asString()).isEqualTo(wednesday.toString());
        Res lunch = post(base + "/blocks", Map.of("type", "BLOCKED", "startAt", tuesday + "T12:00:00+05:30",
                "endAt", tuesday + "T14:00:00+05:30", "reason", "Maintenance"), host.token);
        assertThat(lunch.status).as(lunch.raw).isEqualTo(201);
        assertThat(codes(validate(base, wednesday + "T10:00", wednesday + "T12:00", host))).contains("SLOT_BLOCKED");
        assertThat(codes(validate(base, tuesday + "T11:00", tuesday + "T13:00", host))).contains("SLOT_BLOCKED");
        assertThat(codes(validate(base, tuesday + "T10:00", tuesday + "T12:00", host))).doesNotContain("SLOT_BLOCKED");
        assertThat(post(base + "/blocks", Map.of("type", "BLOCKED", "startDate", "2020-01-01"), host.token).raw)
                .contains("BLOCK_IN_PAST");
        assertThat(post(base + "/blocks", Map.of("type", "BLOCKED", "startAt", tuesday + "T12:10",
                "endAt", tuesday + "T13:00"), host.token).raw).contains("INVALID_TIME_STEP");
        assertThat(post(base + "/blocks", Map.of("type", "BLOCKED", "startDate", tuesday.toString(),
                "startAt", tuesday + "T12:00", "endAt", tuesday + "T13:00"), host.token).raw).contains("DATES_OR_TIMES");
        assertThat(post(base + "/blocks", Map.of("startDate", tuesday.toString()), host.token).status).isEqualTo(400);

        Res view = get(base, host.token);
        assertThat(view.body.get("blocks").size()).isEqualTo(2);
        assertThat(view.body.get("blocks").get(0).get("reason").asString()).isEqualTo("Maintenance");

        // Calendar: Tuesday minus the lunch block, Wednesday closed for the holiday.
        Res calendar = get(base + "/calendar?from=" + tuesday + "&days=2", host.token);
        assertThat(calendar.status).as(calendar.raw).isEqualTo(200);
        JsonNode tue = calendar.body.get("days").get(0).get("open");
        assertThat(tue.size()).isEqualTo(2);
        assertThat(tue.get(0).get("localStart").asString()).startsWith(tuesday + "T08:00");
        assertThat(tue.get(0).get("localEnd").asString()).startsWith(tuesday + "T12:00");
        assertThat(tue.get(1).get("localStart").asString()).startsWith(tuesday + "T14:00");
        assertThat(calendar.body.get("days").get(1).get("open").size()).isZero();
        assertThat(get(base + "/calendar?days=40", host.token).status).isEqualTo(400);

        // Remove a block (another host cannot).
        long lunchId = lunch.body.get("id").asLong();
        assertThat(delete(base + "/blocks/" + lunchId, other.token).status).isEqualTo(404);
        assertThat(delete(base + "/blocks/" + lunchId, host.token).status).isEqualTo(204);
        assertThat(delete(base + "/blocks/" + lunchId, host.token).status).isEqualTo(404);
        assertThat(codes(validate(base, tuesday + "T11:00", tuesday + "T13:00", host))).doesNotContain("SLOT_BLOCKED");

        // Temporary closure until further notice, then reopen.
        Res closed = put(base + "/closure", Map.of("reason", "Charger repair"), host.token);
        assertThat(closed.status).as(closed.raw).isEqualTo(200);
        assertThat(closed.body.get("closure").get("reason").asString()).isEqualTo("Charger repair");
        assertThat(closed.body.get("closure").has("until")).isFalse();
        assertThat(codes(validate(base, tuesday + "T10:00", tuesday + "T12:00", host))).contains("TEMPORARILY_CLOSED");
        assertThat(get(base + "/calendar?from=" + tuesday + "&days=1", host.token).body.get("days").get(0)
                .get("open").size()).isZero();
        assertThat(put(base + "/closure", Map.of("until", "2020-01-01T00:00:00Z"), host.token).raw)
                .contains("INVALID_INTERVAL");
        Res reopened = delete(base + "/closure", host.token);
        assertThat(reopened.status).isEqualTo(200);
        assertThat(reopened.body.has("closure")).isFalse();
        Res closedUntil = put(base + "/closure", Map.of("from", tuesday + "T00:00", "until", tuesday + "T11:00"),
                host.token);
        assertThat(closedUntil.body.get("closure").get("until").asString()).isEqualTo(tuesday + "T05:30:00Z");
        assertThat(codes(validate(base, tuesday + "T10:00", tuesday + "T12:00", host))).contains("TEMPORARILY_CLOSED");
        assertThat(codes(validate(base, tuesday + "T11:00", tuesday + "T12:00", host)))
                .doesNotContain("TEMPORARILY_CLOSED");
        delete(base + "/closure", host.token);

        // Time zone change: windows stay wall-clock, the holiday moves with the local date.
        Map<String, Object> dubai = rules("Asia/Dubai");
        Res moved = put(base, dubai, host.token);
        assertThat(moved.status).as(moved.raw).isEqualTo(200);
        assertThat(moved.body.get("timeZone").asString()).isEqualTo("Asia/Dubai");
        assertThat(moved.body.get("blocks").get(0).get("startAt").asString()).isEqualTo(tuesday + "T20:00:00Z");
        Res inDubai = validate(base, tuesday + "T10:00", tuesday + "T12:00", host);
        assertThat(inDubai.body.get("startAt").asString()).isEqualTo(tuesday + "T06:00:00Z");
        assertThat(codes(inDubai)).containsExactly("CHARGER_NOT_AVAILABLE");
    }

    @Test
    void publishedListingsCanBeCheckedByDriversAndManagedByAdmins() throws Exception {
        Account host = host();
        long id = publishedListing(host);
        Account driver = account();
        String publicPath = "/api/v1/chargers/" + id + "/availability/validate";

        Res free = post(publicPath, Map.of("start", tuesday + "T10:00", "end", tuesday + "T12:00"), driver.token);
        assertThat(free.status).as(free.raw).isEqualTo(200);
        assertThat(free.body.get("valid").asBoolean()).isTrue();
        assertThat(free.body.get("violations").size()).isZero();
        assertThat(free.body.get("timeZone").asString()).isEqualTo("Asia/Kolkata");
        assertThat(post(publicPath, Map.of("start", tuesday + "T10:00", "end", tuesday + "T12:00"), null).status)
                .isEqualTo(401);
        long draft = post("/api/v1/host/chargers", Map.of("name", "Unpublished"), host.token).body.get("id").asLong();
        assertThat(post("/api/v1/chargers/" + draft + "/availability/validate",
                Map.of("start", tuesday + "T10:00", "end", tuesday + "T12:00"), driver.token).status).isEqualTo(404);

        // A confirmed booking and an unexpired unpaid hold occupy the charger; an expired hold does not.
        long confirmed = insertBooking(id, "EVS-AVL" + code(), tuesday + "T10:00", tuesday + "T12:00", "CONFIRMED");
        assertThat(confirmed).isPositive();
        Res booked = post(publicPath, Map.of("start", tuesday + "T11:00", "end", tuesday + "T13:00"), driver.token);
        assertThat(codes(booked)).containsExactly("SLOT_UNAVAILABLE");
        assertThat(booked.body.get("valid").asBoolean()).isFalse();
        assertThat(codes(post(publicPath, Map.of("start", tuesday + "T12:00", "end", tuesday + "T13:00"),
                driver.token))).isEmpty();
        long pending = insertBooking(id, "EVS-AVM" + code(), tuesday + "T14:00", tuesday + "T15:00", "PENDING_PAYMENT");
        jdbc.update("INSERT INTO booking_holds (booking_id, expires_at) VALUES (?, NOW(6) + INTERVAL 10 MINUTE)",
                pending);
        long expired = insertBooking(id, "EVS-AVN" + code(), tuesday + "T16:00", tuesday + "T17:00",
                "PENDING_PAYMENT");
        jdbc.update("INSERT INTO booking_holds (booking_id, created_at, expires_at) VALUES (?, NOW(6) - INTERVAL 20"
                + " MINUTE, NOW(6) - INTERVAL 10 MINUTE)", expired);
        assertThat(codes(post(publicPath, Map.of("start", tuesday + "T14:00", "end", tuesday + "T15:00"),
                driver.token))).containsExactly("SLOT_UNAVAILABLE");
        assertThat(codes(post(publicPath, Map.of("start", tuesday + "T16:00", "end", tuesday + "T17:00"),
                driver.token))).isEmpty();

        // BR-AVL-05: blocks and closures cannot cover bookings.
        String base = "/api/v1/host/chargers/" + id + "/availability";
        Res clash = post(base + "/blocks", Map.of("type", "BLOCKED", "startDate", tuesday.toString()), host.token);
        assertThat(clash.status).isEqualTo(409);
        assertThat(clash.code()).isEqualTo("BLOCK_OVERLAPS_BOOKING");
        assertThat(put(base + "/closure", Map.of("reason", "Away"), host.token).code())
                .isEqualTo("BLOCK_OVERLAPS_BOOKING");
        assertThat(post(base + "/blocks", Map.of("type", "BLOCKED", "startAt", tuesday + "T17:00",
                "endAt", tuesday + "T18:00"), host.token).status).isEqualTo(201);

        // Narrowing the schedule keeps bookings valid but reports them.
        Map<String, Object> mornings = new HashMap<>(Map.of("weeklySchedule", Map.of("operatingDays",
                List.of("TUESDAY"), "dailyStart", "06:00", "dailyEnd", "11:00")));
        Res narrowed = put(base, mornings, host.token);
        assertThat(narrowed.status).as(narrowed.raw).isEqualTo(200);
        assertThat(narrowed.body.get("bookingsOutsideSchedule").asInt()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT status FROM bookings WHERE id = ?", String.class, confirmed))
                .isEqualTo("CONFIRMED");
        assertThat(jdbc.queryForObject("SELECT status FROM chargers WHERE id = ?", String.class, id))
                .as("availability edits are not material").isEqualTo("PUBLISHED");

        // Admin: read, calendar, validate and an audited replacement; hosts cannot use the admin API.
        Account admin = admin();
        String adminBase = "/api/v1/admin/chargers/" + id + "/availability";
        assertThat(get(adminBase, host.token).status).isEqualTo(403);
        assertThat(get(adminBase, admin.token).body.get("weeklyWindows").size()).isEqualTo(1);
        assertThat(get(adminBase + "/calendar?from=" + tuesday + "&days=1", admin.token).status).isEqualTo(200);
        assertThat(post(adminBase + "/validate", Map.of("start", tuesday + "T06:00", "end", tuesday + "T07:00"),
                admin.token).body.get("valid").asBoolean()).isTrue();
        Res adminPut = put(adminBase, rules(null), admin.token);
        assertThat(adminPut.status).as(adminPut.raw).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM admin_audit_logs WHERE action = 'CHARGER_AVAILABILITY_UPDATED'"
                + " AND target_id = ?", Integer.class, id)).isEqualTo(1);
        assertThat(get("/api/v1/admin/chargers/999999/availability", admin.token).status).isEqualTo(404);

        // Archived listings cannot be changed.
        jdbc.update("UPDATE bookings SET status = 'COMPLETED', completed_at = NOW(6) WHERE charger_id = ?", id);
        assertThat(post("/api/v1/host/chargers/" + id + "/archive", null, host.token).status).isEqualTo(200);
        assertThat(put(base, rules(null), host.token).code()).isEqualTo("CHARGER_LISTING_LOCKED");
        assertThat(post(base + "/blocks", Map.of("type", "BLOCKED", "startDate", tuesday.toString()), host.token)
                .code()).isEqualTo("CHARGER_LISTING_LOCKED");
    }

    // ------------------------------------------------------------ helpers

    private static Map<String, Object> rules(String timeZone) {
        Map<String, Object> m = new HashMap<>();
        if (timeZone != null) {
            m.put("timeZone", timeZone);
        }
        m.put("weeklySchedule", Map.of("operatingDays", List.of("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY"),
                "dailyStart", "08:00", "dailyEnd", "20:00"));
        m.put("customWindows", List.of(Map.of("dayOfWeek", "SATURDAY", "start", "20:00", "end", "24:00"),
                Map.of("dayOfWeek", "SUNDAY", "start", "00:00", "end", "06:00")));
        m.put("minBookingMinutes", 60);
        m.put("maxBookingMinutes", 240);
        m.put("advanceBookingDays", 14);
        m.put("minNoticeMinutes", 60);
        return m;
    }

    private Res validate(String base, String start, String end, Account account) throws Exception {
        return post(base + "/validate", Map.of("start", start, "end", end), account.token);
    }

    private static List<String> codes(Res res) {
        assertThat(res.status).as(res.raw).isEqualTo(200);
        return res.body.get("violations").valueStream().map(v -> v.get("code").asString()).toList();
    }

    private long publishedListing(Account host) throws Exception {
        long id = post("/api/v1/host/chargers", listing(), host.token).body.get("id").asLong();
        assertThat(upload(host.token, id, TestImages.image("jpeg", 800, 600)).status).isEqualTo(200);
        assertThat(post("/api/v1/host/chargers/" + id + "/availability", rules(null), host.token).status).isEqualTo(201);
        Res submitted = post("/api/v1/host/chargers/" + id + "/submit", null, host.token);
        assertThat(submitted.status).as(submitted.raw).isEqualTo(200);
        Account admin = admin();
        post("/api/v1/admin/chargers/" + id + "/start-review", null, admin.token);
        post("/api/v1/admin/chargers/" + id + "/approve", null, admin.token);
        Res published = post("/api/v1/host/chargers/" + id + "/resume", null, host.token);
        assertThat(published.body.get("status").asString()).isEqualTo("PUBLISHED");
        return id;
    }

    /** A booking row written directly (the booking module does not exist yet). Times are IST. */
    private long insertBooking(long chargerId, String reference, String localStart, String localEnd, String status) {
        long driverId = insertUserWithVehicle();
        long vehicleId = jdbc.queryForObject("SELECT id FROM vehicles WHERE user_id = ?", Long.class, driverId);
        long priceId = jdbc.queryForObject("SELECT id FROM charger_pricing WHERE charger_id = ? AND effective_to IS NULL",
                Long.class, chargerId);
        long commissionId = jdbc.queryForObject(
                "SELECT id FROM commission_rules WHERE scope = 'GLOBAL' AND effective_to IS NULL", Long.class);
        Instant start = java.time.LocalDateTime.parse(localStart).atZone(IST).toInstant();
        Instant end = java.time.LocalDateTime.parse(localEnd).atZone(IST).toInstant();
        jdbc.update("""
                INSERT INTO bookings (reference, charger_id, driver_user_id, vehicle_id, connector_type, vehicle_label,
                                      start_at, end_at, status, currency, total_amount, charger_pricing_id,
                                      commission_rule_id, cancel_full_refund_min_hours, cancel_partial_refund_min_hours,
                                      cancel_partial_refund_percent, idempotency_key)
                VALUES (?, ?, ?, ?, 'TYPE_2', 'Tata Nexon EV', ?, ?, ?, 'INR', 160.00, ?, ?, 24, 2, 50.00, ?)""",
                reference, chargerId, driverId, vehicleId, java.sql.Timestamp.valueOf(
                        java.time.LocalDateTime.ofInstant(start, java.time.ZoneOffset.UTC)),
                java.sql.Timestamp.valueOf(java.time.LocalDateTime.ofInstant(end, java.time.ZoneOffset.UTC)), status,
                priceId, commissionId, UUID.randomUUID().toString());
        return jdbc.queryForObject("SELECT id FROM bookings WHERE reference = ?", Long.class, reference);
    }

    private long insertUserWithVehicle() {
        String email = "booker" + SEQ.incrementAndGet() + "-" + System.nanoTime() + "@evshare.test";
        jdbc.update("INSERT INTO users (email, status) VALUES (?, 'ACTIVE')", email);
        long userId = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
        jdbc.update("INSERT INTO vehicles (user_id, make, model, is_default) VALUES (?, 'Tata', 'Nexon EV', TRUE)", userId);
        return userId;
    }

    /** Three characters from the booking reference alphabet. */
    private static String code() {
        String alphabet = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
        int n = SEQ.incrementAndGet();
        return "" + alphabet.charAt(n % 30) + alphabet.charAt((n / 30) % 30) + alphabet.charAt((n / 900) % 30);
    }

    private static Map<String, Object> listing() {
        Map<String, Object> m = new HashMap<>();
        m.put("name", "Koramangala wall box");
        m.put("description", "Wall box in a gated driveway.");
        m.put("propertyType", "HOUSE");
        m.put("addressLine1", "5 Test Road");
        m.put("city", "Bengaluru");
        m.put("state", "Karnataka");
        m.put("pinCode", "560034");
        m.put("latitude", new BigDecimal("12.935200"));
        m.put("longitude", new BigDecimal("77.624500"));
        m.put("chargerType", "AC");
        m.put("connectorTypes", List.of("TYPE_2"));
        m.put("powerKw", new BigDecimal("7.4"));
        m.put("parkingType", "DRIVEWAY");
        m.put("pricing", Map.of("hourlyRate", 80));
        return m;
    }

    record Res(int status, JsonNode body, String raw) {
        String code() {
            return body == null || body.get("code") == null ? null : body.get("code").asString();
        }
    }

    record Account(long id, String token) {
    }

    private Account host() throws Exception {
        Account account = account();
        put("/api/v1/profile/phone", Map.of("phone", "+919876543210"), account.token);
        Res enabled = post("/api/v1/users/me/host-capability", Map.of("displayName", "Asha's Garage"), account.token);
        assertThat(enabled.status).as(enabled.raw).isEqualTo(200);
        jdbc.update("""
                UPDATE host_profiles SET status = 'VERIFIED', activated_at = NOW(6), terms_accepted_at = NOW(6),
                       agreement_version = '2026-12-01' WHERE user_id = ?""", account.id);
        return account;
    }

    private Account account() throws Exception {
        String email = "avail" + SEQ.incrementAndGet() + "-" + System.nanoTime() + "@evshare.test";
        Res registered = post("/api/v1/auth/register", Map.of("fullName", "Asha Rao", "email", email, "password",
                PASSWORD, "acceptTerms", true), null);
        assertThat(registered.status).as(registered.raw).isEqualTo(201);
        long id = registered.body.get("id").asLong();
        jdbc.update("UPDATE users SET status = 'ACTIVE', email_verified_at = NOW(6) WHERE id = ?", id);
        return new Account(id, login(email));
    }

    private Account admin() throws Exception {
        Account account = account();
        jdbc.update("INSERT INTO user_roles (user_id, role_id) SELECT ?, id FROM roles WHERE code = 'ADMIN'", account.id);
        return account;
    }

    private String login(String email) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/auth/login"))
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(
                        Map.of("email", email, "password", PASSWORD))))
                .header("Content-Type", "application/json").header("Origin", ORIGIN).build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return json.readTree(response.body()).get("accessToken").asString();
    }

    private Res upload(String token, long chargerId, byte[] content) throws Exception {
        String boundary = "----evshare" + UUID.randomUUID();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.writeBytes(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"photo.jpg\""
                + "\r\nContent-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.writeBytes(content);
        body.writeBytes(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port
                        + "/api/v1/host/chargers/" + chargerId + "/photos"))
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .header("Authorization", "Bearer " + token).build();
        return toRes(client.send(request, HttpResponse.BodyHandlers.ofString()));
    }

    private Res get(String path, String token) throws Exception {
        return send("GET", path, null, token);
    }

    private Res post(String path, Object body, String token) throws Exception {
        return send("POST", path, body, token);
    }

    private Res put(String path, Object body, String token) throws Exception {
        return send("PUT", path, body, token);
    }

    private Res delete(String path, String token) throws Exception {
        return send("DELETE", path, null, token);
    }

    private Res send(String method, String path, Object body, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                .header("Content-Type", "application/json");
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        return toRes(client.send(builder.build(), HttpResponse.BodyHandlers.ofString()));
    }

    private Res toRes(HttpResponse<String> response) {
        String raw = response.body() == null ? "" : response.body();
        JsonNode node = raw.isBlank() ? null : json.readTree(raw);
        return new Res(response.statusCode(), node, raw);
    }
}
