package com.evshare.user;

/**
 * Role codes stored in {@code roles.code}. A user holds any combination: every account has
 * {@link #DRIVER}; {@link #HOST} is added to the same account by host onboarding;
 * {@link #ADMIN} is only granted by bootstrap or another admin (BR-ACC-04, BR-ACC-09).
 */
public enum RoleCode {
    DRIVER,
    HOST,
    ADMIN;

    /** Spring Security authority name, e.g. {@code ROLE_HOST}. */
    public String authority() {
        return "ROLE_" + name();
    }
}
