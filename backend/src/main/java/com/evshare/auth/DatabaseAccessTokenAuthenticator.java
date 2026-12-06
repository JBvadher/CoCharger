package com.evshare.auth;

import com.evshare.common.error.ErrorCode;
import com.evshare.security.AccessTokenAuthenticator;
import com.evshare.security.ApiAuthenticationException;
import com.evshare.security.CurrentUser;
import com.evshare.security.CurrentUserAuthentication;
import com.evshare.user.RoleCode;
import com.evshare.user.User;
import com.evshare.user.UserAccountService;
import com.evshare.user.UserStatus;
import java.util.List;
import java.util.Set;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Component;

/**
 * Turns a signature- and expiry-checked JWT into a {@link CurrentUser} after checking the
 * database (docs/architecture.md §5.3): the user exists and is not suspended or deleted, the
 * token version matches (password change, reset and deactivation revoke all access tokens),
 * and the login session is not revoked (logout revokes immediately). Roles come from
 * {@code user_roles}, so a user holding DRIVER and HOST gets both authorities.
 */
@Component
class DatabaseAccessTokenAuthenticator implements AccessTokenAuthenticator {

    private final UserAccountService users;
    private final AuthSessionService sessions;

    DatabaseAccessTokenAuthenticator(UserAccountService users, AuthSessionService sessions) {
        this.users = users;
        this.sessions = sessions;
    }

    @Override
    public AbstractAuthenticationToken authenticate(Jwt jwt) {
        long userId;
        long sessionId;
        long tokenVersion;
        try {
            userId = Long.parseLong(jwt.getSubject());
            sessionId = ((Number) jwt.getClaims().get(AccessTokenService.CLAIM_SESSION)).longValue();
            tokenVersion = ((Number) jwt.getClaims().get(AccessTokenService.CLAIM_TOKEN_VERSION)).longValue();
        } catch (RuntimeException e) {
            throw new InvalidBearerTokenException("Malformed access token claims");
        }
        User user = users.findById(userId).orElseThrow(() -> new InvalidBearerTokenException("Unknown user"));
        if (user.getStatus() == UserStatus.SUSPENDED) {
            throw new ApiAuthenticationException(ErrorCode.ACCOUNT_SUSPENDED);
        }
        if (user.getStatus() == UserStatus.DELETED || user.getTokenVersion() != tokenVersion) {
            throw new InvalidBearerTokenException("Access token revoked");
        }
        if (!sessions.isActive(sessionId, userId)) {
            throw new InvalidBearerTokenException("Session ended");
        }
        Set<RoleCode> roles = users.rolesOf(userId);
        List<SimpleGrantedAuthority> authorities = roles.stream()
                .map(role -> new SimpleGrantedAuthority(role.authority()))
                .toList();
        CurrentUser principal = new CurrentUser(userId, user.getEmail(), user.getStatus(), user.isEmailVerified(),
                sessionId, Set.copyOf(roles));
        return new CurrentUserAuthentication(principal, jwt, authorities);
    }
}
