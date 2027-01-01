package com.evshare.payment;

import com.evshare.payment.PaymentGateway.RefundResult;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;

/** A refund of one payment ({@code refunds}). Never deleted. */
@Entity
@Table(name = "refunds")
public class Refund {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "payment_id", nullable = false, updatable = false)
    private Long paymentId;

    @Column(name = "provider_refund_id", length = 64)
    private String providerRefundId;

    @Column(nullable = false, precision = 12, scale = 2, updatable = false)
    private BigDecimal amount;

    @Column(nullable = false, length = 3, updatable = false)
    private String currency;

    @Column(name = "refund_percent", precision = 5, scale = 2, updatable = false)
    private BigDecimal refundPercent;

    @Enumerated(EnumType.STRING)
    @Column(name = "reason_code", nullable = false, length = 32, updatable = false)
    private RefundReason reasonCode;

    @Column(name = "reason_note", length = 1000, updatable = false)
    private String reasonNote;

    /** The FAILED refund this one replaces. */
    @Column(name = "retry_of_refund_id", updatable = false)
    private Long retryOfRefundId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private RefundStatus status = RefundStatus.PENDING;

    @Column(name = "requested_by_user_id", updatable = false)
    private Long requestedByUserId;

    @Column(name = "idempotency_key", nullable = false, length = 64, updatable = false)
    private String idempotencyKey;

    @Column(name = "processed_at")
    private Instant processedAt;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    @Column(nullable = false)
    private long version;

    protected Refund() {
    }

    Refund(Payment payment, BigDecimal amount, BigDecimal refundPercent, RefundReason reasonCode,
           String reasonNote, Long retryOfRefundId, Long requestedByUserId, String idempotencyKey, Instant now) {
        this.paymentId = payment.getId();
        this.amount = amount;
        this.currency = payment.getCurrency();
        this.refundPercent = refundPercent;
        this.reasonCode = reasonCode;
        this.reasonNote = reasonNote;
        this.retryOfRefundId = retryOfRefundId;
        this.requestedByUserId = requestedByUserId;
        this.idempotencyKey = idempotencyKey;
        this.createdAt = now;
    }

    /**
     * Applies the provider's answer; a finished refund never changes again.
     *
     * @return true if the refund succeeded just now
     */
    boolean record(RefundResult result, Instant now) {
        if (status == RefundStatus.SUCCEEDED || status == RefundStatus.FAILED) {
            return false;
        }
        this.status = result.status();
        this.providerRefundId = result.providerRefundId();
        this.failureReason = result.failureReason();
        if (status == RefundStatus.SUCCEEDED || status == RefundStatus.FAILED) {
            this.processedAt = now;
        }
        return status == RefundStatus.SUCCEEDED;
    }

    public Long getId() {
        return id;
    }

    public Long getPaymentId() {
        return paymentId;
    }

    public Long getRetryOfRefundId() {
        return retryOfRefundId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public BigDecimal getRefundPercent() {
        return refundPercent;
    }

    public RefundReason getReasonCode() {
        return reasonCode;
    }

    public RefundStatus getStatus() {
        return status;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public Instant getProcessedAt() {
        return processedAt;
    }
}
