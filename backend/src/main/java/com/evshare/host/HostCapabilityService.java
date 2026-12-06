package com.evshare.host;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.security.CurrentUser;
import com.evshare.user.ProfileService;
import com.evshare.user.RoleCode;
import com.evshare.user.UserAccountService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Become a host": adds the HOST role to an existing driver account and starts host onboarding
 * in DRAFT (BR-ACC-04, FR-HOST-01). The account keeps DRIVER; no second account is created.
 * Requires an ACTIVE account with a verified email (BR-ACC-05) and a mobile number (FR-PROF-02).
 * Calling it again changes nothing. Listing chargers needs the host to be VERIFIED, which happens
 * through onboarding ({@link HostOnboardingService}) and admin review ({@link HostReviewService}).
 */
@Service
class HostCapabilityService {

    private final HostProfileRepository hosts;
    private final UserAccountService accounts;
    private final ProfileService profiles;
    private final HostOnboardingService onboarding;

    HostCapabilityService(HostProfileRepository hosts, UserAccountService accounts, ProfileService profiles,
                          HostOnboardingService onboarding) {
        this.hosts = hosts;
        this.accounts = accounts;
        this.profiles = profiles;
        this.onboarding = onboarding;
    }

    @Transactional(readOnly = true)
    HostCapabilityResponse get(long userId) {
        HostProfile host = hosts.findByUserId(userId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND,
                "Host capability is not enabled on this account."));
        return HostCapabilityResponse.of(host, accounts.rolesOf(userId));
    }

    @Transactional
    HostCapabilityResponse enable(CurrentUser caller, EnableHostRequest request, String ipAddress) {
        caller.requireVerifiedEmail();
        long userId = caller.id();
        if (profiles.phoneOf(userId).isEmpty()) {
            throw new ApiException(ErrorCode.PHONE_REQUIRED);
        }
        HostProfile host = hosts.findByUserId(userId).orElse(null);
        if (host != null && host.getStatus() == HostStatus.SUSPENDED) {
            throw new ApiException(ErrorCode.HOST_CAPABILITY_SUSPENDED);
        }
        if (host == null) {
            String bio = request.bio() == null || request.bio().isBlank() ? null : request.bio().trim();
            HostType type = request.hostType() == null ? HostType.INDIVIDUAL : request.hostType();
            host = new HostProfile(userId, type, request.displayName().trim(), bio);
            try {
                host = hosts.saveAndFlush(host);
            } catch (DataIntegrityViolationException e) {
                // Two parallel requests: uk_host_profiles_user keeps one row; the other caller retries.
                throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
            }
            if (Boolean.TRUE.equals(request.acceptHostTerms())) {
                onboarding.recordAgreement(host, ipAddress);
                host = hosts.saveAndFlush(host);
            }
        }
        accounts.grantRole(userId, RoleCode.HOST, null);
        return HostCapabilityResponse.of(host, accounts.rolesOf(userId));
    }
}
