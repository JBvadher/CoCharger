package com.evshare.auth;

import com.evshare.common.config.AppProperties;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.user.User;
import com.evshare.user.UserAccountService;
import com.evshare.user.UserStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Forgotten-password reset (FR-AUTH-06): the request always gets the same response; links are
 * single use and valid 30 minutes; a reset revokes every session and access token and clears
 * any login lock.
 */
@Service
class PasswordResetService {

    private final PasswordResetTokenRepository tokens;
    private final UserAccountService users;
    private final AuthSessionService sessions;
    private final PasswordEncoder passwordEncoder;
    private final AuthEmailSender sender;
    private final AuthProperties properties;
    private final AppProperties app;
    private final Clock clock;

    PasswordResetService(PasswordResetTokenRepository tokens, UserAccountService users, AuthSessionService sessions,
                         PasswordEncoder passwordEncoder, AuthEmailSender sender, AuthProperties properties,
                         AppProperties app, Clock clock) {
        this.tokens = tokens;
        this.users = users;
        this.sessions = sessions;
        this.passwordEncoder = passwordEncoder;
        this.sender = sender;
        this.properties = properties;
        this.app = app;
        this.clock = clock;
    }

    /** Suspended, deleted and unknown accounts get no email, with no difference in the response. */
    @Transactional
    void request(String email, String ipAddress) {
        users.findByEmail(email)
                .filter(u -> u.getStatus() == UserStatus.ACTIVE || u.getStatus() == UserStatus.PENDING_VERIFICATION)
                .ifPresent(user -> issue(user, ipAddress));
    }

    private void issue(User user, String ipAddress) {
        Instant now = Instant.now(clock);
        if (tokens.countByUserIdAndCreatedAtAfter(user.getId(), now.minus(Duration.ofHours(1)))
                >= properties.maxTokenEmailsPerHour()) {
            return;
        }
        tokens.invalidateAllForUser(user.getId(), now);
        String raw = SecureTokens.newToken();
        tokens.save(new PasswordResetToken(user.getId(), SecureTokens.hash(raw), now,
                now.plus(properties.passwordResetTtl()), ipAddress));
        String email = user.getEmail();
        String link = app.baseUrl() + "/reset-password#token=" + raw;
        AfterCommit.run(() -> sender.sendPasswordReset(email, link));
    }

    @Transactional
    void confirm(String rawToken, String newPassword) {
        if (!SecureTokens.looksValid(rawToken)) {
            throw new ApiException(ErrorCode.INVALID_OR_EXPIRED_TOKEN);
        }
        Instant now = Instant.now(clock);
        PasswordResetToken token = tokens.findByTokenHash(SecureTokens.hash(rawToken))
                .filter(t -> t.isUsable(now))
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_OR_EXPIRED_TOKEN));
        User user = users.findById(token.getUserId())
                .filter(u -> u.getStatus() == UserStatus.ACTIVE || u.getStatus() == UserStatus.PENDING_VERIFICATION)
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_OR_EXPIRED_TOKEN));
        PasswordPolicy.check(newPassword, user.getEmail(), "newPassword");
        tokens.invalidateAllForUser(user.getId(), now);
        user.changePasswordHash(passwordEncoder.encode(newPassword));
        sessions.revokeAllForUser(user.getId(), -1, AuthSession.RevokeReason.PASSWORD_RESET);
        users.clearLoginLock(user.getId());
    }
}
