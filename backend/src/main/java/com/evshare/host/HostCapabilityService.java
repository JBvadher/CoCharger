package com.evshare.host;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.security.CurrentUser;
import com.evshare.user.ProfileService;
import com.evshare.user.RoleCode;
import com.evshare.user.UserAccountService;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adds the HOST role to an existing driver account (BR-ACC-04, FR-HOST-01/03). The account
 * keeps DRIVER. Requires an ACTIVE account with a verified email (BR-ACC-05) and a mobile
 * number (FR-PROF-02). Calling it again when already a host changes nothing. Payout details
 * are collected later by host onboarding (FR-HOST-02/04) before any payout is made.
 */
@Service
class HostCapabilityService {

    private final HostProfileRepository hosts;
    private final UserAccountService accounts;
    private final ProfileService profiles;
    private final Clock clock;

    HostCapabilityService(HostProfileRepository hosts, UserAccountService accounts, ProfileService profiles,
                          Clock clock) {
        this.hosts = hosts;
        this.accounts = accounts;
        this.profiles = profiles;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    HostCapabilityResponse get(long userId) {
        HostProfile host = hosts.findByUserId(userId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND,
                "Host capability is not enabled on this account."));
        return HostCapabilityResponse.of(host, accounts.rolesOf(userId));
    }

    @Transactional
    HostCapabilityResponse enable(CurrentUser caller, EnableHostRequest request) {
        caller.requireVerifiedEmail();
        long userId = caller.id();
        if (profiles.phoneOf(userId).isEmpty()) {
            throw new ApiException(ErrorCode.PHONE_REQUIRED);
        }
        HostProfile host = hosts.findByUserId(userId).orElse(null);
        if (host != null && host.getStatus() == HostStatus.SUSPENDED) {
            throw new ApiException(ErrorCode.HOST_CAPABILITY_SUSPENDED);
        }
        if (host == null || host.getStatus() == HostStatus.ONBOARDING) {
            String bio = request.bio() == null || request.bio().isBlank() ? null : request.bio().trim();
            if (host == null) {
                host = new HostProfile(userId, request.displayName().trim(), bio);
            }
            host.activate(request.displayName().trim(), bio, clock.instant().truncatedTo(ChronoUnit.MICROS));
            try {
                host = hosts.saveAndFlush(host);
            } catch (DataIntegrityViolationException e) {
                // Two parallel requests: uk_host_profiles_user keeps one row; the other caller retries.
                throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
            }
        }
        accounts.grantRole(userId, RoleCode.HOST, null);
        return HostCapabilityResponse.of(host, accounts.rolesOf(userId));
    }
}
