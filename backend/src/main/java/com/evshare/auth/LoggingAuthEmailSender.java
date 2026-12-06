package com.evshare.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Stand-in sender while email delivery is not built ({@code MAIL_ENABLED=false}). The link is
 * written to the log only when {@code AUTH_LOG_TOKEN_LINKS=true} (on in the dev profile, so
 * developers can verify and reset accounts); otherwise only the fact that an email was due is
 * logged, never the token.
 */
@Component
class LoggingAuthEmailSender implements AuthEmailSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingAuthEmailSender.class);

    private final AuthProperties properties;

    LoggingAuthEmailSender(AuthProperties properties) {
        this.properties = properties;
    }

    @Override
    public void sendEmailVerification(String email, String verificationLink) {
        emit("Email verification", email, verificationLink);
    }

    @Override
    public void sendPasswordReset(String email, String resetLink) {
        emit("Password reset", email, resetLink);
    }

    private void emit(String kind, String email, String link) {
        if (properties.logTokenLinks()) {
            log.info("[dev mail] {} for {}: {}", kind, email, link);
        } else {
            log.warn("{} email not sent: email delivery is not configured yet", kind);
        }
    }
}
