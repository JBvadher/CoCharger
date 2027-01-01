package com.evshare.payment;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import tools.jackson.databind.json.JsonMapper;

/** Chooses the {@link PaymentGateway} from {@code PAYMENT_PROVIDER} and refuses unsafe combinations at startup. */
@Configuration
class PaymentConfig {

    @Bean
    PaymentGateway paymentGateway(PaymentProperties properties, Environment environment, JsonMapper json) {
        boolean prod = environment.acceptsProfiles(Profiles.of("prod"));
        return switch (properties.provider()) {
            case "none" -> new DisabledPaymentGateway();
            case "fake" -> {
                require(!prod, "PAYMENT_PROVIDER=fake is not allowed in the prod profile");
                yield new FakePaymentGateway();
            }
            case "razorpay" -> {
                require(properties.keyId().matches("rzp_(test|live)_[A-Za-z0-9]+"),
                        "PAYMENT_KEY_ID must be a Razorpay key id (rzp_test_... or rzp_live_...)");
                require(prod || properties.keyId().startsWith("rzp_test_"),
                        "Live Razorpay keys are only allowed in the prod profile; use rzp_test_ keys");
                require(!properties.keySecret().isBlank(), "PAYMENT_KEY_SECRET is required for razorpay");
                require(properties.webhookSecret().length() >= 16,
                        "PAYMENT_WEBHOOK_SECRET is required for razorpay (at least 16 characters)");
                yield new RazorpayGateway(properties, json);
            }
            default -> throw new IllegalStateException(
                    "PAYMENT_PROVIDER must be none, fake or razorpay, not: " + properties.provider());
        };
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
