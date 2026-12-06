package com.evshare.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PasswordPolicyTest {

    @ParameterizedTest
    @ValueSource(strings = {"abcdefg1", "Charging-2026!", "पासवर्ड12345"})
    void acceptsPasswordsMeetingBrAcc02(String password) {
        assertThat(PasswordPolicy.isAcceptable(password, "user@example.com")).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"short1", "onlyletters", "1234567890", ""})
    void rejectsTooShortOrMissingLetterOrDigit(String password) {
        assertThat(PasswordPolicy.isAcceptable(password, "user@example.com")).isFalse();
    }

    @Test
    void rejectsPasswordEqualToEmailIgnoringCase() {
        assertThat(PasswordPolicy.isAcceptable("User1@Example.com", "user1@example.com")).isFalse();
    }

    @Test
    void rejectsMoreThan72BytesBecauseBcryptWouldTruncate() {
        assertThat(PasswordPolicy.isAcceptable("a1".repeat(36), null)).isTrue();
        assertThat(PasswordPolicy.isAcceptable("a1".repeat(36) + "x", null)).isFalse();
        // 25 three-byte characters = 75 bytes although only 27 characters long
        assertThat(PasswordPolicy.isAcceptable("€".repeat(25) + "a1", null)).isFalse();
    }

    @Test
    void checkReportsAFieldError() {
        assertThatThrownBy(() -> PasswordPolicy.check("weak", "a@b.c", "newPassword"))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                    assertThat(e.fieldErrors()).singleElement().satisfies(f -> {
                        assertThat(f.field()).isEqualTo("newPassword");
                        assertThat(f.code()).isEqualTo("PASSWORD_POLICY");
                    });
                });
    }
}
