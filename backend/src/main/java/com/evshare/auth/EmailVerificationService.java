package com.evshare.auth;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.common.config.AppProperties;
import com.evshare.user.User;
import com.evshare.user.UserAccountService;
import com.evshare.user.UserStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Email verification (FR-AUTH-02): single-use links valid 24 h, at most 5 per hour per
 * account. Verifying activates a {@code PENDING_VERIFICATION} account.
 */
@Service
class EmailVerificationService {

    private final EmailVerificationTokenRepository tokens;
    private final UserAccountService users;
    private final AuthEmailSender sender;
    private final AuthProperties properties;
    private final AppProperties app;
    private final Clock clock;

    EmailVerificationService(EmailVerificationTokenRepository tokens, UserAccountService users,
                             AuthEmailSender sender, AuthProperties properties, AppProperties app, Clock clock) {
        this.tokens = tokens;
        this.users = users;
        this.sender = sender;
        this.properties = properties;
        this.app = app;
        this.clock = clock;
    }

    /** Creates a token and emails the link after commit; skipped silently over the hourly limit. */
    @Transactional
    void issue(User user) {
        Instant now = Instant.now(clock);
        if (tokens.countByUserIdAndCreatedAtAfter(user.getId(), now.minus(Duration.ofHours(1)))
                >= properties.maxTokenEmailsPerHour()) {
            return;
        }
        String raw = SecureTokens.newToken();
        tokens.save(new EmailVerificationToken(user.getId(), user.getEmail(), SecureTokens.hash(raw), now,
                now.plus(properties.emailVerificationTtl())));
        String email = user.getEmail();
        String link = app.baseUrl() + "/verify-email#token=" + raw;
        AfterCommit.run(() -> sender.sendEmailVerification(email, link));
    }

    /** Response is the same whether or not the email exists or is already verified. */
    @Transactional
    void resend(String email) {
        users.findByEmail(email)
                .filter(u -> u.getStatus() == UserStatus.PENDING_VERIFICATION)
                .ifPresent(this::issue);
    }

    @Transactional
    void verify(String rawToken) {
        if (!SecureTokens.looksValid(rawToken)) {
            throw new ApiException(ErrorCode.INVALID_OR_EXPIRED_TOKEN);
        }
        Instant now = Instant.now(clock);
        EmailVerificationToken token = tokens.findByTokenHash(SecureTokens.hash(rawToken))
                .filter(t -> t.isUsable(now))
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_OR_EXPIRED_TOKEN));
        User user = users.findById(token.getUserId())
                .filter(u -> u.getEmail().equals(token.getEmail()))
                .filter(u -> u.getStatus() == UserStatus.PENDING_VERIFICATION || u.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_OR_EXPIRED_TOKEN));
        tokens.invalidateAllForUser(user.getId(), now);
        user.markEmailVerified(now);
    }
}
