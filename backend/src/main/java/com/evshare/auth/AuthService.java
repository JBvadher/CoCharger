package com.evshare.auth;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.security.CurrentUser;
import com.evshare.user.User;
import com.evshare.user.UserAccountService;
import com.evshare.user.UserStatus;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registration, login, refresh-token rotation, logout and password change
 * (FR-AUTH-01..07, FR-AUTH-09, BR-ACC-01..06).
 */
@Service
class AuthService {

    /** Compared against when the email is unknown, so response time does not reveal accounts. */
    private final String dummyHash;

    private final UserAccountService users;
    private final AuthSessionService sessions;
    private final AccessTokenService accessTokens;
    private final EmailVerificationService emailVerification;
    private final TermsAcceptanceRepository termsAcceptances;
    private final PasswordEncoder passwordEncoder;
    private final AuthSettings settings;
    private final AuthProperties properties;
    private final Clock clock;

    AuthService(UserAccountService users, AuthSessionService sessions, AccessTokenService accessTokens,
                EmailVerificationService emailVerification, TermsAcceptanceRepository termsAcceptances,
                PasswordEncoder passwordEncoder, AuthSettings settings, AuthProperties properties, Clock clock) {
        this.users = users;
        this.sessions = sessions;
        this.accessTokens = accessTokens;
        this.emailVerification = emailVerification;
        this.termsAcceptances = termsAcceptances;
        this.passwordEncoder = passwordEncoder;
        this.settings = settings;
        this.properties = properties;
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode("dummy-password-for-timing-1");
    }

    /** New PENDING_VERIFICATION account with the DRIVER role; a verification email follows. */
    @Transactional
    AccountResponse register(RegisterRequest request, String ipAddress) {
        String email = UserAccountService.normalizeEmail(request.email());
        PasswordPolicy.check(request.password(), email, "password");
        User user = users.createAccount(email, passwordEncoder.encode(request.password()), request.fullName());
        Instant now = Instant.now(clock);
        termsAcceptances.save(new TermsAcceptance(user.getId(), TermsAcceptance.TERMS_OF_SERVICE,
                properties.termsVersion(), now, ipAddress));
        termsAcceptances.save(new TermsAcceptance(user.getId(), TermsAcceptance.PRIVACY_POLICY,
                properties.privacyVersion(), now, ipAddress));
        emailVerification.issue(user);
        return AccountResponse.of(user, users.rolesOf(user.getId()));
    }

    /**
     * Order of checks: lock (423) → password (401, counted) → status (403 for suspended, only
     * revealed with the right password). Unknown and deleted accounts get the same 401 as a
     * wrong password. Unverified accounts may log in (FR-AUTH-08).
     */
    @Transactional
    LoginResult login(LoginRequest request, String ipAddress, String userAgent) {
        Instant now = Instant.now(clock);
        User user = users.findByEmail(request.email())
                .filter(u -> u.getStatus() != UserStatus.DELETED && u.getPasswordHash() != null)
                .orElse(null);
        if (user == null) {
            passwordEncoder.matches(request.password(), dummyHash);
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
        }
        if (user.getLoginLockedUntil() != null && user.getLoginLockedUntil().isAfter(now)) {
            throw locked(user.getLoginLockedUntil(), now);
        }
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            Instant lockUntil = now.plus(settings.lockoutDuration());
            if (users.recordFailedLogin(user.getId(), settings.maxFailedLogins(), lockUntil)) {
                throw locked(lockUntil, now);
            }
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
        }
        if (user.getStatus() == UserStatus.SUSPENDED) {
            throw new ApiException(ErrorCode.ACCOUNT_SUSPENDED);
        }
        long userId = user.getId();
        if (passwordEncoder.upgradeEncoding(user.getPasswordHash())) {
            users.upgradePasswordHash(userId, passwordEncoder.encode(request.password()));
        }
        users.recordSuccessfulLogin(userId, now);
        AuthSessionService.NewRefreshToken refresh = sessions.start(userId, ipAddress, userAgent);
        return issue(userId, refresh);
    }

    /** Rotation; a suspended account's session is revoked and 403 returned. */
    @Transactional(noRollbackFor = ApiException.class)
    LoginResult refresh(String rawRefreshToken) {
        AuthSessionService.NewRefreshToken refresh = sessions.rotate(rawRefreshToken);
        User user = users.findById(refresh.userId()).orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED));
        if (user.getStatus() == UserStatus.SUSPENDED || user.getStatus() == UserStatus.DELETED) {
            sessions.revoke(refresh.sessionId(), AuthSession.RevokeReason.ACCOUNT_DEACTIVATED);
            throw new ApiException(user.getStatus() == UserStatus.SUSPENDED
                    ? ErrorCode.ACCOUNT_SUSPENDED : ErrorCode.UNAUTHENTICATED);
        }
        return issue(user.getId(), refresh);
    }

    /**
     * Ends the session of the refresh cookie (its access tokens stop working at once). Always
     * succeeds, so logout is idempotent.
     */
    @Transactional
    void logout(String rawRefreshToken) {
        if (rawRefreshToken != null) {
            sessions.sessionOf(rawRefreshToken).ifPresent(id -> sessions.revoke(id, AuthSession.RevokeReason.LOGOUT));
        }
    }

    /** Logs out every device: all sessions revoked and all access tokens invalidated. */
    @Transactional
    void logoutAll(CurrentUser caller) {
        User user = users.findById(caller.id()).orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED));
        user.revokeAccessTokens();
        sessions.revokeAllForUser(caller.id(), -1, AuthSession.RevokeReason.LOGOUT_ALL);
    }

    /**
     * FR-AUTH-07. Other devices are logged out; the current session continues with a new access
     * token (the old one stops working because the token version changes).
     */
    @Transactional
    LoginResult changePassword(CurrentUser caller, ChangePasswordRequest request) {
        User user = users.findById(caller.id()).orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED));
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw ApiException.invalidField("currentPassword", "INCORRECT", "Current password is incorrect.");
        }
        PasswordPolicy.check(request.newPassword(), user.getEmail(), "newPassword");
        user.changePasswordHash(passwordEncoder.encode(request.newPassword()));
        sessions.revokeAllForUser(user.getId(), caller.sessionId(), AuthSession.RevokeReason.PASSWORD_CHANGED);
        User reloaded = users.findById(caller.id()).orElseThrow();
        AccessTokenService.IssuedAccessToken token = accessTokens.issue(reloaded, caller.sessionId());
        return new LoginResult(AuthTokenResponse.of(token, AccountResponse.of(reloaded, users.rolesOf(reloaded.getId()))),
                null);
    }

    private LoginResult issue(long userId, AuthSessionService.NewRefreshToken refresh) {
        User user = users.findById(userId).orElseThrow();
        AccessTokenService.IssuedAccessToken token = accessTokens.issue(user, refresh.sessionId());
        return new LoginResult(AuthTokenResponse.of(token, AccountResponse.of(user, users.rolesOf(userId))),
                refresh.rawToken());
    }

    private static ApiException locked(Instant until, Instant now) {
        long seconds = Math.max(1, until.getEpochSecond() - now.getEpochSecond());
        return new ApiException(ErrorCode.LOGIN_LOCKED, ErrorCode.LOGIN_LOCKED.defaultMessage(),
                Map.of("retryAfterSeconds", seconds));
    }

    /** Body plus the raw refresh token for the cookie (null when the cookie is unchanged). */
    record LoginResult(AuthTokenResponse body, String rawRefreshToken) {
    }
}
