package com.evshare.host;

import java.time.Instant;

/** One row of the admin host review queue. */
public record AdminHostSummaryResponse(long hostProfileId, long userId, String email, String fullName,
                                       HostType hostType, String displayName, String legalName, HostStatus status,
                                       Instant submittedAt, Instant reviewedAt) {
}
