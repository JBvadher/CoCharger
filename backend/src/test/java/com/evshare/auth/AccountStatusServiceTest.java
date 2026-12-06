package com.evshare.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.evshare.common.audit.AuditLogService;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.security.CurrentUser;
import com.evshare.user.RoleCode;
import com.evshare.user.User;
import com.evshare.user.UserAccountService;
import com.evshare.user.UserStatus;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Admin activation/deactivation rules (BR-ACC-09). */
class AccountStatusServiceTest {

    final UserAccountService users = mock(UserAccountService.class);
    final AuthSessionService sessions = mock(AuthSessionService.class);
    final AuditLogService audit = mock(AuditLogService.class);
    final AccountStatusService service = new AccountStatusService(users, sessions, audit);
    final CurrentUser admin = new CurrentUser(1, "admin@x.in", UserStatus.ACTIVE, true, 1,
            Set.of(RoleCode.ADMIN, RoleCode.DRIVER));

    @Test
    void adminCannotDeactivateOwnAccount() {
        assertThatThrownBy(() -> service.deactivate(admin, 1, "test", null))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.SELF_ACTION_NOT_ALLOWED));
        verifyNoInteractions(sessions, audit);
    }

    @Test
    void lastActiveAdminCannotBeDeactivated() {
        User target = target(2, UserStatus.ACTIVE);
        when(users.rolesOf(2)).thenReturn(EnumSet.of(RoleCode.ADMIN));
        when(users.countActiveWithRoleExcluding(RoleCode.ADMIN, 2)).thenReturn(0L);
        assertThatThrownBy(() -> service.deactivate(admin, 2, "test", null))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.ACCOUNT_STATE_CONFLICT));
        verify(users, never()).suspend(target);
    }

    @Test
    void deactivationSuspendsRevokesSessionsAndAudits() {
        User target = target(2, UserStatus.ACTIVE);
        when(users.rolesOf(2)).thenReturn(EnumSet.of(RoleCode.DRIVER, RoleCode.HOST));
        service.deactivate(admin, 2, "Fraud report", "10.0.0.9");
        verify(users).suspend(target);
        verify(sessions).revokeAllForUser(2, -1, AuthSession.RevokeReason.ACCOUNT_DEACTIVATED);
        verify(audit).record(1L, "USER_SUSPENDED", "USER", 2L, "Fraud report", "10.0.0.9");
    }

    @Test
    void deletedAccountsCannotBeChangedAndUnknownIsNotFound() {
        target(3, UserStatus.DELETED);
        assertThatThrownBy(() -> service.activate(admin, 3, "x", null))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.ACCOUNT_STATE_CONFLICT));
        when(users.findById(4)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.activate(admin, 4, "x", null))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.NOT_FOUND));
    }

    @Test
    void activatingAnAccountThatIsNotSuspendedChangesNothing() {
        User target = target(2, UserStatus.ACTIVE);
        when(users.rolesOf(anyLong())).thenReturn(EnumSet.of(RoleCode.DRIVER));
        service.activate(admin, 2, "x", null);
        verify(users, never()).reactivate(any());
        verifyNoInteractions(audit);
        assertThat(target.getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    private User target(long id, UserStatus status) {
        User user = mock(User.class);
        when(user.getId()).thenReturn(id);
        when(user.getStatus()).thenReturn(status);
        when(users.findById(id)).thenReturn(Optional.of(user));
        return user;
    }
}
