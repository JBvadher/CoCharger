package com.evshare.booking;

import com.evshare.payment.Payment;
import com.evshare.payment.PaymentGateway;
import com.evshare.payment.PaymentGateway.RefundResult;
import com.evshare.payment.PaymentLedger;
import com.evshare.payment.PaymentLedger.RefundOrder;
import com.evshare.payment.RefundReason;
import com.evshare.payment.RefundStatus;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Refunds of bookings in two steps: {@link #request} stores the refund and REFUND_PENDING together
 * with the cancellation; {@link #send} asks the provider after that commit. If sending fails the
 * job repeats it with the same provider idempotency key, so money is returned once.
 */
@Service
class BookingRefunds {

    private static final Logger log = LoggerFactory.getLogger(BookingRefunds.class);
    /** Leaves the request that created the refund time to send it itself. */
    private static final Duration RETRY_AFTER = Duration.ofMinutes(1);
    private static final int RETRY_BATCH = 50;

    private final BookingRepository bookings;
    private final BookingLifecycle lifecycle;
    private final BookingTransactions transactions;
    private final PaymentLedger ledger;
    private final PaymentGateway gateway;
    private final Clock clock;

    BookingRefunds(BookingRepository bookings, BookingLifecycle lifecycle, BookingTransactions transactions,
                   PaymentLedger ledger, PaymentGateway gateway, Clock clock) {
        this.bookings = bookings;
        this.lifecycle = lifecycle;
        this.transactions = transactions;
        this.ledger = ledger;
        this.gateway = gateway;
        this.clock = clock;
    }

    /**
     * Inside the caller's transaction, with the booking locked.
     *
     * @return the refund to {@link #send} after commit, or null when nothing is refunded
     */
    Long request(Booking booking, Payment payment, BigDecimal percent, RefundReason reason, BookingActor actor,
                 Long userId, Instant now) {
        BigDecimal amount = CancellationPolicy.refundAmount(payment.getAmount(), percent);
        if (amount.signum() == 0) {
            return null;
        }
        long refundId = ledger.requestRefund(payment, amount, percent, reason, userId, now).getId();
        // A second payment of a booking that is already confirmed is refunded without touching the booking.
        if (booking.getStatus().next().contains(BookingStatus.REFUND_PENDING)) {
            lifecycle.change(booking, BookingStatus.REFUND_PENDING, actor, userId,
                    "Refund of " + amount.toPlainString() + " " + payment.getCurrency(), now);
        }
        return refundId;
    }

    void sendQuietly(Long refundId) {
        if (refundId == null) {
            return;
        }
        try {
            send(refundId);
        } catch (RuntimeException e) {
            log.warn("Refund {} was not completed and will be retried", refundId, e);
        }
    }

    void send(long refundId) {
        RefundOrder order = ledger.refundOrder(refundId);
        if (order.refund().getStatus() != RefundStatus.PENDING) {
            return;
        }
        RefundResult result = gateway.refund(order.payment().getProviderPaymentId(), order.refund().getAmount(),
                order.refund().getCurrency(), order.refund().getIdempotencyKey());
        record(order, result);
    }

    /** Stores the provider's answer; the booking is REFUNDED once all its refunds succeeded. */
    private void record(RefundOrder order, RefundResult result) {
        long bookingId = order.payment().getBookingId();
        transactions.run(() -> {
            Booking booking = bookings.lockById(bookingId).orElseThrow();
            Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
            ledger.recordRefundResult(order.refund().getId(), result, now);
            if (booking.getStatus() == BookingStatus.REFUND_PENDING && ledger.refundsOf(bookingId).stream()
                    .allMatch(r -> r.getStatus() == RefundStatus.SUCCEEDED)) {
                lifecycle.change(booking, BookingStatus.REFUNDED, BookingActor.SYSTEM, null, "Refund completed", now);
            }
            return null;
        });
    }

    /** Sends refunds that were stored but never reached the provider (crash, provider down). */
    void retryUnsent() {
        ledger.findUnsentRefunds(clock.instant().minus(RETRY_AFTER), RETRY_BATCH).forEach(this::sendQuietly);
    }
}
