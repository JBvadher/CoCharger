package com.evshare.security;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.user.RoleCode;
import com.evshare.user.UserStatus;
import java.util.Set;

/**
 * The authenticated caller, built per request from the access token and the current database
 * state (docs/architecture.md §5.3). Inject with {@code @AuthenticationPrincipal CurrentUser}.
 *
 * @param sessionId the login session (refresh-token family) the access token belongs to
 */
public record CurrentUser(long id, String email, UserStatus status, boolean emailVerified, long sessionId,
                          Set<RoleCode> roles) {

    public boolean hasRole(RoleCode role) {
        return roles.contains(role);
    }

    /**
     * Capability check for actions that need an ACTIVE account with a verified email: booking,
     * host onboarding, listings, reviews (BR-ACC-05, FR-AUTH-08).
     */
    public void requireVerifiedEmail() {
        if (!emailVerified || status != UserStatus.ACTIVE) {
            throw new ApiException(ErrorCode.EMAIL_NOT_VERIFIED);
        }
    }

    /** Owner-or-admin rule for per-user resources: other users get {@code 403 FORBIDDEN}. */
    public void requireSelfOrAdmin(long userId) {
        if (id != userId && !hasRole(RoleCode.ADMIN)) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
    }
}
