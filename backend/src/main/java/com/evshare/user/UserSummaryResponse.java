package com.evshare.user;

import java.time.Instant;
import java.util.Set;
import java.util.TreeSet;

/** One row of the admin user list. */
public record UserSummaryResponse(long id, String email, String fullName, UserStatus status, boolean emailVerified,
                                  Set<RoleCode> roles, Instant createdAt) {

    static UserSummaryResponse of(User user, UserProfile profile, Set<RoleCode> roles) {
        return new UserSummaryResponse(user.getId(), user.getEmail(), profile == null ? null : profile.getFullName(),
                user.getStatus(), user.isEmailVerified(), new TreeSet<>(roles), user.getCreatedAt());
    }
}
