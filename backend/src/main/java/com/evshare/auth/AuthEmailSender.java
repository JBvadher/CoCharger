package com.evshare.auth;

/**
 * Delivers account emails that contain a single-use link. The notification module (outbox +
 * SMTP, docs/architecture.md §10) will provide the real implementation; until then
 * {@link LoggingAuthEmailSender} is used. Called only after the token's transaction committed.
 */
public interface AuthEmailSender {

    void sendEmailVerification(String email, String verificationLink);

    void sendPasswordReset(String email, String resetLink);
}
