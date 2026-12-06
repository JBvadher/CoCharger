package com.evshare.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Daily removal of expired refresh, verification and reset tokens and of ended sessions
 * (docs/architecture.md §13, TokenCleanupJob). Idempotent. Rows are kept 7 days past expiry so
 * recent reuse attempts and support questions can still be traced.
 */
@Component
class AuthTokenCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(AuthTokenCleanupJob.class);
    static final Duration RETENTION = Duration.ofDays(7);

    private final AuthSessionRepository sessions;
    private final RefreshTokenRepository refreshTokens;
    private final EmailVerificationTokenRepository verificationTokens;
    private final PasswordResetTokenRepository resetTokens;
    private final AuthProperties properties;
    private final Clock clock;

    AuthTokenCleanupJob(AuthSessionRepository sessions, RefreshTokenRepository refreshTokens,
                        EmailVerificationTokenRepository verificationTokens, PasswordResetTokenRepository resetTokens,
                        AuthProperties properties, Clock clock) {
        this.sessions = sessions;
        this.refreshTokens = refreshTokens;
        this.verificationTokens = verificationTokens;
        this.resetTokens = resetTokens;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(cron = "${app.auth.cleanup-cron:0 30 3 * * *}", zone = "UTC")
    @Transactional
    public void run() {
        Instant cutoff = Instant.now(clock).minus(RETENTION);
        int tokens = refreshTokens.deleteExpiredBefore(cutoff);
        int ended = sessions.deleteEndedBefore(cutoff.minus(properties.refreshTokenTtl()));
        int verification = verificationTokens.deleteExpiredBefore(cutoff);
        int reset = resetTokens.deleteExpiredBefore(cutoff);
        log.info("Auth cleanup removed {} refresh tokens, {} sessions, {} verification and {} reset tokens",
                tokens, ended, verification, reset);
    }
}
