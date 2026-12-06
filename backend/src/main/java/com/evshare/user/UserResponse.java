package com.evshare.user;

import java.time.Instant;
import java.util.Set;
import java.util.TreeSet;

/**
 * An account with its roles and profile, for the owner or an admin. Never contains the password
 * hash, token version, login counters, refresh tokens or verification tokens.
 */
public record UserResponse(long id, String email, UserStatus status, boolean emailVerified, Set<RoleCode> roles,
                           Instant createdAt, Instant lastLoginAt, ProfileResponse profile) {

    static UserResponse of(User user, Set<RoleCode> roles, UserProfile profile) {
        return new UserResponse(user.getId(), user.getEmail(), user.getStatus(), user.isEmailVerified(),
                new TreeSet<>(roles), user.getCreatedAt(), user.getLastLoginAt(),
                profile == null ? null : ProfileResponse.of(profile, user.getEmail()));
    }
}
