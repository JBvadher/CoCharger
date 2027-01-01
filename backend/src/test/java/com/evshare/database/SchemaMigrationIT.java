package com.evshare.database;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/**
 * Applies all Flyway migrations to a real MySQL 8 (Testcontainers) and checks the
 * structural conventions and the integrity constraints of the initial schema
 * (docs/database-design.md). Each test runs in a rolled-back transaction.
 * Skipped without Docker.
 */
@SpringBootTest
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
@Transactional
class SchemaMigrationIT {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    static final List<String> TABLES = List.of(
            "roles", "users", "user_roles", "user_profiles", "addresses", "connector_types", "vehicles",
            "vehicle_connectors", "host_profiles", "host_verifications", "amenities", "chargers",
            "charger_connectors", "charger_images", "charger_amenities", "charger_pricing", "availability_rules",
            "charger_blocked_periods", "commission_rules", "system_settings", "bookings", "booking_holds",
            "booking_status_history", "booking_price_items", "payments", "refunds", "host_payouts",
            "host_earnings", "reviews", "conversations", "messages", "notifications", "admin_audit_logs",
            "auth_sessions", "refresh_tokens", "email_verification_tokens", "password_reset_tokens",
            "terms_acceptances", "payment_webhook_events", "ledger_transactions", "ledger_entries",
            "reconciliation_runs", "reconciliation_issues");

    static final List<String> APPEND_ONLY = List.of("booking_status_history", "admin_audit_logs", "terms_acceptances",
            "ledger_transactions", "ledger_entries", "reconciliation_runs");

    @Autowired
    JdbcTemplate jdbc;

    long driverId;
    long hostUserId;
    long hostProfileId;
    long chargerId;
    long vehicleId;
    long pricingId;
    long commissionRuleId;

    // ---------------------------------------------------------------- structure

    @Test
    void allMigrationsAppliedSuccessfully() {
        List<Map<String, Object>> history = jdbc.queryForList(
                "SELECT version, success FROM flyway_schema_history WHERE version IS NOT NULL ORDER BY installed_rank");
        assertThat(history).hasSize(19);
        assertThat(history).allSatisfy(row -> assertThat(row.get("success")).isEqualTo(Boolean.TRUE));
        assertThat(history).extracting(row -> row.get("version"))
                .containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12", "13", "14", "15", "16", "17", "18",
                        "19");
        Integer repeatable = jdbc.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version IS NULL", Integer.class);
        assertThat(repeatable).as("development seed must not run outside the dev profile").isZero();
    }

    @Test
    void everyTableExistsAsInnoDbUtf8mb4() {
        List<Map<String, Object>> tables = jdbc.queryForList("""
                SELECT table_name AS name, engine, table_collation AS coll FROM information_schema.tables
                 WHERE table_schema = DATABASE() AND table_name <> 'flyway_schema_history'""");
        assertThat(tables).extracting(t -> t.get("name")).containsExactlyInAnyOrderElementsOf(TABLES);
        assertThat(tables).allSatisfy(t -> {
            assertThat(t.get("engine")).isEqualTo("InnoDB");
            assertThat(t.get("coll")).isEqualTo("utf8mb4_0900_ai_ci");
        });
    }

    @Test
    void timestampColumnsArePresentAndUseDatetime6() {
        for (String table : TABLES) {
            List<String> columns = columnsOf(table);
            assertThat(columns).as(table).contains("created_at");
            if (APPEND_ONLY.contains(table)) {
                assertThat(columns).as(table + " is append-only").doesNotContain("updated_at");
            } else {
                assertThat(columns).as(table).contains("updated_at");
            }
        }
        Integer wrongTimeTypes = jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                 WHERE table_schema = DATABASE() AND table_name <> 'flyway_schema_history'
                   -- V17: whole-day blocks keep their local calendar dates as DATE (not instants)
                   AND NOT (table_name = 'charger_blocked_periods' AND column_name IN ('start_date', 'end_date'))
                   AND (data_type IN ('timestamp', 'date', 'time')
                        OR (data_type = 'datetime' AND datetime_precision <> 6))""", Integer.class);
        assertThat(wrongTimeTypes).isZero();
    }

    @Test
    void noFloatingPointColumnsAndMoneyIsDecimal() {
        Integer floats = jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                 WHERE table_schema = DATABASE() AND data_type IN ('float', 'double', 'real')""", Integer.class);
        assertThat(floats).isZero();
        List<Map<String, Object>> money = jdbc.queryForList("""
                SELECT table_name, column_name, column_type FROM information_schema.columns
                 WHERE table_schema = DATABASE()
                   AND (column_name LIKE '%amount' OR column_name IN ('hourly_rate', 'minimum_price'))""");
        assertThat(money).isNotEmpty().allSatisfy(c -> assertThat(c.get("column_type")).isEqualTo("decimal(12,2)"));
    }

    @Test
    void financialTablesNeverCascadeDeletes() {
        Integer cascades = jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.referential_constraints
                 WHERE constraint_schema = DATABASE() AND delete_rule <> 'RESTRICT'
                   AND table_name IN ('bookings', 'booking_holds', 'booking_status_history', 'booking_price_items',
                                      'payments', 'refunds', 'host_earnings', 'host_payouts', 'reviews',
                                      'admin_audit_logs', 'charger_pricing', 'commission_rules',
                                      'ledger_transactions', 'ledger_entries', 'reconciliation_issues')""",
                Integer.class);
        assertThat(cascades).isZero();
    }

    @Test
    void bookingOverlapQueryUsesTheOverlapIndex() {
        List<Map<String, Object>> plan = jdbc.queryForList("""
                EXPLAIN SELECT COUNT(*) FROM bookings b
                 WHERE b.charger_id = 1 AND b.start_at < '2027-01-01 12:00:00' AND b.end_at > '2027-01-01 10:00:00'
                   AND b.status IN ('CONFIRMED', 'IN_PROGRESS', 'PENDING_PAYMENT')""");
        assertThat(String.valueOf(plan.getFirst().get("possible_keys"))).contains("ix_bookings_overlap");
    }

    // ---------------------------------------------------------------- seed data

    @Test
    void referenceDataIsSeeded() {
        assertThat(jdbc.queryForList("SELECT code FROM roles", String.class))
                .containsExactlyInAnyOrder("DRIVER", "HOST", "ADMIN");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM connector_types", Integer.class)).isEqualTo(8);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM amenities", Integer.class)).isEqualTo(10);
        assertThat(jdbc.queryForObject(
                "SELECT rate_percent FROM commission_rules WHERE scope = 'GLOBAL' AND effective_to IS NULL",
                BigDecimal.class)).isEqualByComparingTo("12.00");
        assertThat(setting("booking.hold_minutes")).isEqualTo("10");
        assertThat(setting("booking.slot_minutes")).isEqualTo("30");
        assertThat(setting("cancellation.full_refund_min_hours")).isEqualTo("24");
        assertThat(setting("cancellation.partial_refund_min_hours")).isEqualTo("2");
        assertThat(setting("cancellation.partial_refund_percent")).isEqualTo("50.00");
    }

    // ---------------------------------------------------------------- full graph

    @BeforeEach
    void createBaseGraph() {
        driverId = insertUser("driver@example.com");
        hostUserId = insertUser("host@example.com");
        jdbc.update("INSERT INTO user_profiles (user_id, full_name, phone_e164) VALUES (?, 'Asha Driver', '+919876543210')",
                driverId);
        jdbc.update("""
                INSERT INTO host_profiles (user_id, display_name, status, terms_accepted_at, agreement_version,
                                           activated_at, payout_account_last4)
                VALUES (?, 'Ravi', 'VERIFIED', NOW(6), '2026-12-01', NOW(6), '4321')""", hostUserId);
        hostProfileId = lastId();
        jdbc.update("""
                INSERT INTO addresses (user_id, address_type, line1, city, postal_code, latitude, longitude)
                VALUES (?, 'CHARGER_SITE', '12 MG Road', 'Bengaluru', '560001', 12.975000, 77.605000)""", hostUserId);
        long addressId = lastId();
        jdbc.update("""
                INSERT INTO chargers (host_profile_id, address_id, title, property_type, charger_type, power_kw,
                                      parking_type, public_latitude, public_longitude, status, published)
                VALUES (?, ?, 'Driveway Type 2 charger', 'HOUSE', 'AC', 7.4, 'DRIVEWAY', 12.978100, 77.601900,
                        'PUBLISHED', TRUE)""",
                hostProfileId, addressId);
        chargerId = lastId();
        jdbc.update("INSERT INTO charger_connectors (charger_id, connector_type) VALUES (?, 'TYPE_2')", chargerId);
        jdbc.update("INSERT INTO availability_rules (charger_id, day_of_week, start_minute, end_minute) VALUES (?, 1, 480, 1440)",
                chargerId);
        jdbc.update("""
                INSERT INTO charger_pricing (charger_id, currency, hourly_rate, minimum_price, effective_from)
                VALUES (?, 'INR', 80.00, NULL, NOW(6))""", chargerId);
        pricingId = lastId();
        jdbc.update("INSERT INTO vehicles (user_id, make, model, is_default) VALUES (?, 'Tata', 'Nexon EV', TRUE)", driverId);
        vehicleId = lastId();
        jdbc.update("INSERT INTO vehicle_connectors (vehicle_id, connector_type) VALUES (?, 'TYPE_2')", vehicleId);
        commissionRuleId = jdbc.queryForObject(
                "SELECT id FROM commission_rules WHERE scope = 'GLOBAL' AND effective_to IS NULL", Long.class);
    }

    @Test
    void completeBookingLifecycleGraphIsAccepted() {
        long bookingId = insertBooking("EVS-ABC234", "2027-01-04 10:00:00", "2027-01-04 12:00:00", "key-1");
        jdbc.update("INSERT INTO booking_holds (booking_id, expires_at) VALUES (?, NOW(6) + INTERVAL 10 MINUTE)", bookingId);
        jdbc.update("""
                INSERT INTO booking_price_items (booking_id, item_type, description, quantity, unit_amount, amount)
                VALUES (?, 'TIME_CHARGE', '2 h at 80.00/h', 2.00, 80.00, 160.00)""", bookingId);
        jdbc.update("""
                INSERT INTO booking_status_history (booking_id, from_status, to_status, actor_type, changed_by_user_id)
                VALUES (?, NULL, 'PENDING_PAYMENT', 'DRIVER', ?)""", bookingId, driverId);
        jdbc.update("""
                INSERT INTO payments (booking_id, provider, provider_order_id, provider_payment_id, amount, currency,
                                      status, verification_source, verified_at, idempotency_key)
                VALUES (?, 'RAZORPAY', 'order_1', 'pay_1', 160.00, 'INR', 'SUCCEEDED', 'WEBHOOK', NOW(6), 'pay-key-1')""",
                bookingId);
        long paymentId = lastId();
        jdbc.update("UPDATE booking_holds SET released_at = NOW(6), release_reason = 'CONFIRMED' WHERE booking_id = ?",
                bookingId);
        jdbc.update("UPDATE bookings SET status = 'COMPLETED', completed_at = NOW(6) WHERE id = ?", bookingId);
        jdbc.update("""
                INSERT INTO host_earnings (host_profile_id, booking_id, entry_type, payment_id, currency, gross_amount,
                                           commission_rate, commission_amount, net_amount)
                VALUES (?, ?, 'BOOKING_PAYMENT', ?, 'INR', 160.00, 12.00, 19.20, 140.80)""",
                hostProfileId, bookingId, paymentId);
        long earningId = lastId();
        jdbc.update("""
                INSERT INTO refunds (payment_id, amount, currency, refund_percent, reason_code, status,
                                     idempotency_key, processed_at)
                VALUES (?, 80.00, 'INR', 50.00, 'ISSUE_RESOLUTION', 'SUCCEEDED', 'refund-key-1', NOW(6))""", paymentId);
        long refundId = lastId();
        jdbc.update("""
                INSERT INTO host_earnings (host_profile_id, booking_id, entry_type, refund_id, currency, gross_amount,
                                           commission_rate, commission_amount, net_amount)
                VALUES (?, ?, 'REFUND_ADJUSTMENT', ?, 'INR', -80.00, 12.00, -9.60, -70.40)""",
                hostProfileId, bookingId, refundId);
        jdbc.update("""
                INSERT INTO host_payouts (host_profile_id, amount, currency, external_reference, paid_at, recorded_by_user_id)
                VALUES (?, 70.40, 'INR', 'UTR123', NOW(6), ?)""", hostProfileId, driverId);
        long payoutId = lastId();
        jdbc.update("UPDATE host_earnings SET status = 'PAID_OUT', payout_id = ? WHERE booking_id = ?", payoutId, bookingId);
        jdbc.update("INSERT INTO reviews (booking_id, charger_id, rating, comment) VALUES (?, ?, 5, 'Great host')",
                bookingId, chargerId);
        jdbc.update("""
                INSERT INTO conversations (charger_id, booking_id, driver_user_id, host_user_id)
                VALUES (?, ?, ?, ?)""", chargerId, bookingId, driverId, hostUserId);
        jdbc.update("INSERT INTO messages (conversation_id, sender_user_id, body) VALUES (?, ?, 'On my way')",
                lastId(), driverId);
        jdbc.update("""
                INSERT INTO notifications (user_id, channel, template_code, payload, dedupe_key)
                VALUES (?, 'EMAIL', 'BOOKING_CONFIRMED', JSON_OBJECT('bookingId', ?), 'BOOKING_CONFIRMED:1')""",
                driverId, bookingId);
        jdbc.update("""
                INSERT INTO admin_audit_logs (actor_user_id, action, target_type, target_id, reason, details)
                VALUES (?, 'PAYOUT_RECORDED', 'HOST_PAYOUT', ?, 'Weekly payout', JSON_OBJECT('amount', '70.40'))""",
                driverId, payoutId);

        BigDecimal net = jdbc.queryForObject("SELECT SUM(net_amount) FROM host_earnings WHERE booking_id = ?",
                BigDecimal.class, bookingId);
        assertThat(net).isEqualByComparingTo("70.40");
        assertThat(earningId).isPositive();
    }

    // ---------------------------------------------------------------- constraints

    @Test
    void emailIsUniqueCaseInsensitively() {
        assertRejected("INSERT INTO users (email) VALUES ('DRIVER@example.com')");
    }

    @Test
    void softDeletedUserNeedsDeletedStatus() {
        assertRejected("UPDATE users SET deleted_at = NOW(6) WHERE id = " + driverId);
        jdbc.update("UPDATE users SET status = 'DELETED', deleted_at = NOW(6), email = 'deleted-1@invalid' WHERE id = ?",
                driverId);
    }

    @Test
    void onlyOneLiveDefaultVehiclePerUser() {
        assertRejected("INSERT INTO vehicles (user_id, make, model, is_default) VALUES (" + driverId + ", 'MG', 'ZS EV', TRUE)");
        jdbc.update("UPDATE vehicles SET deleted_at = NOW(6) WHERE id = ?", vehicleId);
        jdbc.update("INSERT INTO vehicles (user_id, make, model, is_default) VALUES (?, 'MG', 'ZS EV', TRUE)", driverId);
    }

    @Test
    void unknownConnectorTypeIsRejected() {
        assertRejected("INSERT INTO vehicle_connectors (vehicle_id, connector_type) VALUES (" + vehicleId + ", 'TYPE_9')");
    }

    @Test
    void onlyPublishedChargersCanBePublished() {
        assertRejected("UPDATE chargers SET status = 'SUBMITTED' WHERE id = " + chargerId);
        assertRejected("UPDATE chargers SET status = 'APPROVED' WHERE id = " + chargerId);
        jdbc.update("UPDATE chargers SET status = 'PAUSED', published = FALSE WHERE id = ?", chargerId);
        assertRejected("UPDATE chargers SET published = TRUE WHERE id = " + chargerId);
    }

    @Test
    void chargerListingWorkflowConstraints() {
        // V16: drafts may be incomplete; every other status (except ARCHIVED) needs the listing details.
        jdbc.update("INSERT INTO chargers (host_profile_id, title, status, published) VALUES (?, 'Draft only', 'DRAFT', FALSE)",
                hostProfileId);
        long draftId = lastId();
        assertRejected("UPDATE chargers SET status = 'SUBMITTED' WHERE id = " + draftId);
        assertRejected("UPDATE chargers SET status = 'ARCHIVED' WHERE id = " + draftId);
        jdbc.update("UPDATE chargers SET status = 'ARCHIVED', archived_at = NOW(6) WHERE id = ?", draftId);
        assertRejected("UPDATE chargers SET status = 'PENDING_APPROVAL', published = FALSE WHERE id = " + chargerId);
        assertRejected("UPDATE chargers SET status = 'SUSPENDED', published = FALSE WHERE id = " + chargerId);
        jdbc.update("UPDATE chargers SET status = 'SUSPENDED', published = FALSE, suspension_reason = 'x' WHERE id = ?",
                chargerId);
        assertRejected("UPDATE chargers SET property_type = 'CASTLE' WHERE id = " + chargerId);
        assertRejected("UPDATE chargers SET connector_count = 0 WHERE id = " + chargerId);
    }

    @Test
    void onlyOneCurrentPricePerCharger() {
        assertRejected("INSERT INTO charger_pricing (charger_id, hourly_rate, effective_from) VALUES ("
                + chargerId + ", 90.00, NOW(6))");
        jdbc.update("UPDATE charger_pricing SET effective_to = NOW(6) + INTERVAL 1 SECOND WHERE id = ?", pricingId);
        jdbc.update("INSERT INTO charger_pricing (charger_id, hourly_rate, effective_from) VALUES (?, 90.00, NOW(6))",
                chargerId);
    }

    @Test
    void availabilityRulesUseHalfHourSteps() {
        assertRejected("INSERT INTO availability_rules (charger_id, day_of_week, start_minute, end_minute) VALUES ("
                + chargerId + ", 2, 485, 600)");
        assertRejected("INSERT INTO availability_rules (charger_id, day_of_week, start_minute, end_minute) VALUES ("
                + chargerId + ", 8, 0, 600)");
    }

    @Test
    void availabilitySettingsBlocksAndClosureConstraints() {
        // V17: booking rules on the 30-minute grid and min <= max; closure and block shapes.
        jdbc.update("UPDATE chargers SET min_booking_minutes = 60, max_booking_minutes = 240, advance_booking_days = 14,"
                + " min_notice_minutes = 60 WHERE id = ?", chargerId);
        assertRejected("UPDATE chargers SET min_booking_minutes = 45 WHERE id = " + chargerId);
        assertRejected("UPDATE chargers SET max_booking_minutes = 30 WHERE id = " + chargerId);
        assertRejected("UPDATE chargers SET advance_booking_days = 0 WHERE id = " + chargerId);
        assertRejected("UPDATE chargers SET min_notice_minutes = 20 WHERE id = " + chargerId);
        assertRejected("UPDATE chargers SET closure_reason = 'x' WHERE id = " + chargerId);
        assertRejected("UPDATE chargers SET closed_from = NOW(6), closed_until = NOW(6) - INTERVAL 1 HOUR WHERE id = "
                + chargerId);
        jdbc.update("UPDATE chargers SET closed_from = NOW(6), closed_until = NULL, closure_reason = 'Repairs'"
                + " WHERE id = ?", chargerId);
        jdbc.update("UPDATE chargers SET closed_from = NULL, closed_until = NULL, closure_reason = NULL WHERE id = ?",
                chargerId);
        String block = "INSERT INTO charger_blocked_periods (charger_id, block_type, start_at, end_at, start_date, end_date,"
                + " created_by_user_id) VALUES (" + chargerId + ", ";
        jdbc.update(block + "'HOLIDAY', '2026-12-24 18:30:00', '2026-12-25 18:30:00', '2026-12-25', '2026-12-25', "
                + hostUserId + ")");
        jdbc.update(block + "'BLOCKED', '2026-12-24 04:30:00', '2026-12-24 06:30:00', NULL, NULL, " + hostUserId + ")");
        assertRejected(block + "'VACATION', '2026-12-24 04:30:00', '2026-12-24 06:30:00', NULL, NULL, " + hostUserId + ")");
        assertRejected(block + "'HOLIDAY', '2026-12-24 18:30:00', '2026-12-25 18:30:00', '2026-12-25', NULL, "
                + hostUserId + ")");
        assertRejected(block + "'HOLIDAY', '2026-12-24 18:30:00', '2026-12-25 18:30:00', '2026-12-26', '2026-12-25', "
                + hostUserId + ")");
    }

    @Test
    void onlyOneCurrentGlobalCommissionRule() {
        assertRejected("INSERT INTO commission_rules (scope, rate_percent, effective_from) VALUES ('GLOBAL', 10.00, NOW(6))");
        assertRejected("INSERT INTO commission_rules (scope, host_profile_id, rate_percent, effective_from) VALUES ('GLOBAL', "
                + hostProfileId + ", 10.00, NOW(6))");
        jdbc.update("INSERT INTO commission_rules (scope, host_profile_id, rate_percent, effective_from) VALUES ('HOST', ?, 10.00, NOW(6))",
                hostProfileId);
    }

    @Test
    void bookingReferenceTimesAndIdempotencyAreEnforced() {
        insertBooking("EVS-ABC234", "2027-01-04 10:00:00", "2027-01-04 12:00:00", "key-1");
        assertThatThrownBy(() -> insertBooking("EVS-ABC0I1", "2027-01-05 10:00:00", "2027-01-05 11:00:00", "key-2"))
                .as("ambiguous characters").isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> insertBooking("EVS-XYZ234", "2027-01-05 10:15:00", "2027-01-05 11:00:00", "key-3"))
                .as("not on a 30-minute boundary").isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> insertBooking("EVS-XYZ235", "2027-01-05 11:00:00", "2027-01-05 10:00:00", "key-4"))
                .as("end before start").isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> insertBooking("EVS-XYZ236", "2027-01-06 10:00:00", "2027-01-06 11:00:00", "key-1"))
                .as("duplicate idempotency key").isInstanceOf(DataAccessException.class);
    }

    @Test
    void cancelledBookingNeedsCancellationTimestamp() {
        long bookingId = insertBooking("EVS-ABC234", "2027-01-04 10:00:00", "2027-01-04 12:00:00", "key-1");
        // V18: one CANCELLED status; who cancelled is a column.
        assertRejected("UPDATE bookings SET status = 'CANCELLED' WHERE id = " + bookingId);
        assertRejected("UPDATE bookings SET status = 'CANCELLED', cancelled_at = NOW(6) WHERE id = " + bookingId);
        assertRejected("UPDATE bookings SET cancelled_at = NOW(6), cancelled_by_role = 'DRIVER' WHERE id = " + bookingId);
        assertRejected("UPDATE bookings SET status = 'CANCELLED_BY_DRIVER', cancelled_at = NOW(6),"
                + " cancelled_by_role = 'DRIVER' WHERE id = " + bookingId);
        assertRejected("UPDATE bookings SET status = 'CANCELLED', cancelled_at = NOW(6), cancelled_by_role = 'SYSTEM'"
                + " WHERE id = " + bookingId);
        jdbc.update("UPDATE bookings SET status = 'CANCELLED', cancelled_at = NOW(6), cancelled_by_role = 'DRIVER'"
                + " WHERE id = ?", bookingId);
        for (String status : List.of("REFUND_PENDING", "REFUNDED", "DISPUTED")) {
            jdbc.update("UPDATE bookings SET status = ? WHERE id = ?", status, bookingId);
        }
    }

    @Test
    void ledgerRowsNeedOneSourceOnceAndPositiveAmounts() {
        long bookingId = insertBooking("EVS-ABC234", "2027-01-04 10:00:00", "2027-01-04 12:00:00", "key-1");
        jdbc.update("INSERT INTO payments (booking_id, provider, provider_order_id, amount, currency, idempotency_key)"
                + " VALUES (?, 'RAZORPAY', 'order_1', 160.00, 'INR', 'k1')", bookingId);
        long paymentId = lastId();
        assertRejected("UPDATE payments SET captured_amount = 1.00 WHERE id = " + paymentId);
        String tx = "INSERT INTO ledger_transactions (transaction_type, booking_id, payment_id, currency, occurred_at) VALUES ";
        assertRejected(tx + "('PAYMENT_CAPTURED', " + bookingId + ", NULL, 'INR', NOW(6))");
        assertRejected(tx + "('HOST_PAYOUT', NULL, " + paymentId + ", 'INR', NOW(6))");
        jdbc.update(tx + "('PAYMENT_CAPTURED', ?, ?, 'INR', NOW(6))", bookingId, paymentId);
        long txId = lastId();
        assertRejected(tx + "('PAYMENT_CAPTURED', " + bookingId + ", " + paymentId + ", 'INR', NOW(6))");
        String entry = "INSERT INTO ledger_entries (transaction_id, account, host_profile_id, direction, amount) VALUES ("
                + txId + ", ";
        assertRejected(entry + "'PROVIDER_CLEARING', NULL, 'DEBIT', 0)");
        assertRejected(entry + "'HOST_PAYABLE', NULL, 'CREDIT', 1)");
        assertRejected(entry + "'CASH', NULL, 'DEBIT', 1)");
        jdbc.update(entry + "'PROVIDER_CLEARING', NULL, 'DEBIT', 160.00)");
        String event = "INSERT INTO payment_webhook_events (provider, event_id, event_type, payload_sha256)"
                + " VALUES ('RAZORPAY', 'evt_1', 'payment.captured', 'x')";
        jdbc.update(event);
        assertRejected(event);
    }

    @Test
    void reviewMustMatchTheBookingsChargerAndBeUnique() {
        long bookingId = insertBooking("EVS-ABC234", "2027-01-04 10:00:00", "2027-01-04 12:00:00", "key-1");
        jdbc.update("""
                INSERT INTO chargers (host_profile_id, address_id, title, charger_type, power_kw, parking_type,
                                      public_latitude, public_longitude)
                SELECT host_profile_id, address_id, 'Second unit', 'AC', 3.3, 'DRIVEWAY', 12.9, 77.6 FROM chargers WHERE id = ?""",
                chargerId);
        long otherCharger = lastId();
        assertRejected("INSERT INTO reviews (booking_id, charger_id, rating) VALUES (" + bookingId + ", " + otherCharger + ", 4)");
        assertRejected("INSERT INTO reviews (booking_id, charger_id, rating) VALUES (" + bookingId + ", " + chargerId + ", 6)");
        jdbc.update("INSERT INTO reviews (booking_id, charger_id, rating) VALUES (?, ?, 4)", bookingId, chargerId);
        assertRejected("INSERT INTO reviews (booking_id, charger_id, rating) VALUES (" + bookingId + ", " + chargerId + ", 5)");
    }

    @Test
    void paymentsNeedVerificationBeforeSuccessAndPositiveAmounts() {
        long bookingId = insertBooking("EVS-ABC234", "2027-01-04 10:00:00", "2027-01-04 12:00:00", "key-1");
        assertRejected("INSERT INTO payments (booking_id, provider, provider_order_id, amount, currency, status, idempotency_key)"
                + " VALUES (" + bookingId + ", 'RAZORPAY', 'order_9', 160.00, 'INR', 'SUCCEEDED', 'k9')");
        assertRejected("INSERT INTO payments (booking_id, provider, provider_order_id, amount, currency, idempotency_key)"
                + " VALUES (" + bookingId + ", 'RAZORPAY', 'order_9', -1.00, 'INR', 'k9')");
        assertRejected("INSERT INTO payments (booking_id, provider, provider_order_id, amount, currency, idempotency_key)"
                + " VALUES (" + bookingId + ", 'PAYPAL', 'order_9', 160.00, 'INR', 'k9')");
    }

    @Test
    void earningsMustBalanceAndComeFromAPayment() {
        long bookingId = insertBooking("EVS-ABC234", "2027-01-04 10:00:00", "2027-01-04 12:00:00", "key-1");
        jdbc.update("""
                INSERT INTO payments (booking_id, provider, provider_order_id, provider_payment_id, amount, currency,
                                      status, verification_source, verified_at, idempotency_key)
                VALUES (?, 'FAKE', 'order_1', 'pay_1', 160.00, 'INR', 'SUCCEEDED', 'API_FETCH', NOW(6), 'pk')""", bookingId);
        long paymentId = lastId();
        assertRejected("INSERT INTO host_earnings (host_profile_id, booking_id, entry_type, payment_id, currency, gross_amount,"
                + " commission_rate, commission_amount, net_amount) VALUES (" + hostProfileId + ", " + bookingId
                + ", 'BOOKING_PAYMENT', " + paymentId + ", 'INR', 160.00, 12.00, 19.20, 150.00)");
        assertRejected("INSERT INTO host_earnings (host_profile_id, booking_id, entry_type, currency, gross_amount,"
                + " commission_rate, commission_amount, net_amount) VALUES (" + hostProfileId + ", " + bookingId
                + ", 'BOOKING_PAYMENT', 'INR', 160.00, 12.00, 19.20, 140.80)");
        jdbc.update("""
                INSERT INTO host_earnings (host_profile_id, booking_id, entry_type, payment_id, currency, gross_amount,
                                           commission_rate, commission_amount, net_amount)
                VALUES (?, ?, 'BOOKING_PAYMENT', ?, 'INR', 160.00, 12.00, 19.20, 140.80)""", hostProfileId, bookingId, paymentId);
        assertRejected("INSERT INTO host_earnings (host_profile_id, booking_id, entry_type, payment_id, currency, gross_amount,"
                + " commission_rate, commission_amount, net_amount) VALUES (" + hostProfileId + ", " + bookingId
                + ", 'BOOKING_PAYMENT', " + paymentId + ", 'INR', 160.00, 12.00, 19.20, 140.80)");
        assertRejected("UPDATE host_earnings SET status = 'PAID_OUT' WHERE payment_id = " + paymentId);
    }

    @Test
    void holdReleaseNeedsReasonAndFinancialRowsCannotBeDeletedThroughParents() {
        long bookingId = insertBooking("EVS-ABC234", "2027-01-04 10:00:00", "2027-01-04 12:00:00", "key-1");
        jdbc.update("INSERT INTO booking_holds (booking_id, expires_at) VALUES (?, NOW(6) + INTERVAL 10 MINUTE)", bookingId);
        assertRejected("UPDATE booking_holds SET released_at = NOW(6) WHERE booking_id = " + bookingId);
        assertRejected("INSERT INTO booking_holds (booking_id, expires_at) VALUES (" + bookingId + ", NOW(6) + INTERVAL 1 MINUTE)");
        assertRejected("DELETE FROM chargers WHERE id = " + chargerId);
        assertRejected("DELETE FROM users WHERE id = " + driverId);
    }

    @Test
    void bookingVehicleMustBelongToTheDriver() {
        jdbc.update("INSERT INTO vehicles (user_id, make, model) VALUES (?, 'Ola', 'S1')", hostUserId);
        long hostVehicle = lastId();
        assertRejected("""
                INSERT INTO bookings (reference, charger_id, driver_user_id, vehicle_id, connector_type, vehicle_label,
                                      start_at, end_at, currency, total_amount, charger_pricing_id, commission_rule_id,
                                      cancel_full_refund_min_hours, cancel_partial_refund_min_hours,
                                      cancel_partial_refund_percent, idempotency_key)
                VALUES ('EVS-ABC234', %d, %d, %d, 'TYPE_2', 'Ola S1', '2027-01-04 10:00:00', '2027-01-04 11:00:00',
                        'INR', 80.00, %d, %d, 24, 2, 50.00, 'k')""".formatted(
                chargerId, driverId, hostVehicle, pricingId, commissionRuleId));
    }

    @Test
    void bookingDurationIsBoundedBetweenHalfAnHourAndOneDay() {
        assertThatThrownBy(() -> insertBooking("EVS-ABC234", "2027-01-04 10:00:00", "2027-01-05 10:30:00", "k1"))
                .as("longer than 24 h").isInstanceOf(DataAccessException.class);
        insertBooking("EVS-ABC235", "2027-01-04 10:00:00", "2027-01-04 10:30:00", "k2");
    }

    @Test
    void moneyRowsMustUseTheBookingCurrency() {
        long bookingId = insertBooking("EVS-ABC234", "2027-01-04 10:00:00", "2027-01-04 12:00:00", "key-1");
        assertRejected("INSERT INTO payments (booking_id, provider, provider_order_id, amount, currency, idempotency_key)"
                + " VALUES (" + bookingId + ", 'RAZORPAY', 'order_1', 160.00, 'USD', 'pk1')");
        jdbc.update("""
                INSERT INTO payments (booking_id, provider, provider_order_id, provider_payment_id, amount, currency,
                                      status, verification_source, verified_at, idempotency_key)
                VALUES (?, 'RAZORPAY', 'order_1', 'pay_1', 160.00, 'INR', 'SUCCEEDED', 'WEBHOOK', NOW(6), 'pk1')""",
                bookingId);
        long paymentId = lastId();
        assertRejected("INSERT INTO refunds (payment_id, amount, currency, reason_code, idempotency_key) VALUES ("
                + paymentId + ", 10.00, 'USD', 'ADMIN_CANCELLATION', 'rk1')");
        long otherBooking = insertBooking("EVS-ABC235", "2027-01-05 10:00:00", "2027-01-05 12:00:00", "key-2");
        assertRejected("INSERT INTO host_earnings (host_profile_id, booking_id, entry_type, payment_id, currency, gross_amount,"
                + " commission_rate, commission_amount, net_amount) VALUES (" + hostProfileId + ", " + otherBooking
                + ", 'BOOKING_PAYMENT', " + paymentId + ", 'INR', 160.00, 12.00, 19.20, 140.80)");
    }

    @Test
    void holdMustExpireAfterItIsCreated() {
        long bookingId = insertBooking("EVS-ABC234", "2027-01-04 10:00:00", "2027-01-04 12:00:00", "key-1");
        assertRejected("INSERT INTO booking_holds (booking_id, expires_at) VALUES (" + bookingId + ", NOW(6) - INTERVAL 1 MINUTE)");
    }

    @Test
    void vehicleChargingPowerIsPositiveAndRegistrationUniquePerUserAmongLiveVehicles() {
        assertRejected("UPDATE vehicles SET dc_charging_kw = 0 WHERE id = " + vehicleId);
        assertRejected("UPDATE vehicles SET ac_charging_kw = -1 WHERE id = " + vehicleId);
        jdbc.update("UPDATE vehicles SET registration_number = 'KA01AB1234', variant = 'LR', ac_charging_kw = 7.20,"
                + " dc_charging_kw = 50.00, image_key = 'vehicles/1/x.jpg' WHERE id = ?", vehicleId);
        assertRejected("INSERT INTO vehicles (user_id, make, model, registration_number) VALUES ("
                + driverId + ", 'MG', 'ZS EV', 'KA01AB1234')");
        jdbc.update("INSERT INTO vehicles (user_id, make, model, registration_number, deleted_at)"
                + " VALUES (?, 'MG', 'ZS EV', 'KA01AB1234', NOW(6))", driverId);
        jdbc.update("INSERT INTO vehicles (user_id, make, model, registration_number) VALUES (?, 'MG', 'ZS EV', 'KA01AB1234')",
                hostUserId);
    }

    @Test
    void hostOnboardingStatesAndDetailsAreConstrained() {
        long applicant = insertUser("applicant@example.com");
        jdbc.update("INSERT INTO host_profiles (user_id, display_name) VALUES (?, 'Asha')", applicant);
        long draftId = lastId();
        assertThat(jdbc.queryForObject("SELECT CONCAT(status, '/', host_type) FROM host_profiles WHERE id = ?",
                String.class, draftId)).isEqualTo("DRAFT/INDIVIDUAL");
        String where = " WHERE id = " + draftId;
        assertRejected("UPDATE host_profiles SET status = 'ACTIVE'" + where);
        assertRejected("UPDATE host_profiles SET status = 'SUBMITTED', submitted_at = NOW(6)" + where);
        assertRejected("UPDATE host_profiles SET status = 'REJECTED', submitted_at = NOW(6)" + where);
        assertRejected("UPDATE host_profiles SET legal_name = 'Shop Pvt Ltd'" + where);
        assertRejected("UPDATE host_profiles SET host_type = 'BUSINESS', gstin = '29abcde1234f1z5'" + where);
        assertRejected("UPDATE host_profiles SET payout_account_number_enc = x'0102'" + where);
        jdbc.update("UPDATE host_profiles SET host_type = 'BUSINESS', legal_name = 'Asha EV Pvt Ltd',"
                + " gstin = '29ABCDE1234F1Z5', terms_accepted_at = NOW(6), agreement_version = '2026-12-01',"
                + " status = 'SUBMITTED', submitted_at = NOW(6)" + where);
        assertRejected("UPDATE host_profiles SET status = 'VERIFIED'" + where);

        // The host address must be one of the host's own addresses.
        jdbc.update("INSERT INTO addresses (user_id, address_type, line1, city, postal_code) VALUES (?, 'HOME', 'x',"
                + " 'Pune', '411001')", driverId);
        long driversAddress = lastId();
        assertRejected("UPDATE host_profiles SET address_id = " + driversAddress + where);
        jdbc.update("INSERT INTO addresses (user_id, address_type, line1, city, postal_code) VALUES (?, 'BILLING',"
                + " 'y', 'Pune', '411001')", applicant);
        jdbc.update("UPDATE host_profiles SET address_id = ?" + where, lastId());

        jdbc.update("INSERT INTO host_verifications (host_profile_id, verification_type, document_type,"
                + " document_last4, submitted_at) VALUES (?, 'BUSINESS_REGISTRATION', 'GST_CERTIFICATE', '1Z55',"
                + " NOW(6))", draftId);
        long check = lastId();
        assertRejected("UPDATE host_verifications SET document_last4 = '12345' WHERE id = " + check);
        assertRejected("UPDATE host_verifications SET document_storage_key = 'k' WHERE id = " + check);
        assertRejected("UPDATE host_verifications SET document_storage_key = 'k', document_content_type = 'text/html'"
                + " WHERE id = " + check);
        jdbc.update("INSERT INTO terms_acceptances (user_id, document_type, document_version, accepted_at)"
                + " VALUES (?, 'HOST_AGREEMENT', '2026-12-01', NOW(6))", applicant);
    }

    @Test
    void invalidPhoneAndJsonPayloadsAreRejected() {
        assertRejected("UPDATE user_profiles SET phone_e164 = '98765' WHERE user_id = " + driverId);
        assertRejected("INSERT INTO notifications (user_id, channel, template_code, payload) VALUES ("
                + driverId + ", 'EMAIL', 'X', JSON_ARRAY(1))");
    }

    // ---------------------------------------------------------------- helpers

    private long insertUser(String email) {
        jdbc.update("INSERT INTO users (email, password_hash, status, email_verified_at) VALUES (?, 'x', 'ACTIVE', NOW(6))",
                email);
        return lastId();
    }

    private long insertBooking(String reference, String start, String end, String idempotencyKey) {
        jdbc.update("""
                INSERT INTO bookings (reference, charger_id, driver_user_id, vehicle_id, connector_type, vehicle_label,
                                      start_at, end_at, currency, total_amount, charger_pricing_id, commission_rule_id,
                                      cancel_full_refund_min_hours, cancel_partial_refund_min_hours,
                                      cancel_partial_refund_percent, idempotency_key)
                VALUES (?, ?, ?, ?, 'TYPE_2', 'Tata Nexon EV', ?, ?, 'INR', 160.00, ?, ?, 24, 2, 50.00, ?)""",
                reference, chargerId, driverId, vehicleId, start, end, pricingId, commissionRuleId, idempotencyKey);
        return lastId();
    }

    private long lastId() {
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private String setting(String key) {
        return jdbc.queryForObject("SELECT setting_value FROM system_settings WHERE setting_key = ?", String.class, key);
    }

    private List<String> columnsOf(String table) {
        return jdbc.queryForList("""
                SELECT column_name FROM information_schema.columns
                 WHERE table_schema = DATABASE() AND table_name = ?""", String.class, table);
    }

    private void assertRejected(String sql) {
        assertThatThrownBy(() -> jdbc.update(sql)).as(sql).isInstanceOf(DataAccessException.class);
    }
}
