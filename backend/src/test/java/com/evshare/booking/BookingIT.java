package com.evshare.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.payment.PaymentGateway;
import com.evshare.payment.PaymentGateway.PaymentProof;
import com.evshare.payment.PaymentGateway.RefundResult;
import com.evshare.payment.RefundStatus;
import com.evshare.security.CurrentUser;
import com.evshare.user.RoleCode;
import com.evshare.user.UserStatus;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Booking engine against MySQL 8.4: rules, payment, refunds, expiry, views and the HTTP API. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class BookingIT extends BookingItSupport {

    @LocalServerPort
    int port;

    @MockitoSpyBean
    PaymentGateway spy;

    final JsonMapper json = JsonMapper.builder().build();
    final HttpClient client = HttpClient.newHttpClient();

    // ------------------------------------------------------------ creating

    @Test
    void bookingStoresServerPriceHoldPolicyAndHistory() {
        jdbc.update("UPDATE charger_pricing SET minimum_price = 150.00 WHERE charger_id = ?", charger);
        Driver d = driver();
        long id = book(d, "10:00", 90);
        Map<String, Object> row = jdbc.queryForMap("SELECT b.*, r.scope FROM bookings b JOIN commission_rules r"
                + " ON r.id = b.commission_rule_id WHERE b.id = ?", id);
        assertThat(row.get("total_amount")).isEqualTo(new BigDecimal("150.00"));
        assertThat(row.get("connector_type")).isEqualTo("TYPE_2");
        assertThat(row.get("vehicle_label")).isEqualTo("Tata Nexon EV");
        assertThat(row.get("scope")).isEqualTo("GLOBAL");
        assertThat((String) row.get("reference")).matches("EVS-[A-HJ-NP-Z2-9]{6}");
        assertThat(jdbc.queryForObject("SELECT SUM(amount) FROM booking_price_items WHERE booking_id = ?",
                BigDecimal.class, id)).isEqualByComparingTo("150.00");
        assertThat(jdbc.queryForObject("SELECT TIMESTAMPDIFF(SECOND, created_at, expires_at) FROM booking_holds"
                + " WHERE booking_id = ?", Integer.class, id)).isEqualTo(600);
        assertThat(history(id)).isEqualTo("PENDING_PAYMENT");

        // A later price change does not touch the booking, and the policy is a snapshot too.
        jdbc.update("UPDATE charger_pricing SET hourly_rate = 500 WHERE charger_id = ?", charger);
        BookingDetail detail = views.driverDetail(d.id(), reference(id));
        assertThat(detail.booking().totalAmount()).isEqualByComparingTo("150.00");
        assertThat(detail.cancellationPolicy().fullRefundMinHours()).isEqualTo(24);
        assertThat(detail.payBefore()).isNotNull();
    }

    @Test
    void theMostSpecificCommissionRuleIsStored() {
        jdbc.update("INSERT INTO commission_rules (scope, host_profile_id, rate_percent, effective_from)"
                + " VALUES ('HOST', ?, 10.00, '2026-06-01')", hostProfile);
        long id = book(driver(), "10:00", 60);
        assertThat(jdbc.queryForObject("SELECT r.rate_percent FROM bookings b JOIN commission_rules r"
                + " ON r.id = b.commission_rule_id WHERE b.id = ?", BigDecimal.class, id)).isEqualByComparingTo("10");
    }

    @Test
    void intervalsAreHalfOpen() {
        book(driver(), "10:00", 120);
        assertThat(errorOf(() -> book(driver(), "11:30", 60))).isEqualTo(ErrorCode.SLOT_UNAVAILABLE);
        assertThat(errorOf(() -> book(driver(), "09:00", 90))).isEqualTo(ErrorCode.SLOT_UNAVAILABLE);
        assertThat(errorOf(() -> book(driver(), "09:00", 240))).isEqualTo(ErrorCode.SLOT_UNAVAILABLE);
        assertThat(book(driver(), "12:00", 60)).isPositive();
        assertThat(book(driver(), "09:00", 60)).isPositive();
    }

    @ParameterizedTest
    @CsvSource({"10:15, 60, INVALID_TIME_STEP", "10:00, 45, INVALID_TIME_STEP", "10:00, 750, INVALID_DURATION",
            "05:00, 60, OUTSIDE_AVAILABILITY", "20:00, 60, SLOT_BLOCKED", "22:00, 60, TEMPORARILY_CLOSED"})
    void scheduleRulesAreEnforced(String start, int minutes, ErrorCode expected) {
        jdbc.update("UPDATE availability_rules SET start_minute = 360 WHERE charger_id = ?", charger);
        jdbc.update("INSERT INTO charger_blocked_periods (charger_id, block_type, start_at, end_at, created_by_user_id)"
                + " VALUES (?, 'BLOCKED', ?, ?, ?)", charger, utc("20:00"), utc("21:00"), host.id());
        jdbc.update("UPDATE chargers SET closed_from = ? WHERE id = ?", utc("22:00"), charger);
        Driver d = driver();
        assertThat(errorOf(() -> book(d, start, minutes))).isEqualTo(expected);
        assertThat(errorOf(() -> bookings.quote(d.user(), request(d, charger, start, minutes)))).isEqualTo(expected);
        assertThat(count("bookings", "charger_id = ?", charger)).isZero();
    }

    @Test
    void leadTimeAndHorizonAreEnforced() {
        Driver d = driver();
        for (var c : Map.of(-1440L, ErrorCode.LEAD_TIME_TOO_SHORT, 40L * 1440, ErrorCode.BEYOND_BOOKING_HORIZON,
                5_000_000_000L, ErrorCode.BEYOND_BOOKING_HORIZON).entrySet()) {
            BookingRequest request = new BookingRequest(charger, d.vehicle(),
                    at("10:00").minus(Duration.ofDays(3)).plus(Duration.ofMinutes(c.getKey())), 60);
            assertThat(errorOf(() -> bookings.create(d.user(), request, key()))).isEqualTo(c.getValue());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"DRAFT", "SUBMITTED", "UNDER_REVIEW", "APPROVED", "REJECTED", "PAUSED", "SUSPENDED",
            "ARCHIVED", "HOST_SUSPENDED", "ACCOUNT_SUSPENDED"})
    void onlyPublishedApprovedListingsCanBeBooked(String state) {
        switch (state) {
            case "HOST_SUSPENDED" -> jdbc.update("UPDATE host_profiles SET status = 'SUSPENDED', suspended_at = NOW(6)"
                    + " WHERE id = ?", hostProfile);
            case "ACCOUNT_SUSPENDED" -> jdbc.update("UPDATE users SET status = 'SUSPENDED' WHERE id = ?", host.id());
            default -> jdbc.update("UPDATE chargers SET status = ?, published = FALSE, rejection_reason = 'x',"
                    + " suspension_reason = 'x', archived_at = IF(? = 'ARCHIVED', NOW(6), NULL) WHERE id = ?", state,
                    state, charger);
        }
        assertThat(errorOf(() -> book(driver(), "10:00", 60))).isEqualTo(ErrorCode.CHARGER_NOT_AVAILABLE);
    }

    @Test
    void driverVehicleAndLimitsAreChecked() {
        Driver d = driver();
        CurrentUser unverified = new CurrentUser(d.id(), "x", UserStatus.PENDING_VERIFICATION, false, 1,
                Set.of(RoleCode.DRIVER));
        assertThat(errorOf(() -> bookings.create(unverified, request(d, charger, "10:00", 60), key())))
                .isEqualTo(ErrorCode.EMAIL_NOT_VERIFIED);
        Driver hostAsDriver = new Driver(host, vehicle(host.id(), "TYPE_2"));
        assertThat(errorOf(() -> book(hostAsDriver, "10:00", 60))).isEqualTo(ErrorCode.OWN_CHARGER);
        assertThat(errorOf(() -> book(new Driver(d.user(), driver().vehicle()), "10:00", 60)))
                .isEqualTo(ErrorCode.VEHICLE_NOT_FOUND);
        CurrentUser chademo = user(RoleCode.DRIVER);
        assertThat(errorOf(() -> book(new Driver(chademo, vehicle(chademo.id(), "CHADEMO")), "10:00", 60)))
                .isEqualTo(ErrorCode.VEHICLE_INCOMPATIBLE);

        // Two bookings at the same time on different chargers, but not three.
        for (long c : new long[] {charger, charger()}) {
            bookings.create(d.user(), request(d, c, "10:00", 60), key());
        }
        long third = charger();
        assertThat(errorOf(() -> bookings.create(d.user(), request(d, third, "10:30", 60), key())))
                .isEqualTo(ErrorCode.TOO_MANY_OVERLAPPING);
        long id = book(d, "11:00", 60);
        assertThat(errorOf(() -> book(d, "13:00", 60))).isEqualTo(ErrorCode.TOO_MANY_PENDING);
        endHold(id);
        assertThat(book(d, "13:00", 60)).as("an ended hold no longer counts").isPositive();

        jdbc.update("UPDATE user_profiles SET phone_e164 = NULL WHERE user_id = ?", d.id());
        assertThat(errorOf(() -> book(d, "15:00", 60))).isEqualTo(ErrorCode.PHONE_REQUIRED);
    }

    @Test
    void idempotencyKeyReturnsTheSameBookingButNotForAnotherRequest() {
        Driver d = driver();
        String key = key();
        BookingRequest request = request(d, charger, "10:00", 60);
        BookingService.Created first = bookings.create(d.user(), request, key);
        assertThat(first.isNew()).isTrue();
        assertThat(bookings.create(d.user(), request, key)).isEqualTo(new BookingService.Created(first.bookingId(), false));
        assertThat(errorOf(() -> bookings.create(d.user(), request(d, charger, "14:00", 60), key)))
                .isEqualTo(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        // Keys belong to one driver.
        Driver other = driver();
        assertThat(bookings.create(other.user(), request(other, charger, "14:00", 60), key).isNew()).isTrue();
    }

    // ------------------------------------------------------------ holds

    @Test
    void anEndedHoldFreesTheSlotBeforeTheJobRunsAndTheJobExpiresOnlyEndedHolds() {
        long ended = book(driver(), "10:00", 120);
        long running = book(driver(), "14:00", 60);
        endHold(ended);
        long next = book(driver(), "10:00", 120);
        assertThat(status(ended)).isEqualTo("PENDING_PAYMENT");
        bookings.expireHolds();
        bookings.expireHolds();
        assertThat(history(ended)).isEqualTo("PENDING_PAYMENT EXPIRED");
        assertThat(count("booking_holds", "booking_id = ? AND release_reason = 'EXPIRED'", ended)).isEqualTo(1);
        assertThat(status(running)).isEqualTo("PENDING_PAYMENT");
        assertThat(status(next)).isEqualTo("PENDING_PAYMENT");
    }

    // ------------------------------------------------------------ payment

    @Test
    void onlyAVerifiedPaymentConfirms() {
        Driver d = driver();
        long id = book(d, "10:00", 120);
        String ref = reference(id);
        PaymentProof good = order(d, id);
        assertThat(errorOf(() -> payments.verify(d.id(), ref, new PaymentProof(good.orderId(), good.paymentId(), "x"))))
                .isEqualTo(ErrorCode.PAYMENT_VERIFICATION_FAILED);
        // A valid result of another booking, and another driver.
        Driver e = driver();
        PaymentProof foreign = order(e, book(e, "15:00", 30));
        assertThat(errorOf(() -> payments.verify(d.id(), ref, foreign))).isEqualTo(ErrorCode.PAYMENT_VERIFICATION_FAILED);
        assertThat(errorOf(() -> payments.verify(e.id(), ref, good))).isEqualTo(ErrorCode.NOT_FOUND);
        assertThat(status(id)).isEqualTo("PENDING_PAYMENT");

        payments.verify(d.id(), ref, good);
        payments.verify(d.id(), ref, good);
        assertThat(history(id)).isEqualTo("PENDING_PAYMENT CONFIRMED");
        assertThat(count("payments", "booking_id = ? AND status = 'SUCCEEDED' AND amount = 160.00", id)).isEqualTo(1);
        assertThat(count("booking_holds", "booking_id = ? AND release_reason = 'CONFIRMED'", id)).isEqualTo(1);
        assertThat(errorOf(() -> payments.start(d.id(), ref, key()))).isEqualTo(ErrorCode.INVALID_BOOKING_STATE);
        bookings.expireHolds();
        assertThat(status(id)).isEqualTo("CONFIRMED");
    }

    @Test
    void aPaymentOfAnotherAmountIsFlaggedAndConfirmsNothing() {
        Driver d = driver();
        long id = book(d, "10:00", 120);
        order(d, id);
        // The provider reports one rupee for this booking's order.
        String cheap = gateway.createOrder("EVS-X", new BigDecimal("1.00"), "INR", "k");
        jdbc.update("UPDATE payments SET provider_order_id = ? WHERE booking_id = ?", cheap, id);
        Map<String, String> c = gateway.checkout(cheap);
        PaymentProof proof = new PaymentProof(cheap, c.get("testPaymentId"), c.get("testSignature"));
        assertThat(errorOf(() -> payments.verify(d.id(), reference(id), proof)))
                .isEqualTo(ErrorCode.PAYMENT_AMOUNT_MISMATCH);
        assertThat(status(id)).isEqualTo("PENDING_PAYMENT");
        assertThat(count("payments", "booking_id = ? AND status = 'FLAGGED'", id)).isEqualTo(1);
        assertThat(errorOf(() -> payments.start(d.id(), reference(id), key())))
                .as("no second charge while the first is reviewed").isEqualTo(ErrorCode.PAYMENT_AMOUNT_MISMATCH);
    }

    @Test
    void latePaymentConfirmsIfTheSlotIsFreeOtherwiseIsRefunded() {
        Driver d = driver();
        long free = book(d, "10:00", 120);
        PaymentProof freeProof = order(d, free);
        endHold(free);
        assertThat(errorOf(() -> payments.start(d.id(), reference(free), key()))).isEqualTo(ErrorCode.BOOKING_HOLD_EXPIRED);
        bookings.expireHolds();
        payments.verify(d.id(), reference(free), freeProof);
        assertThat(history(free)).isEqualTo("PENDING_PAYMENT EXPIRED CONFIRMED");

        long taken = book(d, "14:00", 120);
        PaymentProof takenProof = order(d, taken);
        endHold(taken);
        long winner = book(driver(), "15:00", 120);
        payments.verify(d.id(), reference(taken), takenProof);
        assertThat(history(taken)).isEqualTo("PENDING_PAYMENT EXPIRED REFUND_PENDING REFUNDED");
        assertThat(refundOf(taken)).isEqualTo("160.00 100.00 LATE_PAYMENT SUCCEEDED");
        assertThat(status(winner)).isEqualTo("PENDING_PAYMENT");

        // The host closed the charger after the hold ended.
        long closed = book(d, "19:00", 60);
        PaymentProof closedProof = order(d, closed);
        endHold(closed);
        jdbc.update("UPDATE chargers SET closed_from = ? WHERE id = ?", utc("19:00"), charger);
        payments.verify(d.id(), reference(closed), closedProof);
        assertThat(status(closed)).isEqualTo("REFUNDED");
    }

    @Test
    void paymentAfterCancellationIsRefundedInFull() {
        Driver d = driver();
        long id = book(d, "10:00", 120);
        PaymentProof proof = order(d, id);
        cancellations.cancelByDriver(d.id(), reference(id), null);
        assertThat(status(id)).isEqualTo("CANCELLED");
        payments.verify(d.id(), reference(id), proof);
        assertThat(history(id)).isEqualTo("PENDING_PAYMENT CANCELLED REFUND_PENDING REFUNDED");
        assertThat(refundOf(id)).isEqualTo("160.00 100.00 LATE_PAYMENT SUCCEEDED");
    }

    // ------------------------------------------------------------ cancellation

    @ParameterizedTest(name = "{0} min before the start")
    @CsvSource({"1470, 160.00, 100.00", "1380, 80.00, 50.00", "125, 80.00, 50.00", "30, 0.00, 0.00"})
    void driverCancellationFollowsThePolicyAndThePreview(long minutesBefore, String amount, String percent) {
        Driver d = driver();
        long id = book(d, "10:00", 120);
        pay(d, id);
        startsIn(id, Duration.ofMinutes(minutesBefore));
        // Changed settings apply to new bookings only.
        jdbc.update("UPDATE system_settings SET setting_value = '48' WHERE setting_key = 'cancellation.full_refund_min_hours'");
        try {
            CancellationPreview preview = cancellations.preview(d.id(), reference(id));
            assertThat(preview.refundAmount()).isEqualByComparingTo(amount);
            assertThat(preview.refundPercent()).isEqualByComparingTo(percent);
            cancellations.cancelByDriver(d.id(), reference(id), "Plans changed");
            cancellations.cancelByDriver(d.id(), reference(id), "Again");
        } finally {
            jdbc.update("UPDATE system_settings SET setting_value = '24' WHERE setting_key = 'cancellation.full_refund_min_hours'");
        }
        if (amount.equals("0.00")) {
            assertThat(history(id)).isEqualTo("PENDING_PAYMENT CONFIRMED CANCELLED");
            assertThat(refundOf(id)).isNull();
        } else {
            assertThat(history(id)).isEqualTo("PENDING_PAYMENT CONFIRMED CANCELLED REFUND_PENDING REFUNDED");
            assertThat(refundOf(id)).isEqualTo(amount + " " + percent + " DRIVER_CANCELLATION SUCCEEDED");
        }
        assertThat(views.driverDetail(d.id(), reference(id)).cancellation().reason()).isEqualTo("Plans changed");
    }

    @Test
    void cancellingFreesTheSlotAndIsRefusedAfterTheStart() {
        Driver d = driver();
        long id = book(d, "10:00", 120);
        pay(d, id);
        cancellations.cancelByDriver(d.id(), reference(id), null);
        long next = book(d, "10:00", 120);
        pay(d, next);
        startsIn(next, Duration.ofMinutes(-45));
        assertThat(errorOf(() -> cancellations.cancelByDriver(d.id(), reference(next), null)))
                .isEqualTo(ErrorCode.CANCELLATION_NOT_ALLOWED);
        assertThat(errorOf(() -> cancellations.preview(d.id(), reference(next))))
                .isEqualTo(ErrorCode.CANCELLATION_NOT_ALLOWED);
        assertThat(errorOf(() -> cancellations.cancelByHost(host.id(), reference(next), "x")))
                .isEqualTo(ErrorCode.CANCELLATION_NOT_ALLOWED);
    }

    @Test
    void hostCancellationAlwaysRefundsEverything() {
        Driver d = driver();
        long id = book(d, "10:00", 120);
        assertThat(errorOf(() -> cancellations.cancelByHost(host.id(), reference(id), "x")))
                .as("unpaid").isEqualTo(ErrorCode.INVALID_BOOKING_STATE);
        pay(d, id);
        startsIn(id, Duration.ofMinutes(30));
        assertThat(errorOf(() -> cancellations.cancelByHost(d.id(), reference(id), "x"))).isEqualTo(ErrorCode.NOT_FOUND);
        cancellations.cancelByHost(host.id(), reference(id), "Power cut");
        assertThat(refundOf(id)).isEqualTo("160.00 100.00 HOST_CANCELLATION SUCCEEDED");
        assertThat(errorOf(() -> cancellations.cancelByDriver(d.id(), reference(id), null)))
                .isEqualTo(ErrorCode.INVALID_BOOKING_STATE);
    }

    @Test
    void aFailedRefundCallKeepsTheCancellationAndIsRetriedWithTheSameKey() {
        Driver d = driver();
        long id = book(d, "10:00", 120);
        pay(d, id);
        doThrow(new ApiException(ErrorCode.PROVIDER_ERROR)).when(spy).refund(anyString(), any(), anyString(), anyString());
        cancellations.cancelByDriver(d.id(), reference(id), null);
        assertThat(history(id)).isEqualTo("PENDING_PAYMENT CONFIRMED CANCELLED REFUND_PENDING");
        String key = refundKey(id);

        doReturn(new RefundResult("rf_1", RefundStatus.SUCCEEDED, null)).when(spy)
                .refund(anyString(), any(), anyString(), org.mockito.ArgumentMatchers.eq(key));
        refunds.retryUnsent();
        assertThat(status(id)).as("first minute belongs to the original request").isEqualTo("REFUND_PENDING");
        jdbc.update("UPDATE refunds SET created_at = created_at - INTERVAL 2 MINUTE");
        refunds.retryUnsent();
        refunds.retryUnsent();
        assertThat(history(id)).isEqualTo("PENDING_PAYMENT CONFIRMED CANCELLED REFUND_PENDING REFUNDED");
        assertThat(refundKey(id)).isEqualTo(key);
    }

    @Test
    void aRefundTheProviderRejectsStaysVisible() {
        Driver d = driver();
        long id = book(d, "10:00", 120);
        pay(d, id);
        doReturn(new RefundResult(null, RefundStatus.FAILED, "declined")).when(spy)
                .refund(anyString(), any(), anyString(), anyString());
        cancellations.cancelByDriver(d.id(), reference(id), null);
        assertThat(status(id)).isEqualTo("REFUND_PENDING");
        assertThat(refundOf(id)).endsWith("FAILED");
    }

    // ------------------------------------------------------------ HTTP

    @Test
    void driverAndHostUseTheApi() throws Exception {
        String driverToken = register();
        long driverId = userId(driverToken);
        jdbc.update("UPDATE user_profiles SET phone_e164 = '+919811111111' WHERE user_id = ?", driverId);
        long vehicle = vehicle(driverId, "TYPE_2");
        String hostToken = register();
        long hostId = userId(hostToken);
        jdbc.update("INSERT INTO user_roles (user_id, role_id) SELECT ?, id FROM roles WHERE code = 'HOST'", hostId);
        jdbc.update("UPDATE user_profiles SET phone_e164 = '+919822222222' WHERE user_id = ?", hostId);
        jdbc.update("UPDATE host_profiles SET user_id = ? WHERE id = ?", hostId, hostProfile);
        jdbc.update("UPDATE addresses SET user_id = ? WHERE user_id = ?", hostId, host.id());

        Map<String, Object> body = new HashMap<>(Map.of("chargerId", charger, "vehicleId", vehicle, "startAt",
                at("10:00").toString(), "durationMinutes", 120, "totalAmount", 1, "price", "0.01"));
        assertThat(send("POST", "/bookings/quote", body, null, null).status).isEqualTo(401);
        Res quote = send("POST", "/bookings/quote", body, driverToken, null);
        assertThat(quote.status).as(quote.raw).isEqualTo(200);
        assertThat(quote.body.get("totalAmount").decimalValue()).isEqualByComparingTo("160");
        assertThat(quote.body.get("localStart").asString()).startsWith(day + "T10:00");
        assertThat(count("bookings", "charger_id = ?", charger)).isZero();

        assertThat(send("POST", "/bookings", body, driverToken, null).raw).contains("Idempotency-Key", "REQUIRED");
        assertThat(send("POST", "/bookings", body, driverToken, "short").status).isEqualTo(400);
        assertThat(send("POST", "/bookings", Map.of("chargerId", charger), driverToken, key()).status).isEqualTo(400);
        String key = key();
        Res created = send("POST", "/bookings", body, driverToken, key);
        assertThat(created.status).as(created.raw).isEqualTo(201);
        String ref = created.body.get("booking").get("reference").asString();
        assertThat(created.body.get("booking").get("totalAmount").decimalValue()).isEqualByComparingTo("160");
        assertThat(send("POST", "/bookings", body, driverToken, key).status).isEqualTo(200);
        Res taken = send("POST", "/bookings", body, driverToken, key());
        assertThat(taken.status).isEqualTo(409);
        assertThat(taken.raw).contains("SLOT_UNAVAILABLE");

        // Nothing private before the booking is paid.
        assertThat(created.raw).doesNotContain("Secret Lane", "4711", "+9198", "site");
        Res hostBefore = send("GET", "/host/bookings/" + ref, null, hostToken, null);
        assertThat(hostBefore.status).as(hostBefore.raw).isEqualTo(200);
        assertThat(hostBefore.raw).doesNotContain("+9198", "KA01AB1234", "Rao");

        Res session = send("POST", "/bookings/" + ref + "/payment", null, driverToken, key());
        assertThat(session.status).as(session.raw).isEqualTo(200);
        Map<String, Object> proof = new HashMap<>(Map.of("orderId", session.body.get("orderId").asString(),
                "paymentId", session.body.get("checkout").get("testPaymentId").asString(), "signature", "forged"));
        assertThat(send("POST", "/bookings/" + ref + "/payment/verify", proof, driverToken, null).status).isEqualTo(400);
        proof.put("signature", session.body.get("checkout").get("testSignature").asString());
        Res paid = send("POST", "/bookings/" + ref + "/payment/verify", proof, driverToken, null);
        assertThat(paid.status).as(paid.raw).isEqualTo(200);
        assertThat(paid.body.get("booking").get("status").asString()).isEqualTo("CONFIRMED");
        assertThat(paid.body.get("site").get("addressLine1").asString()).isEqualTo("12 Secret Lane");
        assertThat(paid.body.get("hostPhone").asString()).isEqualTo("+919822222222");
        assertThat(paid.body.get("statusHistory").size()).isEqualTo(2);
        assertThat(send("GET", "/host/bookings/" + ref, null, hostToken, null).raw)
                .contains("+919811111111", "KA01AB1234").doesNotContain("Rao");

        // History, filters and ownership.
        assertThat(total("/bookings", driverToken)).isEqualTo(1);
        assertThat(total("/bookings?period=UPCOMING&status=CONFIRMED", driverToken)).isEqualTo(1);
        assertThat(total("/bookings?period=PAST", driverToken)).isZero();
        assertThat(total("/bookings?status=CANCELLED&status=EXPIRED", driverToken)).isZero();
        assertThat(send("GET", "/bookings?status=NOPE", null, driverToken, null).status).isEqualTo(400);
        assertThat(total("/bookings", hostToken)).isZero();
        assertThat(total("/host/bookings?chargerId=" + charger, hostToken)).isEqualTo(1);
        assertThat(total("/host/bookings?chargerId=999999", hostToken)).isZero();
        assertThat(send("GET", "/host/bookings", null, driverToken, null).status).isEqualTo(403);
        for (String path : new String[] {"", "/cancellation-preview"}) {
            assertThat(send("GET", "/bookings/" + ref + path, null, hostToken, null).status).isEqualTo(404);
        }
        assertThat(send("POST", "/bookings/" + ref + "/cancel", null, hostToken, null).status).isEqualTo(404);
        assertThat(send("POST", "/host/bookings/" + ref + "/cancel", Map.of("reason", " "), hostToken, null).status)
                .isEqualTo(400);

        Res preview = send("GET", "/bookings/" + ref + "/cancellation-preview", null, driverToken, null);
        assertThat(preview.body.get("refundAmount").decimalValue()).isEqualByComparingTo("160");
        Res cancelled = send("POST", "/bookings/" + ref + "/cancel", null, driverToken, null);
        assertThat(cancelled.status).as(cancelled.raw).isEqualTo(200);
        assertThat(cancelled.body.get("booking").get("status").asString()).isEqualTo("REFUNDED");
        assertThat(cancelled.raw).doesNotContain("Secret Lane", "+9198");
        assertThat(cancelled.body.get("refunds").get(0).get("amount").decimalValue()).isEqualByComparingTo("160");
    }

    // ------------------------------------------------------------ helpers

    private java.time.LocalDateTime utc(String time) {
        return java.time.LocalDateTime.ofInstant(at(time), java.time.ZoneOffset.UTC);
    }

    private String refundOf(long bookingId) {
        return jdbc.query("SELECT r.amount, r.refund_percent, r.reason_code, r.status FROM refunds r"
                + " JOIN payments p ON p.id = r.payment_id WHERE p.booking_id = ?", rs -> rs.next()
                ? rs.getString(1) + " " + rs.getString(2) + " " + rs.getString(3) + " " + rs.getString(4) : null,
                bookingId);
    }

    private String refundKey(long bookingId) {
        return jdbc.queryForObject("SELECT r.idempotency_key FROM refunds r JOIN payments p ON p.id = r.payment_id"
                + " WHERE p.booking_id = ?", String.class, bookingId);
    }

    private String register() throws Exception {
        String email = key() + "@evshare.test";
        Res registered = send("POST", "/auth/register", Map.of("fullName", "Asha Rao", "email", email, "password",
                "charge-me-2027", "acceptTerms", true), null, null);
        assertThat(registered.status).as(registered.raw).isEqualTo(201);
        jdbc.update("UPDATE users SET status = 'ACTIVE', email_verified_at = NOW(6) WHERE email = ?", email);
        Res login = send("POST", "/auth/login", Map.of("email", email, "password", "charge-me-2027"), null, null);
        assertThat(login.status).as(login.raw).isEqualTo(200);
        return login.body.get("accessToken").asString();
    }

    private long userId(String token) throws Exception {
        return send("GET", "/users/me", null, token, null).body.get("id").asLong();
    }

    private int total(String path, String token) throws Exception {
        Res res = send("GET", path, null, token, null);
        assertThat(res.status).as(res.raw).isEqualTo(200);
        return res.body.get("totalItems").asInt();
    }

    record Res(int status, JsonNode body, String raw) {
    }

    private Res send(String method, String path, Object body, String token, String idempotencyKey) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1" + path))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                .header("Content-Type", "application/json").header("Origin", "http://localhost:5173");
        if (token != null) {
            b.header("Authorization", "Bearer " + token);
        }
        if (idempotencyKey != null) {
            b.header("Idempotency-Key", idempotencyKey);
        }
        HttpResponse<String> r = client.send(b.build(), HttpResponse.BodyHandlers.ofString());
        return new Res(r.statusCode(), r.body().isBlank() ? null : json.readTree(r.body()), r.body());
    }
}
