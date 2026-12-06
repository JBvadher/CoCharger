package com.evshare.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.user.RoleCode;
import com.evshare.user.User;
import com.evshare.user.UserAccountService;
import com.evshare.user.UserStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Login decision logic (FR-AUTH-03, 04, 09; BR-ACC-06) with mocked collaborators. */
class AuthServiceTest {

    static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

    final UserAccountService users = mock(UserAccountService.class);
    final AuthSessionService sessions = mock(AuthSessionService.class);
    final AccessTokenService accessTokens = mock(AccessTokenService.class);
    final PasswordEncoder encoder = mock(PasswordEncoder.class);
    final AuthSettings settings = mock(AuthSettings.class);
    AuthService service;

    @BeforeEach
    void setUp() {
        when(encoder.encode(anyString())).thenReturn("$2a$12$dummy");
        when(settings.maxFailedLogins()).thenReturn(5);
        when(settings.lockoutDuration()).thenReturn(Duration.ofMinutes(15));
        when(accessTokens.issue(any(), anyLong()))
                .thenReturn(new AccessTokenService.IssuedAccessToken("jwt", 900));
        when(users.rolesOf(anyLong())).thenReturn(EnumSet.of(RoleCode.DRIVER, RoleCode.HOST));
        service = new AuthService(users, sessions, accessTokens, mock(EmailVerificationService.class),
                mock(TermsAcceptanceRepository.class), encoder, settings, AuthTestData.properties(),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void unknownEmailGetsTheSameErrorAsAWrongPasswordAndStillHashes() {
        when(users.findByEmail("nobody@example.com")).thenReturn(Optional.empty());
        assertCode(() -> login("nobody@example.com", "whatever1"), ErrorCode.INVALID_CREDENTIALS);
        verify(encoder).matches(eq("whatever1"), anyString());
    }

    @Test
    void wrongPasswordIsCountedAndReturnsInvalidCredentials() {
        User user = user(UserStatus.ACTIVE, null);
        when(encoder.matches("wrong-pass1", "hash")).thenReturn(false);
        assertCode(() -> login("a@b.in", "wrong-pass1"), ErrorCode.INVALID_CREDENTIALS);
        verify(users).recordFailedLogin(1L, 5, NOW.plus(Duration.ofMinutes(15)));
        verify(sessions, never()).start(anyLong(), any(), any());
    }

    @Test
    void attemptThatReachesTheThresholdLocksLogin() {
        user(UserStatus.ACTIVE, null);
        when(users.recordFailedLogin(anyLong(), anyInt(), any())).thenReturn(true);
        assertThatThrownBy(() -> login("a@b.in", "wrong-pass1")).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.code()).isEqualTo(ErrorCode.LOGIN_LOCKED);
            assertThat(e.details()).containsEntry("retryAfterSeconds", 900L);
        });
    }

    @Test
    void lockedAccountIsRejectedBeforeThePasswordIsChecked() {
        user(UserStatus.ACTIVE, NOW.plusSeconds(60));
        assertCode(() -> login("a@b.in", "right-pass1"), ErrorCode.LOGIN_LOCKED);
        verify(encoder, never()).matches("right-pass1", "hash");
    }

    @Test
    void suspendedAccountWithCorrectPasswordGets403() {
        user(UserStatus.SUSPENDED, null);
        when(encoder.matches("right-pass1", "hash")).thenReturn(true);
        assertCode(() -> login("a@b.in", "right-pass1"), ErrorCode.ACCOUNT_SUSPENDED);
        verify(sessions, never()).start(anyLong(), any(), any());
    }

    @Test
    void deletedAccountLooksUnknown() {
        user(UserStatus.DELETED, null);
        assertCode(() -> login("a@b.in", "right-pass1"), ErrorCode.INVALID_CREDENTIALS);
    }

    @Test
    void successStartsASessionResetsCountersAndUpgradesWeakHashes() {
        User user = user(UserStatus.PENDING_VERIFICATION, NOW.minusSeconds(1));
        when(encoder.matches("right-pass1", "hash")).thenReturn(true);
        when(encoder.upgradeEncoding("hash")).thenReturn(true);
        when(users.findById(1L)).thenReturn(Optional.of(user));
        when(sessions.start(1L, "10.0.0.1", "JUnit"))
                .thenReturn(new AuthSessionService.NewRefreshToken(9L, 1L, "raw-refresh"));

        AuthService.LoginResult result = login("a@b.in", "right-pass1");

        assertThat(result.rawRefreshToken()).isEqualTo("raw-refresh");
        assertThat(result.body().accessToken()).isEqualTo("jwt");
        assertThat(result.body().tokenType()).isEqualTo("Bearer");
        assertThat(result.body().user().roles()).containsExactly(RoleCode.DRIVER, RoleCode.HOST);
        verify(users).upgradePasswordHash(1L, "$2a$12$dummy");
        verify(users).recordSuccessfulLogin(1L, NOW);
        verify(accessTokens).issue(user, 9L);
    }

    private AuthService.LoginResult login(String email, String password) {
        return service.login(new LoginRequest(email, password), "10.0.0.1", "JUnit");
    }

    private User user(UserStatus status, Instant lockedUntil) {
        User user = mock(User.class);
        when(user.getId()).thenReturn(1L);
        when(user.getEmail()).thenReturn("a@b.in");
        when(user.getPasswordHash()).thenReturn("hash");
        when(user.getStatus()).thenReturn(status);
        when(user.getLoginLockedUntil()).thenReturn(lockedUntil);
        when(users.findByEmail("a@b.in")).thenReturn(Optional.of(user));
        return user;
    }

    private static void assertCode(Runnable call, ErrorCode code) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(code));
    }
}
