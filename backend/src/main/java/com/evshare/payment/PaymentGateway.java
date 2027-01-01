package com.evshare.payment;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * The boundary to the payment provider. Nothing outside an implementation knows a provider's API
 * or signature scheme. Calls may be slow, so they are never made inside a database transaction.
 *
 * <p>A {@link VerifiedPayment} reaches the booking in three ways, all through
 * {@link PaymentEventHandler}: the client's signed result ({@link #verify}), a signed webhook
 * ({@link #webhook}) and reconciliation ({@link #fetchOrder}). Failures of the provider are
 * {@code PROVIDER_ERROR}.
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

    /**
     * Checks the signature over the raw body, then reads the event. Empty when the signature is
     * missing or wrong; nothing of such a body may be used.
     *
     * @param header looks up a request header by name, null if absent
     */
    Optional<WebhookEvent> webhook(byte[] body, UnaryOperator<String> header);

    /** What the provider knows about an order; used when its webhook may have been lost. */
    OrderState fetchOrder(String orderId);

    /** Current state of a refund that was still PROCESSING. */
    RefundResult fetchRefund(String providerRefundId);

    /** What the provider has captured and refunded for a payment. Empty if it cannot tell (simulation). */
    Optional<PaymentTotals> fetchTotals(String providerPaymentId);

    /** What the client received from the checkout; untrusted until {@link #verify}. */
    record PaymentProof(String orderId, String paymentId, String signature) {
    }

    /** A captured payment as confirmed by the provider. */
    record VerifiedPayment(String orderId, String paymentId, BigDecimal amount, String currency, String method,
                           VerificationSource source) {
    }

    /** An attempt that did not take money. The order can still be paid. */
    record FailedPayment(String orderId, String paymentId, String code, String reason) {
    }

    /** @param idempotencyKey the key EVShare gave the refund, null for refunds made at the provider */
    record RefundUpdate(String paymentId, String idempotencyKey, BigDecimal amount, String currency,
                        RefundResult result) {
    }

    /** One signed event; at most one of the last three is set, none for events that need no action. */
    record WebhookEvent(String eventId, String type, VerifiedPayment captured, FailedPayment failed,
                        RefundUpdate refund) {
    }

    /** Both null while nobody has tried to pay. */
    record OrderState(VerifiedPayment captured, FailedPayment lastFailure) {
    }

    record PaymentTotals(BigDecimal captured, BigDecimal refunded, String currency) {
    }

    enum VerificationSource {
        CLIENT_SIGNATURE, WEBHOOK, API_FETCH
    }

    /** @param status SUCCEEDED, PROCESSING (final result comes later) or FAILED */
    record RefundResult(String providerRefundId, RefundStatus status, String failureReason) {
    }
}
