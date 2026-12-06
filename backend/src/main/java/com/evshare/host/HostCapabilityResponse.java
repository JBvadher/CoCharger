package com.evshare.host;

import com.evshare.user.RoleCode;
import java.time.Instant;
import java.util.Set;
import java.util.TreeSet;

/**
 * Host capability of the caller's account together with the account's roles. Payout details are
 * never included. Full onboarding details are at {@code GET /api/v1/host/onboarding}.
 */
public record HostCapabilityResponse(long userId, long hostProfileId, HostStatus status, HostType hostType,
                                     String displayName, String bio, Instant verifiedAt, Set<RoleCode> roles) {

    static HostCapabilityResponse of(HostProfile host, Set<RoleCode> roles) {
        return new HostCapabilityResponse(host.getUserId(), host.getId(), host.getStatus(), host.getHostType(),
                host.getDisplayName(), host.getBio(), host.getActivatedAt(), new TreeSet<>(roles));
    }
}
