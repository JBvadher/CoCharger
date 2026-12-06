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
import java.time.Instant;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HostCapabilityServiceTest {


    final HostProfileRepository hosts = mock(HostProfileRepository.class);
    final UserAccountService accounts = mock(UserAccountService.class);
    final ProfileService profiles = mock(ProfileService.class);
    final HostOnboardingService onboarding = mock(HostOnboardingService.class);
    final HostCapabilityService service = new HostCapabilityService(hosts, accounts, profiles, onboarding);
    final CurrentUser driver = new CurrentUser(1, "a@b.in", UserStatus.ACTIVE, true, 1, Set.of(RoleCode.DRIVER));
    final EnableHostRequest request = new EnableHostRequest(" Asha ", "  ", null, null);

    @BeforeEach
    void setUp() {
        when(profiles.phoneOf(1)).thenReturn(Optional.of("+919876543210"));
        when(accounts.rolesOf(1)).thenReturn(EnumSet.of(RoleCode.DRIVER, RoleCode.HOST));
        when(hosts.saveAndFlush(any())).thenAnswer(inv -> {
            HostProfile host = inv.getArgument(0);
            org.springframework.test.util.ReflectionTestUtils.setField(host, "id", 10L);
            return host;
        });
    }

    @Test
    void enablingAddsHostRoleAndKeepsDriver() {
        when(hosts.findByUserId(1)).thenReturn(Optional.empty());
        HostCapabilityResponse response = service.enable(driver, request, "127.0.0.1");
        assertThat(response.status()).as("onboarding starts in DRAFT").isEqualTo(HostStatus.DRAFT);
        assertThat(response.hostType()).isEqualTo(HostType.INDIVIDUAL);
        assertThat(response.displayName()).isEqualTo("Asha");
        assertThat(response.bio()).isNull();
        assertThat(response.verifiedAt()).isNull();
        assertThat(response.roles()).containsExactly(RoleCode.DRIVER, RoleCode.HOST);
        verify(accounts).grantRole(1, RoleCode.HOST, null);
        verify(onboarding, never()).recordAgreement(any(), any());
    }

    @Test
    void agreementCanBeAcceptedWhenBecomingAHost() {
        when(hosts.findByUserId(1)).thenReturn(Optional.empty());
        HostCapabilityResponse response = service.enable(driver,
                new EnableHostRequest("Asha Charging", null, HostType.BUSINESS, true), "10.0.0.1");
        assertThat(response.hostType()).isEqualTo(HostType.BUSINESS);
        verify(onboarding).recordAgreement(any(), org.mockito.ArgumentMatchers.eq("10.0.0.1"));
    }

    @Test
    void unverifiedAccountsCannotBecomeHosts() {
        CurrentUser pending = new CurrentUser(1, "a@b.in", UserStatus.PENDING_VERIFICATION, false, 1,
                Set.of(RoleCode.DRIVER));
        assertThatThrownBy(() -> service.enable(pending, request, null)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.EMAIL_NOT_VERIFIED));
        verify(accounts, never()).grantRole(1, RoleCode.HOST, null);
    }

    @Test
    void aMobileNumberIsRequired() {
        when(profiles.phoneOf(1)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.enable(driver, request, null)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.PHONE_REQUIRED));
    }

    @Test
    void suspendedHostCapabilityIsNotReEnabled() {
        HostProfile host = new HostProfile(1, HostType.INDIVIDUAL, "Asha", null);
        org.springframework.test.util.ReflectionTestUtils.setField(host, "status", HostStatus.SUSPENDED);
        when(hosts.findByUserId(1)).thenReturn(Optional.of(host));
        assertThatThrownBy(() -> service.enable(driver, request, null)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.HOST_CAPABILITY_SUSPENDED));
        verify(accounts, never()).grantRole(1, RoleCode.HOST, null);
    }

    @Test
    void enablingTwiceChangesNothing() {
        HostProfile host = new HostProfile(1, HostType.INDIVIDUAL, "Original", "Bio");
        host.approve(9, Instant.EPOCH);
        org.springframework.test.util.ReflectionTestUtils.setField(host, "id", 10L);
        when(hosts.findByUserId(1)).thenReturn(Optional.of(host));
        HostCapabilityResponse response = service.enable(driver, request, null);
        assertThat(response.displayName()).isEqualTo("Original");
        assertThat(response.status()).isEqualTo(HostStatus.VERIFIED);
        assertThat(response.verifiedAt()).isEqualTo(Instant.EPOCH);
        verify(hosts, never()).saveAndFlush(any());
    }

    @Test
    void notEnabledIsNotFound() {
        when(hosts.findByUserId(1)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.get(1)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.NOT_FOUND));
    }
}
