package com.evshare.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.payment.PaymentGateway.PaymentProof;
import com.evshare.payment.PaymentGateway.VerifiedPayment;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.json.JsonMapper;

class PaymentGatewayTest {

    final FakePaymentGateway fake = new FakePaymentGateway();

    @Test
    void aSignedResultProvesTheOrderedAmount() {
        String order = fake.createOrder("EVS-ABC234", new BigDecimal("160.50"), "INR", "k");
        assertThat(order).hasSizeLessThanOrEqualTo(64);
        VerifiedPayment paid = fake.verify(proof(fake, order));
        assertThat(paid.amount()).isEqualTo(new BigDecimal("160.50"));
        assertThat(paid.currency()).isEqualTo("INR");
        assertThat(paid.orderId()).isEqualTo(order);
    }

    @Test
    void changedOrForeignResultsAreRefused() {
        String order = fake.createOrder("EVS-ABC234", new BigDecimal("160.00"), "INR", "k");
        PaymentProof good = proof(fake, order);
        refused(new PaymentProof(order, good.paymentId(), good.signature().replace(good.signature().charAt(0), 'z')));
        refused(new PaymentProof(order.replace("_16000_", "_100_"), good.paymentId(), good.signature()));
        refused(new PaymentProof(order, "fakepay_other", good.signature()));
        refused(proof(new FakePaymentGateway(), order)); // signed with another key
    }

    @Test
    void repeatedRefundsReturnTheSameRefund() {
        BigDecimal amount = new BigDecimal("80.00");
        assertThat(fake.refund("p", amount, "INR", "r1")).isEqualTo(fake.refund("p", amount, "INR", "r1"));
        assertThat(fake.refund("p", amount, "INR", "r1")).isNotEqualTo(fake.refund("p", amount, "INR", "r2"));
    }

    @Test
    void theFakeProviderIsRefusedInProdAndNoneTakesNoPayments() {
        PaymentConfig config = new PaymentConfig();
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");
        assertThatThrownBy(() -> gateway(config, "fake", "", prod)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> gateway(config, "paypal", "", new MockEnvironment()))
                .isInstanceOf(IllegalStateException.class);
        assertThat(gateway(config, "fake", "", new MockEnvironment()).provider()).isEqualTo("FAKE");
        assertThatThrownBy(() -> gateway(config, "none", "", prod).requireAvailable())
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.PAYMENTS_UNAVAILABLE));
    }

    @Test
    void razorpayNeedsAllKeysAndLiveKeysOnlyWorkInProd() {
        PaymentConfig config = new PaymentConfig();
        MockEnvironment dev = new MockEnvironment();
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");
        assertThat(gateway(config, "razorpay", "rzp_test_abc", dev).provider()).isEqualTo("RAZORPAY");
        assertThat(gateway(config, "razorpay", "rzp_live_abc", prod).provider()).isEqualTo("RAZORPAY");
        for (String key : new String[] {"", "abc", "rzp_live_abc"}) {
            assertThatThrownBy(() -> gateway(config, "razorpay", key, dev)).isInstanceOf(IllegalStateException.class);
        }
        for (PaymentProperties p : new PaymentProperties[] {
                new PaymentProperties("razorpay", "rzp_test_abc", "", "webhook-secret-1234", ""),
                new PaymentProperties("razorpay", "rzp_test_abc", "key-secret", "short", "")}) {
            assertThatThrownBy(() -> config.paymentGateway(p, dev, JsonMapper.shared()))
                    .isInstanceOf(IllegalStateException.class);
            assertThat(p.toString()).doesNotContain("secret", "short");
        }
    }

    private static PaymentGateway gateway(PaymentConfig config, String provider, String keyId, MockEnvironment env) {
        return config.paymentGateway(new PaymentProperties(provider, keyId, "key-secret", "webhook-secret-1234",
                "http://localhost"), env, JsonMapper.shared());
    }

    private static PaymentProof proof(PaymentGateway gateway, String order) {
        var checkout = gateway.checkout(order);
        return new PaymentProof(order, checkout.get("testPaymentId"), checkout.get("testSignature"));
    }

    private void refused(PaymentProof proof) {
        assertThatThrownBy(() -> fake.verify(proof)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.PAYMENT_VERIFICATION_FAILED));
    }
}
