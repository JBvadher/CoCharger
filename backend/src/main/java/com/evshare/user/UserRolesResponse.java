package com.evshare.user;

import java.util.Set;
import java.util.TreeSet;

/** Roles held by one account; DRIVER and HOST can appear together (BR-ACC-04). */
public record UserRolesResponse(long userId, Set<RoleCode> roles) {

    static UserRolesResponse of(long userId, Set<RoleCode> roles) {
        return new UserRolesResponse(userId, new TreeSet<>(roles));
    }
}
