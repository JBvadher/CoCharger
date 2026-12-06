package com.evshare.auth;

import com.evshare.common.error.ApiException;
import java.nio.charset.StandardCharsets;

/**
 * BR-ACC-02: 8–72 characters, at most 72 bytes in UTF-8 (the BCrypt input limit), at least one
 * letter and one digit, and not equal to the email address.
 */
final class PasswordPolicy {

    static final int MIN_LENGTH = 8;
    static final int MAX_BYTES = 72;
    static final String MESSAGE =
            "Password must be 8 to 72 characters with at least one letter and one digit, and must not be your email.";

    private PasswordPolicy() {
    }

    static boolean isAcceptable(String password, String email) {
        if (password == null || password.length() < MIN_LENGTH
                || password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            return false;
        }
        boolean letter = password.codePoints().anyMatch(Character::isLetter);
        boolean digit = password.codePoints().anyMatch(Character::isDigit);
        return letter && digit && (email == null || !password.trim().equalsIgnoreCase(email.trim()));
    }

    /** Throws 400 VALIDATION_FAILED with a field error on {@code field}. */
    static void check(String password, String email, String field) {
        if (!isAcceptable(password, email)) {
            throw ApiException.invalidField(field, "PASSWORD_POLICY", MESSAGE);
        }
    }
}
