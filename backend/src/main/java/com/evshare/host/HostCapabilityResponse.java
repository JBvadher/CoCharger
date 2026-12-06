package com.evshare.host;

import com.evshare.user.RoleCode;
import java.time.Instant;
import java.util.Set;
import java.util.TreeSet;

/** Host capability of the caller's account together with the account's roles. Payout details are never included. */
public record HostCapabilityResponse(long userId, HostStatus status, String displayName, String bio,
                                     Instant activatedAt, Set<RoleCode> roles) {

    static HostCapabilityResponse of(HostProfile host, Set<RoleCode> roles) {
        return new HostCapabilityResponse(host.getUserId(), host.getStatus(), host.getDisplayName(), host.getBio(),
                host.getActivatedAt(), new TreeSet<>(roles));
    }
}
