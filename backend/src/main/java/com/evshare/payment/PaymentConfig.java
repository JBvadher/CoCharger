package com.evshare.payment;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

/** Chooses the {@link PaymentGateway} from {@code PAYMENT_PROVIDER}. */
@Configuration
class PaymentConfig {

    @Bean
    PaymentGateway paymentGateway(@Value("${app.payment.provider:none}") String provider, Environment environment) {
        return switch (provider) {
            case "none" -> new DisabledPaymentGateway();
            case "fake" -> {
                if (environment.acceptsProfiles(Profiles.of("prod"))) {
                    throw new IllegalStateException("PAYMENT_PROVIDER=fake is not allowed in the prod profile");
                }
                yield new FakePaymentGateway();
            }
            default -> throw new IllegalStateException("PAYMENT_PROVIDER must be none or fake, not: " + provider);
        };
    }
}
