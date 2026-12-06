package com.evshare.auth;

import com.evshare.common.audit.AuditLogService;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.security.CurrentUser;
import com.evshare.user.RoleCode;
import com.evshare.user.User;
import com.evshare.user.UserAccountService;
import com.evshare.user.UserStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admin account deactivation and reactivation (FR-ADM-02 account part, FR-AUTH-09, BR-ACC-09).
 * Deactivation sets {@code SUSPENDED}, revokes all sessions and access tokens at once, and is
 * audited. Effects on bookings and listings (BR-ACC-07) are added with those modules.
 */
@Service
class AccountStatusService {

    private final UserAccountService users;
    private final AuthSessionService sessions;
    private final AuditLogService audit;

    AccountStatusService(UserAccountService users, AuthSessionService sessions, AuditLogService audit) {
        this.users = users;
        this.sessions = sessions;
        this.audit = audit;
    }

    @Transactional
    AccountResponse deactivate(CurrentUser admin, long userId, String reason, String ipAddress) {
        User user = load(admin, userId);
        if (user.getStatus() == UserStatus.SUSPENDED) {
            return AccountResponse.of(user, users.rolesOf(userId));
        }
        boolean isAdmin = users.rolesOf(userId).contains(RoleCode.ADMIN);
        if (isAdmin && user.getStatus() == UserStatus.ACTIVE
                && users.countActiveWithRoleExcluding(RoleCode.ADMIN, userId) == 0) {
            throw new ApiException(ErrorCode.ACCOUNT_STATE_CONFLICT, "At least one active admin must remain.");
        }
        users.suspend(user);
        sessions.revokeAllForUser(userId, -1, AuthSession.RevokeReason.ACCOUNT_DEACTIVATED);
        audit.record(admin.id(), "USER_SUSPENDED", "USER", userId, reason, ipAddress);
        return AccountResponse.of(users.findById(userId).orElseThrow(), users.rolesOf(userId));
    }

    @Transactional
    AccountResponse activate(CurrentUser admin, long userId, String reason, String ipAddress) {
        User user = load(admin, userId);
        if (user.getStatus() != UserStatus.SUSPENDED) {
            return AccountResponse.of(user, users.rolesOf(userId));
        }
        users.reactivate(user);
        audit.record(admin.id(), "USER_REACTIVATED", "USER", userId, reason, ipAddress);
        return AccountResponse.of(user, users.rolesOf(userId));
    }

    private User load(CurrentUser admin, long userId) {
        if (admin.id() == userId) {
            throw new ApiException(ErrorCode.SELF_ACTION_NOT_ALLOWED);
        }
        User user = users.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        if (user.getStatus() == UserStatus.DELETED) {
            throw new ApiException(ErrorCode.ACCOUNT_STATE_CONFLICT, "Deleted accounts cannot be changed.");
        }
        return user;
    }
}
