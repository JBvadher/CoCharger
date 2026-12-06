package com.evshare.auth;

import com.evshare.security.CurrentUser;
import com.evshare.user.RoleCode;
import com.evshare.user.User;
import com.evshare.user.UserStatus;
import java.util.Set;
import java.util.TreeSet;

/**
 * The account as the API exposes it: identity, status and roles only (no profile fields yet).
 * {@code roles} may contain several values, e.g. {@code ["DRIVER","HOST"]} for one account.
 */
public record AccountResponse(long id, String email, UserStatus status, boolean emailVerified, Set<RoleCode> roles) {

    static AccountResponse of(User user, Set<RoleCode> roles) {
        return new AccountResponse(user.getId(), user.getEmail(), user.getStatus(), user.isEmailVerified(),
                new TreeSet<>(roles));
    }

    static AccountResponse of(CurrentUser user) {
        return new AccountResponse(user.id(), user.email(), user.status(), user.emailVerified(),
                new TreeSet<>(user.roles()));
    }
}
