package com.evshare.booking;

import com.evshare.charger.ChargerReservations;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.earnings.HostEarnings;
import com.evshare.payment.LedgerJournal;
import com.evshare.payment.Payment;
import com.evshare.payment.PaymentGateway;
import com.evshare.payment.PaymentGateway.FailedPayment;
import com.evshare.payment.PaymentGateway.PaymentProof;
import com.evshare.payment.PaymentGateway.VerifiedPayment;
import com.evshare.payment.PaymentLedger;
import com.evshare.payment.PaymentStatus;
import com.evshare.payment.ReconciliationIssues;
import com.evshare.payment.ReconciliationIssues.Type;
import com.evshare.payment.RefundReason;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Payment of a booking. {@link #apply} is the single way to CONFIRMED and accepts only a
 * {@link VerifiedPayment}, which only the {@link PaymentGateway} can produce: from the client's
 * signed result, a signed webhook or reconciliation. Provider calls run outside database
 * transactions.
 */
@Service
class BookingPayments {

    private final BookingRepository bookings;
    private final BookingHoldRepository holds;
    private final BookingLifecycle lifecycle;
    private final BookingTransactions transactions;
    private final BookingRefunds refunds;
    private final ChargerReservations chargers;
    private final PaymentLedger ledger;
    private final HostEarnings earnings;
    private final LedgerJournal journal;
    private final ReconciliationIssues issues;
    private final PaymentGateway gateway;
    private final Clock clock;

    BookingPayments(BookingRepository bookings, BookingHoldRepository holds, BookingLifecycle lifecycle,
                    BookingTransactions transactions, BookingRefunds refunds, ChargerReservations chargers,
                    PaymentLedger ledger, HostEarnings earnings, LedgerJournal journal, ReconciliationIssues issues,
                    PaymentGateway gateway, Clock clock) {
        this.bookings = bookings;
        this.holds = holds;
        this.lifecycle = lifecycle;
        this.transactions = transactions;
        this.refunds = refunds;
        this.chargers = chargers;
        this.ledger = ledger;
        this.earnings = earnings;
        this.journal = journal;
        this.issues = issues;
        this.gateway = gateway;
        this.clock = clock;
    }

    /**
     * Starts paying a held booking, or returns the order that was started before (same or another
     * key), so a booking never has two open orders. The amount is always the stored total.
     */
    PaymentSession start(long driverId, String reference, String idempotencyKey) {
        long id = bookings.findIdForDriver(reference, driverId).orElseThrow(BookingViews::notFound);
        String key = id + ":" + idempotencyKey;
        Start first = transactions.run(() -> openOrder(id, key));
        if (first.payment() != null) {
            return session(reference, first);
        }
        String orderId = gateway.createOrder(reference, first.booking().getTotalAmount(), first.booking().getCurrency(),
                "booking-" + reference);
        return session(reference, transactions.run(() -> {
            Start again = openOrder(id, key); // another request may have stored its order meanwhile
            return again.payment() != null ? again : new Start(again.booking(), again.hold(),
                    ledger.recordOrder(id, gateway.provider(), orderId, again.booking().getTotalAmount(),
                            again.booking().getCurrency(), key));
        }));
    }

    private Start openOrder(long bookingId, String key) {
        Booking booking = bookings.lockById(bookingId).orElseThrow();
        BookingHold hold = holds.findByBookingId(bookingId).orElseThrow();
        Optional<Payment> repeated = ledger.findByIdempotencyKey(key);
        if (repeated.isPresent()) {
            return new Start(booking, hold, repeated.get());
        }
        if (booking.getStatus() == BookingStatus.EXPIRED
                || booking.getStatus() == BookingStatus.PENDING_PAYMENT && !hold.isActive(clock.instant())) {
            throw new ApiException(ErrorCode.BOOKING_HOLD_EXPIRED);
        }
        if (booking.getStatus() != BookingStatus.PENDING_PAYMENT) {
            throw new ApiException(ErrorCode.INVALID_BOOKING_STATE,
                    "A " + booking.getStatus() + " booking cannot be paid.");
        }
        Payment open = null;
        for (Payment p : ledger.paymentsOf(bookingId)) {
            if (p.getStatus() == PaymentStatus.FLAGGED) {
                throw new ApiException(ErrorCode.PAYMENT_AMOUNT_MISMATCH);
            }
            open = p.isCaptured() ? open : p; // after a failed attempt the same order is paid again
        }
        return new Start(booking, hold, open);
    }

    private PaymentSession session(String reference, Start s) {
        return new PaymentSession(reference, gateway.provider(), s.payment().getProviderOrderId(),
                s.payment().getAmount(), s.payment().getCurrency(), s.hold().getExpiresAt(),
                gateway.checkout(s.payment().getProviderOrderId()));
    }

    private record Start(Booking booking, BookingHold hold, Payment payment) {
    }

    /** Verifies the client's payment result with the provider and applies it. Repeating it changes nothing. */
    void verify(long driverId, String reference, PaymentProof proof) {
        long id = bookings.findIdForDriver(reference, driverId).orElseThrow(BookingViews::notFound);
        ledger.findByOrder(gateway.provider(), proof.orderId()).filter(p -> p.getBookingId() == id)
                .orElseThrow(() -> new ApiException(ErrorCode.PAYMENT_VERIFICATION_FAILED));
        if (!apply(gateway.verify(proof))) {
            throw new ApiException(ErrorCode.PAYMENT_AMOUNT_MISMATCH);
        }
    }

    /**
     * Records a verified payment and, in the same transaction, confirms the booking. If the hold
     * ended first the slot is checked again under the charger lock: still free → CONFIRMED,
     * otherwise (or after a cancellation) the whole payment is refunded (BR-PAY-07).
     *
     * @return false when the captured amount is not the booking's; the payment is then FLAGGED and
     *         the booking unchanged (BR-PAY-05)
     */
    boolean apply(VerifiedPayment verified) {
        long bookingId = ledger.findByOrder(gateway.provider(), verified.orderId())
                .orElseThrow(() -> new ApiException(ErrorCode.PAYMENT_VERIFICATION_FAILED)).getBookingId();
        long chargerId = bookings.findChargerId(bookingId);
        Outcome outcome = transactions.run(() -> {
            chargers.lock(chargerId);
            Booking booking = bookings.lockById(bookingId).orElseThrow();
            Payment payment = ledger.findByOrder(gateway.provider(), verified.orderId()).orElseThrow();
            if (payment.isCaptured()) {
                if (!verified.paymentId().equals(payment.getProviderPaymentId())) {
                    issues.report(Type.DUPLICATE_CAPTURE, "payment:" + payment.getId(), "Also captured: "
                            + verified.paymentId() + " of " + verified.amount().toPlainString() + " "
                            + verified.currency() + ". Refund it at the provider");
                }
                return new Outcome(payment.getStatus() == PaymentStatus.SUCCEEDED, null);
            }
            Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
            payment.capture(verified, now);
            if (payment.getStatus() == PaymentStatus.FLAGGED) {
                journal.recordRefundable(payment, now);
                issues.report(Type.AMOUNT_MISMATCH, "payment:" + payment.getId(), "Captured "
                        + verified.amount().toPlainString() + " " + verified.currency() + " instead of "
                        + payment.getAmount().toPlainString() + " " + payment.getCurrency());
                return new Outcome(false, null);
            }
            BookingHold hold = holds.findByBookingId(bookingId).orElseThrow();
            boolean held = booking.getStatus() == BookingStatus.PENDING_PAYMENT && hold.isActive(now);
            boolean late = booking.getStatus() == BookingStatus.EXPIRED
                    || booking.getStatus() == BookingStatus.PENDING_PAYMENT && !held;
            if (held || late && chargers.isStillFree(chargerId, booking.getStartAt(), booking.getEndAt())) {
                hold.release(BookingStatus.CONFIRMED, now);
                lifecycle.change(booking, BookingStatus.CONFIRMED, BookingActor.SYSTEM, null,
                        "Payment verified (" + verified.source() + ")", now);
                earnings.paymentConfirmed(payment, now);
                return new Outcome(true, null);
            }
            journal.recordRefundable(payment, now);
            if (booking.getStatus() == BookingStatus.PENDING_PAYMENT) {
                hold.release(BookingStatus.EXPIRED, now);
                lifecycle.change(booking, BookingStatus.EXPIRED, BookingActor.SYSTEM, null, "Payment time ended", now);
            }
            return new Outcome(true, refunds.request(booking, payment, CancellationPolicy.FULL,
                    RefundReason.LATE_PAYMENT, null, BookingActor.SYSTEM, null, now));
        });
        refunds.sendQuietly(outcome.refundId());
        return outcome.exact();
    }

    /** Notes a failed attempt. The booking stays PENDING_PAYMENT and the driver can try again (FR-PAY-07). */
    void failed(FailedPayment failure) {
        Payment found = ledger.findByOrder(gateway.provider(), failure.orderId())
                .orElseThrow(() -> new ApiException(ErrorCode.PAYMENT_VERIFICATION_FAILED));
        transactions.run(() -> {
            bookings.lockById(found.getBookingId()).orElseThrow();
            ledger.findByOrder(gateway.provider(), failure.orderId()).orElseThrow().fail(failure);
            return null;
        });
    }

    private record Outcome(boolean exact, Long refundId) {
    }
}
