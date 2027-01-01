package com.evshare.payment;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;

/** {@code PAYMENT_PROVIDER=none}: nothing can be paid, so new bookings are refused too. */
class DisabledPaymentGateway implements PaymentGateway {

    @Override
    public String provider() {
        return "NONE";
    }

    @Override
    public void requireAvailable() {
        throw unavailable();
    }

    @Override
    public String createOrder(String bookingReference, BigDecimal amount, String currency, String idempotencyKey) {
        throw unavailable();
    }

    @Override
    public Map<String, String> checkout(String orderId) {
        throw unavailable();
    }

    @Override
    public VerifiedPayment verify(PaymentProof proof) {
        throw unavailable();
    }

    @Override
    public RefundResult refund(String providerPaymentId, BigDecimal amount, String currency, String idempotencyKey) {
        throw unavailable();
    }

    @Override
    public Optional<WebhookEvent> webhook(byte[] body, UnaryOperator<String> header) {
        return Optional.empty();
    }

    @Override
    public OrderState fetchOrder(String orderId) {
        throw unavailable();
    }

    @Override
    public RefundResult fetchRefund(String providerRefundId) {
        throw unavailable();
    }

    @Override
    public Optional<PaymentTotals> fetchTotals(String providerPaymentId) {
        throw unavailable();
    }

    private static ApiException unavailable() {
        return new ApiException(ErrorCode.PAYMENTS_UNAVAILABLE);
    }
}
