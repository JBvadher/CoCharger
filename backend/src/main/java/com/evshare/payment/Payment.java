package com.evshare.payment;

import com.evshare.payment.PaymentGateway.FailedPayment;
import com.evshare.payment.PaymentGateway.VerificationSource;
import com.evshare.payment.PaymentGateway.VerifiedPayment;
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

/** One provider order for a booking ({@code payments}). Never deleted. */
@Entity
@Table(name = "payments")
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "booking_id", nullable = false, updatable = false)
    private Long bookingId;

    @Column(nullable = false, length = 32, updatable = false)
    private String provider;

    @Column(name = "provider_order_id", nullable = false, length = 64, updatable = false)
    private String providerOrderId;

    @Column(name = "provider_payment_id", length = 64)
    private String providerPaymentId;

    @Column(nullable = false, precision = 12, scale = 2, updatable = false)
    private BigDecimal amount;

    @Column(nullable = false, length = 3, updatable = false)
    private String currency;

    /** What the provider really captured; not {@link #amount} only when FLAGGED. */
    @Column(name = "captured_amount", precision = 12, scale = 2)
    private BigDecimal capturedAmount;

    @Column(name = "captured_currency", length = 3)
    private String capturedCurrency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private PaymentStatus status = PaymentStatus.CREATED;

    @Column(length = 32)
    private String method;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_source", length = 16)
    private VerificationSource verificationSource;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "failure_code", length = 64)
    private String failureCode;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "idempotency_key", nullable = false, length = 64, updatable = false)
    private String idempotencyKey;

    @Version
    @Column(nullable = false)
    private long version;

    protected Payment() {
    }

    Payment(long bookingId, String provider, String providerOrderId, BigDecimal amount, String currency,
            String idempotencyKey) {
        this.bookingId = bookingId;
        this.provider = provider;
        this.providerOrderId = providerOrderId;
        this.amount = amount;
        this.currency = currency;
        this.idempotencyKey = idempotencyKey;
    }

    /** Records a verified capture: SUCCEEDED, or FLAGGED if it is not exactly what was ordered. */
    public void capture(VerifiedPayment p, Instant now) {
        boolean exact = p.amount().compareTo(amount) == 0 && p.currency().equals(currency);
        this.status = exact ? PaymentStatus.SUCCEEDED : PaymentStatus.FLAGGED;
        this.capturedAmount = p.amount();
        this.capturedCurrency = p.currency();
        this.failureCode = exact ? null : "AMOUNT_MISMATCH";
        this.failureReason = exact ? null : "Captured " + p.amount().toPlainString() + " " + p.currency();
        this.providerPaymentId = p.paymentId();
        this.method = p.method();
        this.verificationSource = p.source();
        this.verifiedAt = now;
    }

    /** Notes a failed attempt. The order stays payable, and a captured payment never goes back. */
    public void fail(FailedPayment f) {
        if (isCaptured()) {
            return;
        }
        this.status = PaymentStatus.FAILED;
        this.failureCode = Signatures.cut(f.code(), 64);
        this.failureReason = Signatures.cut(f.reason(), 500);
    }

    /** Money was taken: SUCCEEDED or FLAGGED. */
    public boolean isCaptured() {
        return status == PaymentStatus.SUCCEEDED || status == PaymentStatus.FLAGGED;
    }

    public String getProvider() {
        return provider;
    }

    public BigDecimal getCapturedAmount() {
        return capturedAmount;
    }

    public String getCapturedCurrency() {
        return capturedCurrency;
    }

    public Long getId() {
        return id;
    }

    public Long getBookingId() {
        return bookingId;
    }

    public String getProviderOrderId() {
        return providerOrderId;
    }

    public String getProviderPaymentId() {
        return providerPaymentId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public PaymentStatus getStatus() {
        return status;
    }
}
