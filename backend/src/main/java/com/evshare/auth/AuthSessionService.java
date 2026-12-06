package com.evshare.auth;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Login sessions and their rotating refresh tokens (docs/architecture.md §5.1).
 * <ul>
 *   <li>Each refresh exchanges the presented token for a new one in the same session.</li>
 *   <li>Presenting an already-exchanged token means it was copied: the whole session is
 *       revoked (theft detection), so both the thief and the user must log in again.</li>
 *   <li>Revoking a session also rejects its access tokens on the next request.</li>
 * </ul>
 */
@Service
class AuthSessionService {

    private static final Logger log = LoggerFactory.getLogger(AuthSessionService.class);
    static final String SESSION_ENDED = "Your session has ended. Please log in again.";

    private final AuthSessionRepository sessions;
    private final RefreshTokenRepository tokens;
    private final AuthProperties properties;
    private final Clock clock;

    AuthSessionService(AuthSessionRepository sessions, RefreshTokenRepository tokens, AuthProperties properties,
                       Clock clock) {
        this.sessions = sessions;
        this.tokens = tokens;
        this.properties = properties;
        this.clock = clock;
    }

    /** New session with its first refresh token. */
    @Transactional(propagation = Propagation.MANDATORY)
    NewRefreshToken start(long userId, String ipAddress, String userAgent) {
        Instant now = Instant.now(clock);
        AuthSession session = sessions.save(new AuthSession(userId, now, ipAddress, userAgent));
        return new NewRefreshToken(session.getId(), userId, issueToken(session.getId(), now));
    }

    /**
     * Exchanges a refresh token for a new one. Throws 401 when the token is unknown, expired,
     * already used (and then revokes the session) or its session is revoked. The caller's
     * transaction must not roll back on {@link ApiException} so the theft revocation is kept.
     */
    @Transactional(propagation = Propagation.MANDATORY, noRollbackFor = ApiException.class)
    NewRefreshToken rotate(String rawToken) {
        if (!SecureTokens.looksValid(rawToken)) {
            throw sessionEnded();
        }
        RefreshToken token = tokens.findByHashForUpdate(SecureTokens.hash(rawToken)).orElseThrow(this::sessionEnded);
        AuthSession session = sessions.findById(token.getSessionId()).orElseThrow(this::sessionEnded);
        Instant now = Instant.now(clock);
        if (session.isRevoked()) {
            throw sessionEnded();
        }
        if (token.isUsed()) {
            session.revoke(AuthSession.RevokeReason.REUSE_DETECTED, now);
            log.warn("Refresh token reuse detected; session {} of user {} revoked", session.getId(),
                    session.getUserId());
            throw sessionEnded();
        }
        if (token.isExpired(now)) {
            throw sessionEnded();
        }
        token.markUsed(now);
        session.touch(now);
        return new NewRefreshToken(session.getId(), session.getUserId(), issueToken(session.getId(), now));
    }

    /** Session id of a refresh token in any state, without changing it. */
    @Transactional(readOnly = true)
    Optional<Long> sessionOf(String rawToken) {
        if (!SecureTokens.looksValid(rawToken)) {
            return Optional.empty();
        }
        return tokens.findByTokenHash(SecureTokens.hash(rawToken)).map(RefreshToken::getSessionId);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    void revoke(long sessionId, AuthSession.RevokeReason reason) {
        sessions.findById(sessionId).ifPresent(s -> s.revoke(reason, Instant.now(clock)));
    }

    /** Revokes every session of the user except {@code keepSessionId} (pass -1 to revoke all). */
    @Transactional(propagation = Propagation.MANDATORY)
    int revokeAllForUser(long userId, long keepSessionId, AuthSession.RevokeReason reason) {
        return sessions.revokeAllForUserExcept(userId, keepSessionId, reason, Instant.now(clock));
    }

    @Transactional(readOnly = true)
    boolean isActive(long sessionId, long userId) {
        return sessions.isActive(sessionId, userId);
    }

    private String issueToken(long sessionId, Instant now) {
        String raw = SecureTokens.newToken();
        tokens.save(new RefreshToken(sessionId, SecureTokens.hash(raw), now, now.plus(properties.refreshTokenTtl())));
        return raw;
    }

    private ApiException sessionEnded() {
        return new ApiException(ErrorCode.UNAUTHENTICATED, SESSION_ENDED);
    }

    /** A freshly issued raw refresh token (only ever sent in the cookie). */
    record NewRefreshToken(long sessionId, long userId, String rawToken) {
    }
}
