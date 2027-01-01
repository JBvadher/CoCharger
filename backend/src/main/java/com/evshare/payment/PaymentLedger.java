package com.evshare.payment;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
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

    /** Adds a PENDING refund; all refunds together may not exceed the captured money (BR-REF-02). */
    @Transactional(propagation = Propagation.MANDATORY)
    public Refund requestRefund(Payment payment, BigDecimal amount, BigDecimal percent, RefundReason reason,
                                String note, Long requestedByUserId, Instant now) {
        return addRefund(payment, amount, percent, reason, note, null, requestedByUserId, now);
    }

    /**
     * Replaces a FAILED refund by a new one. The provider has confirmed that the failed one moved no
     * money, and repeating its key would only repeat its failure, so the new refund has its own key.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Refund retryRefund(Payment payment, Refund failed, String note, long adminId, Instant now) {
        boolean retried = refunds.findByPaymentId(payment.getId()).stream()
                .anyMatch(r -> failed.getId().equals(r.getRetryOfRefundId()));
        if (failed.getStatus() != RefundStatus.FAILED || retried) {
            throw new ApiException(ErrorCode.REFUND_NOT_POSSIBLE, "Only a failed refund can be retried, once.");
        }
        return addRefund(payment, failed.getAmount(), failed.getRefundPercent(), failed.getReasonCode(), note,
                failed.getId(), adminId, now);
    }

    private Refund addRefund(Payment payment, BigDecimal amount, BigDecimal percent, RefundReason reason, String note,
                             Long retryOf, Long requestedByUserId, Instant now) {
        BigDecimal total = refunds.findByPaymentId(payment.getId()).stream()
                .filter(r -> r.getStatus() != RefundStatus.FAILED).map(Refund::getAmount).reduce(amount, BigDecimal::add);
        if (!payment.isCaptured() || total.compareTo(payment.getCapturedAmount()) > 0) {
            throw new IllegalStateException("Refund exceeds the captured amount of payment " + payment.getId());
        }
        return refunds.saveAndFlush(new Refund(payment, amount, percent, reason, note, retryOf, requestedByUserId,
                UUID.randomUUID().toString(), now));
    }

    /** By EVShare's own key, or by the provider's id. */
    @Transactional(readOnly = true)
    public Optional<Refund> findRefund(String provider, String idempotencyKey, String providerRefundId) {
        Optional<Refund> byKey = idempotencyKey == null ? Optional.empty()
                : refunds.findByIdempotencyKey(idempotencyKey);
        return byKey.isPresent() || providerRefundId == null ? byKey
                : refunds.findByProviderRefund(provider, providerRefundId);
    }

    @Transactional(readOnly = true)
    public Optional<Payment> findPayment(long paymentId) {
        return payments.findById(paymentId);
    }

    @Transactional(readOnly = true)
    public List<Long> findUnsentRefunds(String provider, Instant before, int limit) {
        return refunds.findUnsent(provider, before, Limit.of(limit));
    }

    @Transactional(readOnly = true)
    public RefundOrder refundOrder(long refundId) {
        Refund refund = refunds.findById(refundId).orElseThrow(
                () -> new ApiException(ErrorCode.NOT_FOUND, "Refund not found."));
        return new RefundOrder(refund, payments.findById(refund.getPaymentId()).orElseThrow());
    }

    /** @return true if the refund succeeded just now, so that it is booked exactly once */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean recordRefundResult(long refundId, RefundResult result, Instant now) {
        Refund refund = refunds.findById(refundId).orElseThrow();
        boolean succeeded = refund.record(result, now);
        refunds.saveAndFlush(refund);
        return succeeded;
    }

    /** Reconciliation compares this payment with the provider again. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void expectRecheck(long paymentId) {
        payments.clearReconciled(paymentId);
    }

    public record RefundOrder(Refund refund, Payment payment) {
    }
}
