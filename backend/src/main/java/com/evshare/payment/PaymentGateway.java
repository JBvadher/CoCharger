package com.evshare.payment;

import java.math.BigDecimal;
import java.util.Map;

/**
 * The boundary to the payment provider. Nothing outside an implementation knows a provider's API
 * or signature scheme. Calls may be slow, so they are never made inside a database transaction.
 *
 * <p>A real adapter (Razorpay, docs/architecture.md §8) implements this interface; its webhook
 * controller turns a signed event into a {@link VerifiedPayment} and passes it to the same booking
 * method as the client verification. Failures of the provider are {@code PROVIDER_ERROR}.
 */
public interface PaymentGateway {

    /** Value of {@code payments.provider}. */
    String provider();

    /** Throws {@code PAYMENTS_UNAVAILABLE} when no payment can be taken. */
    default void requireAvailable() {
    }

    /**
     * Creates an order for exactly this amount and returns the provider's order id. The same
     * {@code idempotencyKey} must not create a second chargeable order where the provider allows it.
     */
    String createOrder(String bookingReference, BigDecimal amount, String currency, String idempotencyKey);

    /** Public values the browser needs to open the provider's checkout (never secrets). */
    Map<String, String> checkout(String orderId);

    /**
     * Checks the signature of a client's payment result and returns what the provider really
     * captured. Throws {@code PAYMENT_VERIFICATION_FAILED} for anything not proven.
     */
    VerifiedPayment verify(PaymentProof proof);

    /** Refunds to the original method. Repeating an {@code idempotencyKey} must not refund twice. */
    RefundResult refund(String providerPaymentId, BigDecimal amount, String currency, String idempotencyKey);

    /** What the client received from the checkout; untrusted until {@link #verify}. */
    record PaymentProof(String orderId, String paymentId, String signature) {
    }

    /** A captured payment as confirmed by the provider. */
    record VerifiedPayment(String orderId, String paymentId, BigDecimal amount, String currency, String method,
                           VerificationSource source) {
    }

    enum VerificationSource {
        CLIENT_SIGNATURE, WEBHOOK, API_FETCH
    }

    /** @param status SUCCEEDED, PROCESSING (final result comes later) or FAILED */
    record RefundResult(String providerRefundId, RefundStatus status, String failureReason) {
    }
}
