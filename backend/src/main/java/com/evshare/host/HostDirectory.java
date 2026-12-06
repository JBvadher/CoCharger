package com.evshare.host;

import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read access to a host's verification state for other modules (charger listings). Listing
 * chargers needs a VERIFIED host (BR-CHG-04); a SUSPENDED host cannot change listings.
 */
@Service
public class HostDirectory {

    private final HostProfileRepository hosts;

    HostDirectory(HostProfileRepository hosts) {
        this.hosts = hosts;
    }

    @Transactional(readOnly = true)
    public Optional<HostInfo> findByUserId(long userId) {
        return hosts.findByUserId(userId).map(HostDirectory::info);
    }

    @Transactional(readOnly = true)
    public Optional<HostInfo> findById(long hostProfileId) {
        return hosts.findById(hostProfileId).map(HostDirectory::info);
    }

    /**
     * Locks the host's {@code host_profiles} row until the caller's transaction ends, so listing
     * changes of one host (e.g. the listing limit) run one at a time and cannot interleave with
     * an admin suspending the host.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<HostInfo> lockByUserId(long userId) {
        return hosts.lockByUserId(userId).map(HostDirectory::info);
    }

    private static HostInfo info(HostProfile host) {
        return new HostInfo(host.getId(), host.getUserId(), host.getDisplayName(), host.getStatus());
    }

    public record HostInfo(long hostProfileId, long userId, String displayName, HostStatus status) {
    }
}
