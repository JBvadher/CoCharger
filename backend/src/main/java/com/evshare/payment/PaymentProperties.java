package com.evshare.payment;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Payment provider settings ({@code app.payment.*}), checked by {@link PaymentConfig}.
 *
 * @param provider      none, fake or razorpay ({@code PAYMENT_PROVIDER})
 * @param keyId         public API key id; {@code rzp_test_…} is the sandbox
 * @param keySecret     API secret, also the key of checkout signatures
 * @param webhookSecret secret chosen when the webhook was created at the provider
 * @param apiBaseUrl    changed by tests only
 */
@ConfigurationProperties("app.payment")
public record PaymentProperties(@DefaultValue("none") String provider, @DefaultValue("") String keyId,
                                @DefaultValue("") String keySecret, @DefaultValue("") String webhookSecret,
                                @DefaultValue("https://api.razorpay.com") String apiBaseUrl) {

    /** Never prints the secrets. */
    @Override
    public String toString() {
        return "PaymentProperties[provider=" + provider + ", keyId=" + keyId + "]";
    }
}
