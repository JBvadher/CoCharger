package com.evshare.auth;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.evshare.common.audit.AuditLogService;
import com.evshare.user.RoleCode;
import com.evshare.user.User;
import com.evshare.user.UserAccountService;
import com.evshare.user.UserStatus;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AdminBootstrapTest {

    final UserAccountService users = mock(UserAccountService.class);
    final AuditLogService audit = mock(AuditLogService.class);

    @Test
    void grantsAdminToTheConfiguredAccountWhenNoAdminExists() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(5L);
        when(user.getStatus()).thenReturn(UserStatus.ACTIVE);
        when(users.findByEmail("boss@evshare.in")).thenReturn(Optional.of(user));
        bootstrap("boss@evshare.in").run(null);
        verify(users).grantRole(5L, RoleCode.ADMIN, null);
        verify(audit).record(null, "ADMIN_BOOTSTRAPPED", "USER", 5L, "ADMIN_BOOTSTRAP_EMAIL", null);
    }

    @Test
    void doesNothingOnceAnAdminExistsOrWithoutConfiguration() {
        when(users.anyUserHasRole(RoleCode.ADMIN)).thenReturn(true);
        bootstrap("boss@evshare.in").run(null);
        bootstrap("").run(null);
        verify(users, never()).grantRole(anyLong(), any(), any());
    }

    private AdminBootstrap bootstrap(String email) {
        AuthProperties p = AuthTestData.properties();
        AuthProperties withEmail = new AuthProperties(p.jwtSecret(), false, p.jwtIssuer(), p.accessTokenTtl(),
                p.refreshTokenTtl(), p.emailVerificationTtl(), p.passwordResetTtl(), 5, p.refreshCookieName(), true,
                10, false, email, "v", "v");
        return new AdminBootstrap(withEmail, users, audit);
    }
}
