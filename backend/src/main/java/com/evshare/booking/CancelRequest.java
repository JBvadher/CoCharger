package com.evshare.booking;

import jakarta.validation.constraints.Size;

/** Optional reason of a driver's cancellation. */
public record CancelRequest(@Size(max = 500) String reason) {
}
