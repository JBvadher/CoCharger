package com.evshare.payment;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Simulated provider for development and tests; {@link PaymentConfig} refuses it in prod. No money
 * moves: {@link #checkout} hands out a correctly signed payment result, which a real provider only
 * does after the customer paid. The signature key is random per run, and the order id carries the
 * amount, so signed results cannot be forged or changed.
 */
class FakePaymentGateway implements PaymentGateway {

    private static final Pattern ORDER = Pattern.compile("^fake_[0-9a-f]{32}_(\\d{1,12})_([A-Z]{3})$");

    private final byte[] key = new byte[32];

    FakePaymentGateway() {
        new SecureRandom().nextBytes(key);
    }

    @Override
    public String provider() {
        return "FAKE";
    }

    @Override
    public String createOrder(String bookingReference, BigDecimal amount, String currency, String idempotencyKey) {
        return "fake_" + UUID.randomUUID().toString().replace("-", "") + "_"
                + amount.movePointRight(2).longValueExact() + "_" + currency;
    }

    @Override
    public Map<String, String> checkout(String orderId) {
        String paymentId = "fakepay_" + hmac("payment|" + orderId).substring(0, 32);
        return Map.of("testPaymentId", paymentId, "testSignature", hmac(orderId + "|" + paymentId));
    }

    @Override
    public VerifiedPayment verify(PaymentProof proof) {
        Matcher order = ORDER.matcher(proof.orderId());
        byte[] expected = hmac(proof.orderId() + "|" + proof.paymentId()).getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expected, proof.signature().getBytes(StandardCharsets.UTF_8)) || !order.matches()) {
            throw new ApiException(ErrorCode.PAYMENT_VERIFICATION_FAILED);
        }
        return new VerifiedPayment(proof.orderId(), proof.paymentId(),
                new BigDecimal(order.group(1)).movePointLeft(2).setScale(2), order.group(2), "fake",
                VerificationSource.CLIENT_SIGNATURE);
    }

    @Override
    public RefundResult refund(String providerPaymentId, BigDecimal amount, String currency, String idempotencyKey) {
        return new RefundResult("fakeref_" + hmac(idempotencyKey).substring(0, 32), RefundStatus.SUCCEEDED, null);
    }

    private String hmac(String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
