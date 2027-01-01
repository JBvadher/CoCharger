package com.evshare.booking;

import static org.assertj.core.api.Assertions.assertThat;

import com.evshare.auth.AuthTestTokens;
import com.evshare.common.error.ErrorCode;
import com.evshare.earnings.HostEarnings;
import com.evshare.payment.PaymentGateway.PaymentProof;
import com.evshare.payment.ReconciliationTestAccess;
import com.evshare.security.CurrentUser;
import com.evshare.user.RoleCode;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;

/**
 * Money from the checkout to the payout against MySQL 8.4, with the real Razorpay adapter talking
 * HTTP to {@link RazorpayStub}: successful, failed, duplicate and forged events, refunds, ledger,
 * earnings, payouts, reconciliation and the APIs. After every test the ledger must balance.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class RazorpayPaymentsIT extends BookingItSupport {

    static final RazorpayStub razorpay = new RazorpayStub();

    @DynamicPropertySource
    static void provider(DynamicPropertyRegistry registry) {
        registry.add("app.payment.provider", () -> "razorpay");
        registry.add("app.payment.key-id", () -> RazorpayStub.KEY_ID);
        registry.add("app.payment.key-secret", () -> RazorpayStub.KEY_SECRET);
        registry.add("app.payment.webhook-secret", () -> RazorpayStub.WEBHOOK_SECRET);
        registry.add("app.payment.api-base-url", razorpay::url);
    }

    @LocalServerPort
    int port;
    @Autowired
    ApplicationContext context;
    @Autowired
    HostEarnings earnings;

    final HttpClient client = HttpClient.newHttpClient();

    @BeforeEach
    void cleanProvider() {
        razorpay.mode = "processed";
        jdbc.update("DELETE FROM reconciliation_issues");
    }

    /** Whatever happened, debits equal credits and every host is owed exactly their unpaid earnings. */
    @AfterEach
    void booksBalance() {
        razorpay.mode = "processed";
        reconcile();
        assertThat(jdbc.queryForList("SELECT CONCAT(subject, ' ', detail) FROM reconciliation_issues"
                + " WHERE status = 'OPEN' AND issue_type IN ('LEDGER_MISMATCH', 'BOOKING_NOT_PAID')", String.class)).isEmpty();
    }

    // ------------------------------------------------------------ success

    @Test
    void aVerifiedCheckoutConfirmsAndSplitsTheMoney() {
        Driver d = driver();
        long id = book(d, "10:00", 120);
        PaymentSession session = start(d, id);
        assertThat(session.provider()).isEqualTo("RAZORPAY");
        assertThat(session.checkout()).isEqualTo(Map.of("keyId", RazorpayStub.KEY_ID));
        assertThat(razorpay.orders.get(session.orderId())).containsEntry("amount", 16000L)
                .containsEntry("receipt", "booking-" + reference(id));
        assertThat(start(d, id).orderId()).as("one order per booking").isEqualTo(session.orderId());
        assertThat(status(id)).as("an order is not a payment").isEqualTo("PENDING_PAYMENT");

        PaymentProof proof = paid(session.orderId(), "captured", 16000);
        payments.verify(d.id(), reference(id), proof);
        payments.verify(d.id(), reference(id), proof);
        assertThat(history(id)).isEqualTo("PENDING_PAYMENT CONFIRMED");
        assertThat(earningsOf(id)).containsExactly("BOOKING_PAYMENT 160.00 19.20 140.80 PENDING");
        assertThat(ledgerOf(id)).containsExactly("PAYMENT_CAPTURED PROVIDER_CLEARING DEBIT 160.00",
                "PAYMENT_CAPTURED HOST_PAYABLE CREDIT 140.80", "PAYMENT_CAPTURED PLATFORM_COMMISSION CREDIT 19.20");
    }

    @Test
    void anAuthorisedPaymentIsCapturedBeforeItConfirms() {
        Driver d = driver();
        long id = book(d, "10:00", 60);
        PaymentProof proof = paid(start(d, id).orderId(), "authorized", 8000);
        payments.verify(d.id(), reference(id), proof);
        assertThat(status(id)).isEqualTo("CONFIRMED");
        assertThat(razorpay.payments.get(proof.paymentId())).containsEntry("status", "captured");
    }

    @Test
    void theWebhookConfirmsWhenTheBrowserNeverReturns() throws Exception {
        Driver d = driver();
        long id = book(d, "10:00", 120);
        String payment = razorpay.pay(start(d, id).orderId(), "captured", 16000);
        assertThat(webhook(razorpay.paymentEvent("payment.captured", payment), key())).isEqualTo(200);
        assertThat(history(id)).isEqualTo("PENDING_PAYMENT CONFIRMED");
        assertThat(count("payments", "booking_id = ? AND verification_source = 'WEBHOOK' AND method = 'card'", id))
                .isEqualTo(1);
        // Nothing about the card or the person is kept.
        assertThat(jdbc.queryForList("SELECT * FROM payments WHERE booking_id = ?", id).toString()
                + jdbc.queryForList("SELECT * FROM payment_webhook_events")).doesNotContain("1111", "Visa", "Cardholder",
                "asha.card", "+9199");
    }

    // ------------------------------------------------------------ failure

    @Test
    void aFailedAttemptConfirmsNothingAndTheSameOrderCanBePaidAgain() throws Exception {
        Driver d = driver();
        long id = book(d, "10:00", 120);
        String order = start(d, id).orderId();
        PaymentProof failed = paid(order, "failed", 16000);
        assertThat(errorOf(() -> payments.verify(d.id(), reference(id), failed)))
                .as("a correct signature over a failed payment").isEqualTo(ErrorCode.PAYMENT_VERIFICATION_FAILED);
        String event = razorpay.paymentEvent("payment.failed", failed.paymentId());
        assertThat(webhook(event, key())).isEqualTo(200);
        assertThat(status(id)).isEqualTo("PENDING_PAYMENT");
        assertThat(jdbc.queryForMap("SELECT status, failure_code, failure_reason FROM payments WHERE booking_id = ?", id))
                .isEqualTo(Map.of("status", "FAILED", "failure_code", "payment_failed", "failure_reason",
                        "Payment was declined by the bank"));
        assertThat(ledgerOf(id)).isEmpty();
        assertThat(earningsOf(id)).isEmpty();

        assertThat(start(d, id).orderId()).isEqualTo(order);
        payments.verify(d.id(), reference(id), paid(order, "captured", 16000));
        assertThat(webhook(event, key())).as("the old failure arrives again, late").isEqualTo(200);
        assertThat(status(id)).isEqualTo("CONFIRMED");
        assertThat(count("payments", "booking_id = ? AND status = 'SUCCEEDED' AND failure_reason IS NULL", id)).isEqualTo(1);
    }

    @Test
    void aProviderThatIsDownChangesNothing() {
        Driver d = driver();
        long id = book(d, "10:00", 120);
        razorpay.mode = "down";
        assertThat(errorOf(() -> start(d, id))).isEqualTo(ErrorCode.PROVIDER_ERROR);
        razorpay.mode = "processed";
        PaymentProof proof = paid(start(d, id).orderId(), "captured", 16000);
        razorpay.mode = "down";
        assertThat(errorOf(() -> payments.verify(d.id(), reference(id), proof))).isEqualTo(ErrorCode.PROVIDER_ERROR);
        assertThat(status(id)).isEqualTo("PENDING_PAYMENT");
    }

    // ------------------------------------------------------------ duplicates

    @Test
    void repeatedAndParallelEventsCountOnce() throws Exception {
        Driver d = driver();
        long id = book(d, "10:00", 120);
        PaymentProof proof = paid(start(d, id).orderId(), "captured", 16000);
        String captured = razorpay.paymentEvent("payment.captured", proof.paymentId());
        String orderPaid = razorpay.paymentEvent("order.paid", proof.paymentId());
        String eventId = key();
        List<Callable<Object>> calls = List.of(() -> webhook(captured, eventId), () -> webhook(captured, eventId),
                () -> webhook(captured, eventId), () -> webhook(orderPaid, key()), () -> webhook(captured, null), () -> {
                    payments.verify(d.id(), reference(id), proof);
                    return 200;
                });
        try (var pool = Executors.newFixedThreadPool(calls.size())) {
            for (Future<Object> result : pool.invokeAll(calls)) {
                assertThat(result.get()).isEqualTo(200);
            }
        }
        assertThat(webhook(captured, eventId)).isEqualTo(200);
        assertThat(history(id)).isEqualTo("PENDING_PAYMENT CONFIRMED");
        assertThat(earningsOf(id)).hasSize(1);
        assertThat(ledgerOf(id)).hasSize(3);
        assertThat(jdbc.queryForMap("SELECT status, attempts FROM payment_webhook_events WHERE event_id = ?", eventId))
                .isEqualTo(Map.of("status", "PROCESSED", "attempts", 4));
    }

    @Test
    void anEventThatCouldNotBeHandledIsHandledWhenItIsSentAgain() throws Exception {
        Driver d = driver();
        long id = book(d, "10:00", 120);
        String payment = razorpay.pay(start(d, id).orderId(), "captured", 16000);
        String event = razorpay.paymentEvent("payment.captured", payment);
        String eventId = key();
        jdbc.execute("RENAME TABLE ledger_entries TO ledger_entries_gone");
        try {
            assertThat(webhook(event, eventId)).isEqualTo(500);
        } finally {
            jdbc.execute("RENAME TABLE ledger_entries_gone TO ledger_entries");
        }
        assertThat(status(id)).as("all or nothing").isEqualTo("PENDING_PAYMENT");
        assertThat(earningsOf(id)).isEmpty();
        assertThat(eventStatus(eventId)).isEqualTo("FAILED");
        assertThat(webhook(event, eventId)).isEqualTo(200);
        assertThat(eventStatus(eventId)).isEqualTo("PROCESSED");
        assertThat(status(id)).isEqualTo("CONFIRMED");
    }

    @Test
    void aSecondCaptureOfAPaidOrderIsReported() throws Exception {
        Driver d = driver();
        long id = book(d, "10:00", 120);
        String order = start(d, id).orderId();
        payments.verify(d.id(), reference(id), paid(order, "captured", 16000));
        String second = razorpay.pay(order, "captured", 16000);
        assertThat(webhook(razorpay.paymentEvent("payment.captured", second), key())).isEqualTo(200);
        assertThat(openIssues()).containsExactly("DUPLICATE_CAPTURE");
        assertThat(earningsOf(id)).hasSize(1);
    }

    // ------------------------------------------------------------ forgery

    @ParameterizedTest
    @ValueSource(strings = {"none", "garbage", "wrong-secret", "key-secret", "changed-body"})
    void forgedWebhooksAreRejectedAndLeaveNoTrace(String kind) throws Exception {
        Driver d = driver();
        long id = book(d, "10:00", 120);
        String payment = razorpay.pay(start(d, id).orderId(), "captured", 16000);
        String body = razorpay.paymentEvent("payment.captured", payment);
        String signature = switch (kind) {
            case "none" -> null;
            case "garbage" -> "not-a-signature";
            case "wrong-secret" -> RazorpayStub.hmac("guessed-secret-123", body);
            case "key-secret" -> RazorpayStub.hmac(RazorpayStub.KEY_SECRET, body);
            default -> RazorpayStub.hmac(RazorpayStub.WEBHOOK_SECRET, body.replace("captured", "failed"));
        };
        String eventId = key();
        assertThat(post("/webhooks/razorpay", body, signature, eventId).statusCode()).isEqualTo(400);
        assertThat(status(id)).isEqualTo("PENDING_PAYMENT");
        assertThat(count("payment_webhook_events", "event_id = ?", eventId)).isZero();
        // The forged request did not use up the event id.
        assertThat(webhook(body, eventId)).isEqualTo(200);
        assertThat(status(id)).isEqualTo("CONFIRMED");
    }

    @Test
    void forgedCheckoutResultsAreRejected() {
        Driver d = driver();
        long id = book(d, "10:00", 120);
        String order = start(d, id).orderId();
        PaymentProof real = paid(order, "captured", 16000);
        // Signed with a guessed secret; a payment of another order; an id that would change the API path.
        Driver other = driver();
        PaymentProof foreign = paid(start(other, book(other, "15:00", 30)).orderId(), "captured", 4000);
        for (PaymentProof forged : List.of(
                new PaymentProof(order, real.paymentId(), RazorpayStub.hmac("guess", order + "|" + real.paymentId())),
                new PaymentProof(order, foreign.paymentId(), foreign.signature()),
                new PaymentProof(order, foreign.paymentId(), razorpay.checkoutSignature(order, foreign.paymentId())),
                new PaymentProof(order, "../orders", razorpay.checkoutSignature(order, "../orders")), foreign)) {
            assertThat(errorOf(() -> payments.verify(d.id(), reference(id), forged)))
                    .isEqualTo(ErrorCode.PAYMENT_VERIFICATION_FAILED);
        }
        assertThat(status(id)).isEqualTo("PENDING_PAYMENT");
        assertThat(ledgerOf(id)).isEmpty();
    }

    @Test
    void unknownProvidersOrdersAndHugeBodiesAreHandled() throws Exception {
        String stranger = razorpay.pay("order_SomebodyElse", "captured", 100);
        String event = razorpay.paymentEvent("payment.captured", stranger);
        String eventId = key();
        assertThat(webhook(event, eventId)).as("another system on the same account").isEqualTo(200);
        assertThat(eventStatus(eventId)).isEqualTo("IGNORED");
        String other = key();
        assertThat(webhook(razorpay.paymentEvent("payment.dispute.created", stranger), other)).isEqualTo(200);
        assertThat(eventStatus(other)).isEqualTo("IGNORED");
        assertThat(post("/webhooks/stripe", event, RazorpayStub.hmac(RazorpayStub.WEBHOOK_SECRET, event), key())
                .statusCode()).isEqualTo(404);
        String huge = "x".repeat(300 * 1024);
        assertThat(post("/webhooks/razorpay", huge, RazorpayStub.hmac(RazorpayStub.WEBHOOK_SECRET, huge), key())
                .statusCode()).isEqualTo(413);
    }

    // ------------------------------------------------------------ wrong amount

    @Test
    void aWrongAmountIsFlaggedAndAnAdminReturnsIt() throws Exception {
        Driver d = driver();
        long id = book(d, "10:00", 120);
        String cheap = razorpay.pay(start(d, id).orderId(), "captured", 100);
        assertThat(webhook(razorpay.paymentEvent("payment.captured", cheap), key())).isEqualTo(200);
        assertThat(status(id)).isEqualTo("PENDING_PAYMENT");
        assertThat(openIssues()).containsExactly("AMOUNT_MISMATCH");
        assertThat(ledgerOf(id)).containsExactly("PAYMENT_CAPTURED PROVIDER_CLEARING DEBIT 1.00",
                "PAYMENT_CAPTURED DRIVER_REFUNDABLE CREDIT 1.00");
        assertThat(earningsOf(id)).isEmpty();

        String admin = token(user(RoleCode.ADMIN));
        long payment = jdbc.queryForObject("SELECT id FROM payments WHERE booking_id = ?", Long.class, id);
        assertThat(api("POST", "/admin/payments/" + payment + "/refund", Map.of("reason", " "), admin).status()).isEqualTo(400);
        Res refunded = api("POST", "/admin/payments/" + payment + "/refund", Map.of("reason", "Wrong amount"), admin);
        assertThat(refunded.status()).as(refunded.raw()).isEqualTo(200);
        assertThat(refunded.body().get("refunds").get(0).get("amount").decimalValue()).isEqualByComparingTo("1");
        assertThat(refunded.body().get("ledger").size()).isEqualTo(4);
        assertThat(api("POST", "/admin/payments/" + payment + "/refund", Map.of("reason", "Again"), admin).status())
                .isEqualTo(409);
        assertThat(count("admin_audit_logs", "action = 'PAYMENT_REFUNDED' AND target_id = ?", payment)).isEqualTo(1);
    }

    // ------------------------------------------------------------ refunds

    @Test
    void aLatePaymentIsReturnedWithoutEarnings() {
        Driver d = driver();
        long id = book(d, "10:00", 120);
        PaymentProof proof = paid(start(d, id).orderId(), "captured", 16000);
        endHold(id);
        book(driver(), "10:00", 120);
        payments.verify(d.id(), reference(id), proof);
        assertThat(status(id)).isEqualTo("REFUNDED");
        assertThat(earningsOf(id)).isEmpty();
        assertThat(ledgerOf(id)).endsWith("REFUND_COMPLETED DRIVER_REFUNDABLE DEBIT 160.00",
                "REFUND_COMPLETED PROVIDER_CLEARING CREDIT 160.00");
    }

    @Test
    void aFullRefundReversesTheEarningsOnceTheProviderHasFinished() throws Exception {
        Driver d = driver();
        long id = paidBooking(d, "10:00");
        razorpay.mode = "pending";
        cancellations.cancelByDriver(d.id(), reference(id), null);
        assertThat(status(id)).isEqualTo("REFUND_PENDING");
        assertThat(refund(id, "status")).isEqualTo("PROCESSING");
        assertThat(earningsOf(id)).as("not before the refund is done").hasSize(1);
        String event = razorpay.refundEvent("refund.processed", refund(id, "provider_refund_id"), "processed");
        assertThat(webhook(event, key())).isEqualTo(200);
        assertThat(webhook(event, key())).isEqualTo(200);
        assertThat(webhook(razorpay.refundEvent("refund.failed", refund(id, "provider_refund_id"), "failed"), key()))
                .as("out of order").isEqualTo(200);
        assertThat(status(id)).isEqualTo("REFUNDED");
        assertThat(refund(id, "status")).isEqualTo("SUCCEEDED");
        assertThat(earningsOf(id)).containsExactly("BOOKING_PAYMENT 160.00 19.20 140.80 REVERSED",
                "REFUND_ADJUSTMENT -160.00 -19.20 -140.80 REVERSED");
    }

    @Test
    void afterAPartialRefundTheHostKeepsTheShareOfWhatIsLeft() {
        Driver d = driver();
        long id = paidBooking(d, "10:00");
        startsIn(id, Duration.ofHours(10));
        cancellations.cancelByDriver(d.id(), reference(id), null);
        assertThat(earningsOf(id)).containsExactly("BOOKING_PAYMENT 160.00 19.20 140.80 PENDING",
                "REFUND_ADJUSTMENT -80.00 -9.60 -70.40 PENDING");
        earnings.release();
        assertThat(earningsOf(id)).allMatch(e -> e.endsWith("PENDING"));
        holdPeriodOver(id);
        earnings.release();
        assertThat(earningsOf(id)).allMatch(e -> e.endsWith("AVAILABLE"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"reject", "failed"})
    void aFailedRefundIsReportedAndRetriedByAnAdmin(String how) throws Exception {
        Driver d = driver();
        long id = paidBooking(d, "10:00");
        razorpay.mode = how;
        cancellations.cancelByDriver(d.id(), reference(id), null);
        assertThat(status(id)).isEqualTo("REFUND_PENDING");
        assertThat(refund(id, "status")).isEqualTo("FAILED");
        assertThat(openIssues()).containsExactly("REFUND_FAILED");
        holdPeriodOver(id);
        earnings.release();
        assertThat(earningsOf(id)).as("the driver's money is not paid to the host").allMatch(e -> e.endsWith("PENDING"));

        razorpay.mode = "processed";
        String admin = token(user(RoleCode.ADMIN));
        assertThat(api("GET", "/admin/payments?refundStatus=FAILED", null, admin).raw()).contains(reference(id));
        String path = "/admin/refunds/" + refund(id, "id") + "/retry";
        Res retried = api("POST", path, Map.of("reason", "Balance topped up"), admin);
        assertThat(retried.status()).as(retried.raw()).isEqualTo(200);
        assertThat(status(id)).isEqualTo("REFUNDED");
        assertThat(api("POST", path, Map.of("reason", "Twice"), admin).status()).isEqualTo(409);
        assertThat(count("refunds r JOIN payments p ON p.id = r.payment_id",
                "p.booking_id = ? AND r.status = 'SUCCEEDED'", id)).isEqualTo(1);
        assertThat(api("GET", "/admin/payments?refundStatus=FAILED", null, admin).raw()).doesNotContain(reference(id));
    }

    // ------------------------------------------------------------ payouts and dashboards

    @Test
    void earningsAreReleasedPaidOnceAndShownToTheirHostOnly() throws Exception {
        Driver d = driver();
        long first = paidBooking(d, "10:00");
        long second = paidBooking(d, "14:00");
        long open = paidBooking(d, "18:00");
        assertThat(bookings.completeEnded()).as("nothing has ended").isZero();
        for (long id : new long[] {first, second}) {
            startsIn(id, Duration.ofHours(id == first ? -3 : -6));
        }
        assertThat(bookings.completeEnded()).isEqualTo(2);
        assertThat(history(first)).isEqualTo("PENDING_PAYMENT CONFIRMED COMPLETED");
        earnings.release();
        assertThat(earningsOf(first)).containsExactly("BOOKING_PAYMENT 160.00 19.20 140.80 PENDING");
        holdPeriodOver(first);
        holdPeriodOver(second);
        earnings.release();

        CurrentUser adminUser = user(RoleCode.ADMIN);
        String admin = token(adminUser);
        String hostToken = token(host);
        Res due = api("GET", "/admin/payouts/due/" + hostProfile, null, admin);
        assertThat(due.status()).as(due.raw()).isEqualTo(200);
        assertThat(due.body().get("amount").decimalValue()).isEqualByComparingTo("281.60");
        assertThat(api("GET", "/admin/payouts/due", null, admin).raw()).contains("\"hostProfileId\":" + hostProfile);
        List<Long> ids = due.body().get("earnings").valueStream().map(e -> e.get("id").asLong()).toList();
        assertThat(ids).hasSize(2);

        Map<String, Object> body = new HashMap<>(Map.of("hostProfileId", hostProfile, "earningIds", ids, "amount",
                "281.00", "method", "BANK_TRANSFER", "externalReference", "UTR-1", "paidAt", "2027-01-01T00:00:00Z"));
        assertThat(api("POST", "/admin/payouts", body, admin).raw()).contains("PAYOUT_MISMATCH");
        body.put("amount", "281.60");
        assertThat(api("POST", "/admin/payouts", body, hostToken).status()).isEqualTo(403);
        List<Callable<Integer>> twice = List.of(() -> api("POST", "/admin/payouts", body, admin).status(),
                () -> api("POST", "/admin/payouts", body, admin).status());
        try (var pool = Executors.newFixedThreadPool(2)) {
            for (Future<Integer> result : pool.invokeAll(twice)) {
                assertThat(result.get()).isEqualTo(200);
            }
        }
        assertThat(count("host_payouts", "host_profile_id = ?", hostProfile)).isEqualTo(1);
        body.put("externalReference", "UTR-2");
        assertThat(api("POST", "/admin/payouts", body, admin).raw()).as("already paid").contains("PAYOUT_MISMATCH");
        body.put("externalReference", "UTR-1");
        body.put("earningIds", ids.subList(0, 1));
        assertThat(api("POST", "/admin/payouts", body, admin).raw()).contains("PAYOUT_REFERENCE_USED");

        Res summary = api("GET", "/host/earnings/summary", null, hostToken);
        assertThat(summary.status()).as(summary.raw()).isEqualTo(200);
        assertThat(summary.body().get("pending").decimalValue()).isEqualByComparingTo("140.80");
        assertThat(summary.body().get("available").decimalValue()).isEqualByComparingTo("0");
        assertThat(summary.body().get("paidOut").decimalValue()).isEqualByComparingTo("281.60");
        assertThat(summary.body().get("period").get("bookings").asInt()).isEqualTo(3);
        assertThat(summary.body().get("period").get("gross").decimalValue()).isEqualByComparingTo("480");
        assertThat(summary.body().get("period").get("commission").decimalValue()).isEqualByComparingTo("57.60");
        assertThat(summary.body().get("chargers").get(0).get("net").decimalValue()).isEqualByComparingTo("422.40");
        assertThat(api("GET", "/host/earnings/summary?from=2020-01-01&to=2020-12-31", null, hostToken).body()
                .get("period").get("bookings").asInt()).isZero();
        assertThat(api("GET", "/host/earnings/summary?from=2027-02-01&to=2027-01-01", null, hostToken).status())
                .isEqualTo(400);
        Res list = api("GET", "/host/earnings?status=PENDING&chargerId=" + charger, null, hostToken);
        assertThat(list.body().get("totalItems").asInt()).isEqualTo(1);
        assertThat(list.body().get("items").get(0).get("bookingReference").asString()).isEqualTo(reference(open));
        Res payouts = api("GET", "/host/payouts", null, hostToken);
        long payout = payouts.body().get("items").get(0).get("id").asLong();
        assertThat(api("GET", "/host/payouts/" + payout, null, hostToken).body().get("earnings").size()).isEqualTo(2);

        // Another host sees nothing of it, and a driver has no access.
        CurrentUser other = user(RoleCode.HOST);
        insert("INSERT INTO host_profiles (user_id, display_name, status, activated_at, terms_accepted_at,"
                + " agreement_version) VALUES (?, 'Ravi', 'VERIFIED', NOW(6), NOW(6), '2026-12-01')", other.id());
        String otherToken = token(other);
        assertThat(api("GET", "/host/earnings", null, otherToken).body().get("totalItems").asInt()).isZero();
        assertThat(api("GET", "/host/payouts/" + payout, null, otherToken).status()).isEqualTo(404);
        String driverToken = token(d.user());
        for (String path : List.of("/host/earnings", "/host/payouts", "/admin/payments", "/admin/payouts",
                "/admin/reconciliation/issues")) {
            assertThat(api("GET", path, null, driverToken).status()).as(path).isEqualTo(403);
            assertThat(api("GET", path, null, null).status()).as(path).isEqualTo(401);
        }

        // The driver's own payment history.
        Res mine = api("GET", "/payments", null, driverToken);
        assertThat(mine.body().get("totalItems").asInt()).isEqualTo(3);
        assertThat(mine.body().get("items").get(0).get("bookingReference").asString()).isEqualTo(reference(open));
        assertThat(api("GET", "/payments", null, otherToken).body().get("totalItems").asInt()).isZero();
    }

    @Test
    void anAdminCannotPayThemselves() throws Exception {
        long id = paidBooking(driver(), "10:00");
        long earning = jdbc.queryForObject("SELECT id FROM host_earnings WHERE booking_id = ?", Long.class, id);
        jdbc.update("UPDATE host_earnings SET status = 'AVAILABLE' WHERE id = ?", earning);
        grant(host.id(), RoleCode.ADMIN);
        Res res = api("POST", "/admin/payouts", Map.of("hostProfileId", hostProfile, "earningIds", List.of(earning),
                "amount", "140.80", "method", "UPI", "externalReference", "U1", "paidAt", "2027-01-01T00:00:00Z"),
                token(host));
        assertThat(res.raw()).contains("SELF_ACTION_NOT_ALLOWED");
    }

    @Test
    void aRefundAfterThePayoutIsTakenOffTheNextOne() throws Exception {
        long id = paidBooking(driver(), "10:00");
        long earning = jdbc.queryForObject("SELECT id FROM host_earnings WHERE booking_id = ?", Long.class, id);
        jdbc.update("UPDATE host_earnings SET status = 'AVAILABLE' WHERE id = ?", earning);
        String admin = token(user(RoleCode.ADMIN));
        assertThat(api("POST", "/admin/payouts", Map.of("hostProfileId", hostProfile, "earningIds", List.of(earning),
                "amount", "140.80", "method", "UPI", "externalReference", "U1", "paidAt", "2027-01-01T00:00:00Z"), admin)
                .status()).isEqualTo(200);
        cancellations.cancelByHost(host.id(), reference(id), "Power cut");
        assertThat(earningsOf(id)).containsExactly("BOOKING_PAYMENT 160.00 19.20 140.80 PAID_OUT",
                "REFUND_ADJUSTMENT -160.00 -19.20 -140.80 AVAILABLE");
        assertThat(api("GET", "/host/earnings/summary", null, token(host)).body().get("available").decimalValue())
                .isEqualByComparingTo("-140.80");
    }

    // ------------------------------------------------------------ reconciliation

    @Test
    void reconciliationFindsALostPaymentAndALostRefund() throws Exception {
        Driver d = driver();
        long id = book(d, "10:00", 120);
        razorpay.pay(start(d, id).orderId(), "failed", 16000);
        razorpay.pay(start(d, id).orderId(), "authorized", 16000);
        reconcile();
        assertThat(status(id)).as("too fresh to ask").isEqualTo("PENDING_PAYMENT");
        older("payments", "created_at");
        reconcile();
        assertThat(status(id)).isEqualTo("CONFIRMED");
        assertThat(count("payments", "booking_id = ? AND verification_source = 'API_FETCH'", id)).isEqualTo(1);

        razorpay.mode = "pending";
        cancellations.cancelByDriver(d.id(), reference(id), null);
        razorpay.refunds.get(refund(id, "provider_refund_id")).put("status", "processed");
        older("refunds", "updated_at");
        reconcile();
        assertThat(status(id)).isEqualTo("REFUNDED");
        assertThat(openIssues()).isEmpty();
    }

    @Test
    void reconciliationReportsMoneyMovedAtTheProviderAndChangedRecords() throws Exception {
        Driver d = driver();
        long id = paidBooking(d, "10:00");
        String payment = jdbc.queryForObject("SELECT provider_payment_id FROM payments WHERE booking_id = ?", String.class, id);
        razorpay.payments.get(payment).put("amount_refunded", 5000L);
        older("payments", "verified_at");
        String admin = token(user(RoleCode.ADMIN));
        Res run = api("POST", "/admin/reconciliation/runs", null, admin);
        assertThat(run.status()).as(run.raw()).isEqualTo(200);
        assertThat(run.body().get("openIssues").asInt()).isEqualTo(1);
        assertThat(openIssues()).containsExactly("PROVIDER_MISMATCH");

        // Someone edits the earnings in the database.
        jdbc.update("UPDATE host_earnings SET gross_amount = 260.00, net_amount = 240.80 WHERE booking_id = ?", id);
        reconcile();
        reconcile();
        assertThat(openIssues()).as("each difference once").containsExactly("LEDGER_MISMATCH", "PROVIDER_MISMATCH");
        jdbc.update("UPDATE host_earnings SET gross_amount = 160.00, net_amount = 140.80 WHERE booking_id = ?", id);
        for (JsonNode issue : api("GET", "/admin/reconciliation/issues", null, admin).body().get("items")) {
            String path = "/admin/reconciliation/issues/" + issue.get("id").asLong() + "/resolve";
            assertThat(api("POST", path, Map.of("reason", "Checked"), admin).status()).isEqualTo(200);
            assertThat(api("POST", path, Map.of("reason", "Checked"), admin).status()).isEqualTo(404);
        }
        reconcile();
        assertThat(openIssues()).as("accepted differences stay closed").isEmpty();
    }

    @Test
    void aRefundMadeInTheProvidersDashboardIsReported() throws Exception {
        long id = paidBooking(driver(), "10:00");
        String payment = jdbc.queryForObject("SELECT provider_payment_id FROM payments WHERE booking_id = ?", String.class, id);
        String refund = RazorpayStub.id("rfnd");
        razorpay.refunds.put(refund, new HashMap<>(Map.of("id", refund, "amount", 5000L, "currency", "INR", "payment_id",
                payment)));
        assertThat(webhook(razorpay.refundEvent("refund.processed", refund, "processed"), key())).isEqualTo(200);
        assertThat(openIssues()).containsExactly("UNKNOWN_REFUND");
    }

    // ------------------------------------------------------------ helpers

    private PaymentSession start(Driver d, long bookingId) {
        return payments.start(d.id(), reference(bookingId), key());
    }

    private PaymentProof paid(String orderId, String status, long paise) {
        String payment = razorpay.pay(orderId, status, paise);
        return new PaymentProof(orderId, payment, razorpay.checkoutSignature(orderId, payment));
    }

    private long paidBooking(Driver d, String start) {
        long id = book(d, start, 120);
        payments.verify(d.id(), reference(id), paid(start(d, id).orderId(), "captured", 16000));
        return id;
    }

    private void reconcile() {
        ReconciliationTestAccess.run(context);
    }

    private void older(String table, String column) {
        jdbc.update("UPDATE " + table + " SET " + column + " = " + column + " - INTERVAL 10 MINUTE");
    }

    private void holdPeriodOver(long bookingId) {
        jdbc.update("UPDATE host_earnings SET available_at = NOW(6) - INTERVAL 1 SECOND WHERE booking_id = ?"
                + " AND available_at > NOW(6) + INTERVAL 6 DAY", bookingId);
    }

    private List<String> earningsOf(long bookingId) {
        return jdbc.query("SELECT CONCAT_WS(' ', entry_type, gross_amount, commission_amount, net_amount, status)"
                + " FROM host_earnings WHERE booking_id = ? ORDER BY id", (rs, n) -> rs.getString(1), bookingId);
    }

    private List<String> ledgerOf(long bookingId) {
        return jdbc.query("SELECT CONCAT_WS(' ', t.transaction_type, e.account, e.direction, e.amount)"
                + " FROM ledger_transactions t JOIN ledger_entries e ON e.transaction_id = t.id WHERE t.booking_id = ?"
                + " ORDER BY e.id", (rs, n) -> rs.getString(1), bookingId);
    }

    private List<String> openIssues() {
        return jdbc.queryForList("SELECT issue_type FROM reconciliation_issues WHERE status = 'OPEN' ORDER BY issue_type",
                String.class);
    }

    private String refund(long bookingId, String column) {
        return jdbc.queryForObject("SELECT r." + column + " FROM refunds r JOIN payments p ON p.id = r.payment_id"
                + " WHERE p.booking_id = ? ORDER BY r.id LIMIT 1", String.class, bookingId);
    }

    private String eventStatus(String eventId) {
        return jdbc.queryForObject("SELECT status FROM payment_webhook_events WHERE event_id = ?", String.class, eventId);
    }

    private int webhook(String body, String eventId) throws Exception {
        return post("/webhooks/razorpay", body, RazorpayStub.hmac(RazorpayStub.WEBHOOK_SECRET, body), eventId).statusCode();
    }

    private HttpResponse<String> post(String path, String body, String signature, String eventId) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1" + path))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body));
        if (signature != null) {
            b.header("X-Razorpay-Signature", signature);
        }
        if (eventId != null) {
            b.header("x-razorpay-event-id", eventId);
        }
        return client.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    record Res(int status, JsonNode body, String raw) {
    }

    private Res api(String method, String path, Object body, String token) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1" + path))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(razorpay.json.writeValueAsString(body)))
                .header("Content-Type", "application/json");
        if (token != null) {
            b.header("Authorization", "Bearer " + token);
        }
        HttpResponse<String> r = client.send(b.build(), HttpResponse.BodyHandlers.ofString());
        return new Res(r.statusCode(), r.body().isBlank() ? null : razorpay.json.readTree(r.body()), r.body());
    }

    private void grant(long userId, RoleCode role) {
        jdbc.update("INSERT IGNORE INTO user_roles (user_id, role_id) SELECT ?, id FROM roles WHERE code = ?", userId,
                role.name());
    }

    private String token(CurrentUser user) {
        user.roles().forEach(role -> grant(user.id(), role));
        return AuthTestTokens.token(context, user.id());
    }
}
