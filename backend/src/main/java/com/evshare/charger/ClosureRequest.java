package com.evshare.charger;

import jakarta.validation.constraints.Size;

/**
 * Temporary closure: the listing takes no bookings from {@code from} (default now) until
 * {@code until} ({@code null} = until the host reopens it). Times as in {@link BlockRequest}.
 */
public record ClosureRequest(@Size(max = 40) String from, @Size(max = 40) String until,
                             @Size(max = 255) String reason) {
}
