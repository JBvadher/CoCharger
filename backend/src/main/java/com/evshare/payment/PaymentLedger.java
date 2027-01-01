package com.evshare.payment;

import com.evshare.payment.PaymentGateway.RefundResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The records of payments and refunds. Writes join the caller's transaction, which must hold the
 * booking's row lock, so a booking and its money always change together. Makes no provider calls.
 */
@Service
public class PaymentLedger {

    private final PaymentRepository payments;
    private final RefundRepository refunds;

    PaymentLedger(PaymentRepository payments, RefundRepository refunds) {
        this.payments = payments;
        this.refunds = refunds;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Payment recordOrder(long bookingId, String provider, String orderId, BigDecimal amount, String currency,
                               String idempotencyKey) {
        return payments.saveAndFlush(new Payment(bookingId, provider, orderId, amount, currency, idempotencyKey));
    }

    @Transactional(readOnly = true)
    public Optional<Payment> findByOrder(String provider, String orderId) {
        return payments.findByProviderAndProviderOrderId(provider, orderId);
    }

    @Transactional(readOnly = true)
    public Optional<Payment> findByIdempotencyKey(String idempotencyKey) {
        return payments.findByIdempotencyKey(idempotencyKey);
    }

    @Transactional(readOnly = true)
    public List<Payment> paymentsOf(long bookingId) {
        return payments.findByBookingIdOrderById(bookingId);
    }

    @Transactional(readOnly = true)
    public List<Refund> refundsOf(long bookingId) {
        return refunds.findByBookingId(bookingId);
    }

    /** Adds a PENDING refund; all refunds together may not exceed the payment (BR-REF-02). */
    @Transactional(propagation = Propagation.MANDATORY)
    public Refund requestRefund(Payment payment, BigDecimal amount, BigDecimal percent, RefundReason reason,
                                Long requestedByUserId, Instant now) {
        BigDecimal total = refunds.findByPaymentId(payment.getId()).stream()
                .filter(r -> r.getStatus() != RefundStatus.FAILED).map(Refund::getAmount).reduce(amount, BigDecimal::add);
        if (payment.getStatus() != PaymentStatus.SUCCEEDED || total.compareTo(payment.getAmount()) > 0) {
            throw new IllegalStateException("Refund exceeds the captured amount of payment " + payment.getId());
        }
        return refunds.saveAndFlush(new Refund(payment, amount, percent, reason, requestedByUserId,
                "refund-" + UUID.randomUUID(), now));
    }

    @Transactional(readOnly = true)
    public List<Long> findUnsentRefunds(Instant before, int limit) {
        return refunds.findUnsent(before, Limit.of(limit));
    }

    @Transactional(readOnly = true)
    public RefundOrder refundOrder(long refundId) {
        Refund refund = refunds.findById(refundId).orElseThrow();
        return new RefundOrder(refund, payments.findById(refund.getPaymentId()).orElseThrow());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordRefundResult(long refundId, RefundResult result, Instant now) {
        Refund refund = refunds.findById(refundId).orElseThrow();
        refund.record(result, now);
        refunds.saveAndFlush(refund);
    }

    public record RefundOrder(Refund refund, Payment payment) {
    }
}
