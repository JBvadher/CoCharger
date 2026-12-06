package com.evshare.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.user.RoleCode;
import com.evshare.user.UserStatus;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.BadCredentialsException;

class CurrentUserTest {

    @Test
    void oneAccountCanHoldDriverAndHostRoles() {
        CurrentUser user = new CurrentUser(1, "a@b.in", UserStatus.ACTIVE, true, 1,
                Set.of(RoleCode.DRIVER, RoleCode.HOST));
        assertThat(user.hasRole(RoleCode.DRIVER)).isTrue();
        assertThat(user.hasRole(RoleCode.HOST)).isTrue();
        assertThat(user.hasRole(RoleCode.ADMIN)).isFalse();
    }

    @Test
    void verifiedEmailIsRequiredForProtectedCapabilities() {
        assertThatCode(() -> new CurrentUser(1, "a@b.in", UserStatus.ACTIVE, true, 1, Set.of()).requireVerifiedEmail())
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> new CurrentUser(1, "a@b.in", UserStatus.PENDING_VERIFICATION, false, 1, Set.of())
                .requireVerifiedEmail())
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.EMAIL_NOT_VERIFIED));
    }

    @Test
    void perUserResourcesAreLimitedToTheOwnerAndAdmins() {
        CurrentUser driver = new CurrentUser(1, "a@b.in", UserStatus.ACTIVE, true, 1, Set.of(RoleCode.DRIVER));
        CurrentUser admin = new CurrentUser(9, "x@b.in", UserStatus.ACTIVE, true, 1,
                Set.of(RoleCode.DRIVER, RoleCode.ADMIN));
        assertThatCode(() -> driver.requireSelfOrAdmin(1)).doesNotThrowAnyException();
        assertThatCode(() -> admin.requireSelfOrAdmin(1)).doesNotThrowAnyException();
        assertThatThrownBy(() -> driver.requireSelfOrAdmin(2))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.FORBIDDEN));
    }

    @Test
    void securityErrorsMapToStableCodes() {
        assertThat(SecurityErrorHandlers.codeFor(new ApiAuthenticationException(ErrorCode.ACCOUNT_SUSPENDED)))
                .isEqualTo(ErrorCode.ACCOUNT_SUSPENDED);
        assertThat(SecurityErrorHandlers.codeFor(new BadCredentialsException("x")))
                .isEqualTo(ErrorCode.UNAUTHENTICATED);
    }
}
