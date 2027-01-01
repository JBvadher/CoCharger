package com.evshare.booking;

import com.evshare.common.audit.AuditLogService;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.earnings.HostEarnings;
import com.evshare.payment.Payment;
import com.evshare.payment.PaymentGateway;
import com.evshare.payment.PaymentGateway.RefundResult;
import com.evshare.payment.PaymentGateway.RefundUpdate;
import com.evshare.payment.PaymentLedger;
import com.evshare.payment.PaymentLedger.RefundOrder;
import com.evshare.payment.PaymentStatus;
import com.evshare.payment.ReconciliationIssues;
import com.evshare.payment.ReconciliationIssues.Type;
import com.evshare.payment.Refund;
import com.evshare.payment.RefundReason;
import com.evshare.payment.RefundStatus;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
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
    private final HostEarnings earnings;
    private final ReconciliationIssues issues;
    private final AuditLogService audit;
    private final PaymentGateway gateway;
    private final Clock clock;

    BookingRefunds(BookingRepository bookings, BookingLifecycle lifecycle, BookingTransactions transactions,
                   PaymentLedger ledger, HostEarnings earnings, ReconciliationIssues issues, AuditLogService audit,
                   PaymentGateway gateway, Clock clock) {
        this.bookings = bookings;
        this.lifecycle = lifecycle;
        this.transactions = transactions;
        this.ledger = ledger;
        this.earnings = earnings;
        this.issues = issues;
        this.audit = audit;
        this.gateway = gateway;
        this.clock = clock;
    }

    /**
     * Inside the caller's transaction, with the booking locked.
     *
     * @return the refund to {@link #send} after commit, or null when nothing is refunded
     */
    Long request(Booking booking, Payment payment, BigDecimal percent, RefundReason reason, String note,
                 BookingActor actor, Long userId, Instant now) {
        BigDecimal amount = CancellationPolicy.refundAmount(payment.getCapturedAmount(), percent);
        if (amount.signum() == 0) {
            return null;
        }
        long refundId = ledger.requestRefund(payment, amount, percent, reason, note, userId, now).getId();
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
        if (order.refund().getStatus() != RefundStatus.PENDING
                || !order.payment().getProvider().equals(gateway.provider())) {
            return;
        }
        RefundResult result = gateway.refund(order.payment().getProviderPaymentId(), order.refund().getAmount(),
                order.refund().getCurrency(), order.refund().getIdempotencyKey());
        record(order, result);
    }

    /** A webhook or reconciliation reports the refund's state. Returns false if the refund is not ours. */
    boolean update(RefundUpdate update) {
        Optional<Refund> refund = ledger.findRefund(gateway.provider(), update.idempotencyKey(),
                update.result().providerRefundId());
        refund.ifPresent(r -> record(ledger.refundOrder(r.getId()), update.result()));
        return refund.isPresent();
    }

    /**
     * Stores the provider's answer. A refund that succeeded is booked against the host's earnings;
     * the booking is REFUNDED once all its refunds succeeded (a retried one counts through its retry).
     */
    private void record(RefundOrder order, RefundResult result) {
        long bookingId = order.payment().getBookingId();
        long refundId = order.refund().getId();
        transactions.run(() -> {
            Booking booking = bookings.lockById(bookingId).orElseThrow();
            Instant now = now();
            if (ledger.recordRefundResult(refundId, result, now)) {
                earnings.refundCompleted(order.payment(), order.refund(), now);
                ledger.expectRecheck(order.payment().getId());
            }
            if (result.status() == RefundStatus.FAILED) {
                issues.report(Type.REFUND_FAILED, "refund:" + refundId, String.valueOf(result.failureReason()));
            }
            if (booking.getStatus() == BookingStatus.REFUND_PENDING && allReturned(ledger.refundsOf(bookingId))) {
                lifecycle.change(booking, BookingStatus.REFUNDED, BookingActor.SYSTEM, null, "Refund completed", now);
            }
            return null;
        });
    }

    private static boolean allReturned(List<Refund> all) {
        Set<Long> retried = all.stream().map(Refund::getRetryOfRefundId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        return all.stream().allMatch(r -> r.getStatus() == RefundStatus.SUCCEEDED || retried.contains(r.getId()));
    }

    // ------------------------------------------------------------ admin

    /** Returns a FLAGGED payment (wrong amount, E05) in full. */
    void refundFlagged(long adminId, long paymentId, String reason, String ip) {
        long bookingId = ledger.findPayment(paymentId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND,
                "Payment not found.")).getBookingId();
        sendQuietly(transactions.run(() -> {
            Booking booking = bookings.lockById(bookingId).orElseThrow();
            Payment payment = ledger.findPayment(paymentId).orElseThrow();
            if (payment.getStatus() != PaymentStatus.FLAGGED || payment.getCapturedAmount() == null
                    || !payment.getCurrency().equals(payment.getCapturedCurrency())
                    || ledger.refundsOf(bookingId).stream().anyMatch(r -> r.getPaymentId().equals(paymentId))) {
                throw new ApiException(ErrorCode.REFUND_NOT_POSSIBLE);
            }
            audit.record(adminId, "PAYMENT_REFUNDED", "PAYMENT", paymentId, reason, ip);
            return request(booking, payment, CancellationPolicy.FULL, RefundReason.AMOUNT_MISMATCH, reason,
                    BookingActor.ADMIN, adminId, now());
        }));
    }

    /** Tries a FAILED refund again (E17). */
    long retry(long adminId, long refundId, String reason, String ip) {
        RefundOrder order = ledger.refundOrder(refundId);
        long retryId = transactions.run(() -> {
            bookings.lockById(order.payment().getBookingId()).orElseThrow();
            RefundOrder current = ledger.refundOrder(refundId);
            audit.record(adminId, "REFUND_RETRIED", "REFUND", refundId, reason, ip);
            return ledger.retryRefund(current.payment(), current.refund(), reason, adminId, now()).getId();
        });
        sendQuietly(retryId);
        return order.payment().getId();
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    /** Sends refunds that were stored but never reached the provider (crash, provider down). */
    void retryUnsent() {
        ledger.findUnsentRefunds(gateway.provider(), clock.instant().minus(RETRY_AFTER), RETRY_BATCH)
                .forEach(this::sendQuietly);
    }
}
