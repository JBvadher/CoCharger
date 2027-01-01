package com.evshare.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.payment.PaymentGateway;
import com.evshare.payment.PaymentGateway.PaymentProof;
import com.evshare.security.CurrentUser;
import com.evshare.user.RoleCode;
import com.evshare.user.UserStatus;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.mysql.MySQLContainer;

/** MySQL, a host with one published charger (₹80/h, open 24 h) and helpers shared by the booking tests. */
abstract class BookingItSupport {

    static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    BookingService bookings;
    @Autowired
    BookingPayments payments;
    @Autowired
    BookingCancellations cancellations;
    @Autowired
    BookingViews views;
    @Autowired
    BookingRefunds refunds;
    @Autowired
    PaymentGateway gateway;

    /** Three days ahead, inside the booking window and after the full-refund limit. */
    final LocalDate day = LocalDate.now(IST).plusDays(3);

    CurrentUser host;
    long hostProfile;
    long charger;

    @BeforeEach
    void listing() {
        host = user(RoleCode.DRIVER, RoleCode.HOST);
        hostProfile = insert("INSERT INTO host_profiles (user_id, display_name, status, activated_at,"
                + " terms_accepted_at, agreement_version) VALUES (?, 'Priya', 'VERIFIED', NOW(6), NOW(6), '2026-12-01')",
                host.id());
        charger = charger();
    }

    long charger() {
        long address = insert("INSERT INTO addresses (user_id, address_type, line1, locality, city, state_region,"
                + " postal_code, latitude, longitude) VALUES (?, 'CHARGER_SITE', '12 Secret Lane', 'Indiranagar',"
                + " 'Bengaluru', 'Karnataka', '560038', 12.9999, 77.1111)", host.id());
        long id = insert("INSERT INTO chargers (host_profile_id, address_id, title, property_type, charger_type,"
                + " power_kw, parking_type, access_instructions, public_latitude, public_longitude, status, published)"
                + " VALUES (?, ?, 'Home charger', 'HOUSE', 'AC', 7.4, 'DRIVEWAY', 'Gate code 4711', 12.97, 77.64,"
                + " 'PUBLISHED', TRUE)", hostProfile, address);
        jdbc.update("INSERT INTO charger_connectors (charger_id, connector_type) VALUES (?, 'TYPE_2')", id);
        jdbc.update("INSERT INTO charger_pricing (charger_id, hourly_rate, effective_from) VALUES (?, 80.00,"
                + " '2026-06-01')", id);
        for (int d = 1; d <= 7; d++) {
            jdbc.update("INSERT INTO availability_rules (charger_id, day_of_week, start_minute, end_minute)"
                    + " VALUES (?, ?, 0, 1440)", id, d);
        }
        return id;
    }

    CurrentUser user(RoleCode... roles) {
        String email = UUID.randomUUID() + "@evshare.test";
        long id = insert("INSERT INTO users (email, status, email_verified_at) VALUES (?, 'ACTIVE', NOW(6))", email);
        jdbc.update("INSERT INTO user_profiles (user_id, full_name, phone_e164) VALUES (?, 'Asha Rao', '+919876543210')",
                id);
        return new CurrentUser(id, email, UserStatus.ACTIVE, true, 1, EnumSet.copyOf(List.of(roles)));
    }

    record Driver(CurrentUser user, long vehicle) {
        long id() {
            return user.id();
        }
    }

    Driver driver() {
        CurrentUser user = user(RoleCode.DRIVER);
        return new Driver(user, vehicle(user.id(), "CCS2")); // CCS2 also takes the charger's TYPE_2
    }

    long vehicle(long userId, String connector) {
        long id = insert("INSERT INTO vehicles (user_id, make, model, registration_number) VALUES (?, 'Tata',"
                + " 'Nexon EV', 'KA01AB1234')", userId);
        jdbc.update("INSERT INTO vehicle_connectors (vehicle_id, connector_type) VALUES (?, ?)", id, connector);
        return id;
    }

    Instant at(String time) {
        return day.atTime(LocalTime.parse(time)).atZone(IST).toInstant();
    }

    BookingRequest request(Driver driver, long chargerId, String start, int minutes) {
        return new BookingRequest(chargerId, driver.vehicle(), at(start), minutes);
    }

    static String key() {
        return UUID.randomUUID().toString();
    }

    long book(Driver driver, String start, int minutes) {
        return bookings.create(driver.user(), request(driver, charger, start, minutes), key()).bookingId();
    }

    String reference(long bookingId) {
        return jdbc.queryForObject("SELECT reference FROM bookings WHERE id = ?", String.class, bookingId);
    }

    PaymentProof order(Driver driver, long bookingId) {
        PaymentSession session = payments.start(driver.id(), reference(bookingId), key());
        return new PaymentProof(session.orderId(), session.checkout().get("testPaymentId"),
                session.checkout().get("testSignature"));
    }

    void pay(Driver driver, long bookingId) {
        payments.verify(driver.id(), reference(bookingId), order(driver, bookingId));
    }

    String status(long bookingId) {
        return jdbc.queryForObject("SELECT status FROM bookings WHERE id = ?", String.class, bookingId);
    }

    /** "PENDING_PAYMENT CONFIRMED …" and checks that every row continues where the last one ended. */
    String history(long bookingId) {
        var rows = jdbc.queryForList("SELECT from_status, to_status FROM booking_status_history WHERE booking_id = ?"
                + " ORDER BY id", bookingId);
        Object last = null;
        for (var row : rows) {
            assertThat(row.get("from_status")).isEqualTo(last);
            last = row.get("to_status");
        }
        assertThat(status(bookingId)).isEqualTo(last);
        return String.join(" ", rows.stream().map(r -> (String) r.get("to_status")).toList());
    }

    /** Moves the payment hold into the past, as if its 10 minutes were over. */
    void endHold(long bookingId) {
        jdbc.update("UPDATE booking_holds SET created_at = created_at - INTERVAL 1 HOUR,"
                + " expires_at = NOW(6) - INTERVAL 1 SECOND WHERE booking_id = ?", bookingId);
    }

    /** Moves a booking so that it starts after {@code untilStart}, rounded up to the next half hour. */
    void startsIn(long bookingId, Duration untilStart) {
        long slot = Duration.ofMinutes(30).toMillis();
        long start = Math.ceilDiv(Instant.now().plus(untilStart).toEpochMilli(), slot) * slot;
        jdbc.update("UPDATE bookings SET start_at = ?, end_at = ? WHERE id = ?", utc(start), utc(start + 2 * slot),
                bookingId);
    }

    private static java.time.LocalDateTime utc(long millis) {
        return java.time.LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), java.time.ZoneOffset.UTC);
    }

    /** Pairs of bookings of one charger that occupy the same time; must always be 0. */
    int doubleBookings() {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM bookings a JOIN bookings b ON a.charger_id = b.charger_id AND a.id < b.id
                   AND a.start_at < b.end_at AND a.end_at > b.start_at
                 WHERE a.status IN ('PENDING_PAYMENT', 'CONFIRMED', 'IN_PROGRESS')
                   AND b.status IN ('PENDING_PAYMENT', 'CONFIRMED', 'IN_PROGRESS')
                   AND NOT EXISTS (SELECT 1 FROM booking_holds h WHERE h.booking_id IN (a.id, b.id)
                                      AND h.released_at IS NULL AND h.expires_at <= NOW(6))""", Integer.class);
    }

    int count(String table, String where, Object... args) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE " + where, Integer.class, args);
    }

    static ErrorCode errorOf(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        ApiException e = catchThrowableOfType(ApiException.class, call);
        return e == null ? null : e.code();
    }

    long insert(String sql, Object... args) {
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) {
                statement.setObject(i + 1, args[i]);
            }
            return statement;
        }, key);
        return key.getKey().longValue();
    }
}
