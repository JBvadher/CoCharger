package com.evshare.host;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.security.CurrentUser;
import com.evshare.user.ProfileService;
import com.evshare.user.RoleCode;
import com.evshare.user.UserAccountService;
import com.evshare.user.UserStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HostCapabilityServiceTest {

    static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

    final HostProfileRepository hosts = mock(HostProfileRepository.class);
    final UserAccountService accounts = mock(UserAccountService.class);
    final ProfileService profiles = mock(ProfileService.class);
    final HostCapabilityService service = new HostCapabilityService(hosts, accounts, profiles,
            Clock.fixed(NOW, ZoneOffset.UTC));
    final CurrentUser driver = new CurrentUser(1, "a@b.in", UserStatus.ACTIVE, true, 1, Set.of(RoleCode.DRIVER));
    final EnableHostRequest request = new EnableHostRequest(" Asha ", "  ", true);

    @BeforeEach
    void setUp() {
        when(profiles.phoneOf(1)).thenReturn(Optional.of("+919876543210"));
        when(accounts.rolesOf(1)).thenReturn(EnumSet.of(RoleCode.DRIVER, RoleCode.HOST));
        when(hosts.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void enablingAddsHostRoleAndKeepsDriver() {
        when(hosts.findByUserId(1)).thenReturn(Optional.empty());
        HostCapabilityResponse response = service.enable(driver, request);
        assertThat(response.status()).isEqualTo(HostStatus.ACTIVE);
        assertThat(response.displayName()).isEqualTo("Asha");
        assertThat(response.bio()).isNull();
        assertThat(response.activatedAt()).isEqualTo(NOW);
        assertThat(response.roles()).containsExactly(RoleCode.DRIVER, RoleCode.HOST);
        verify(accounts).grantRole(1, RoleCode.HOST, null);
    }

    @Test
    void unverifiedAccountsCannotBecomeHosts() {
        CurrentUser pending = new CurrentUser(1, "a@b.in", UserStatus.PENDING_VERIFICATION, false, 1,
                Set.of(RoleCode.DRIVER));
        assertThatThrownBy(() -> service.enable(pending, request)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.EMAIL_NOT_VERIFIED));
        verify(accounts, never()).grantRole(1, RoleCode.HOST, null);
    }

    @Test
    void aMobileNumberIsRequired() {
        when(profiles.phoneOf(1)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.enable(driver, request)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.PHONE_REQUIRED));
    }

    @Test
    void suspendedHostCapabilityIsNotReEnabled() {
        HostProfile host = new HostProfile(1, "Asha", null);
        org.springframework.test.util.ReflectionTestUtils.setField(host, "status", HostStatus.SUSPENDED);
        when(hosts.findByUserId(1)).thenReturn(Optional.of(host));
        assertThatThrownBy(() -> service.enable(driver, request)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.HOST_CAPABILITY_SUSPENDED));
        verify(accounts, never()).grantRole(1, RoleCode.HOST, null);
    }

    @Test
    void enablingTwiceChangesNothing() {
        HostProfile host = new HostProfile(1, "Original", "Bio");
        host.activate("Original", "Bio", Instant.EPOCH);
        when(hosts.findByUserId(1)).thenReturn(Optional.of(host));
        HostCapabilityResponse response = service.enable(driver, request);
        assertThat(response.displayName()).isEqualTo("Original");
        assertThat(response.activatedAt()).isEqualTo(Instant.EPOCH);
        verify(hosts, never()).saveAndFlush(any());
    }

    @Test
    void notEnabledIsNotFound() {
        when(hosts.findByUserId(1)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.get(1)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.NOT_FOUND));
    }
}
