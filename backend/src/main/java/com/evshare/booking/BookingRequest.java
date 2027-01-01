package com.evshare.booking;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;

/**
 * Requested booking, for a quote or a reservation. There is deliberately no price: any amount a
 * client sends is ignored (BR-PAY-04).
 *
 * @param startAt an instant with {@code Z} or an offset, as returned by the availability endpoint
 */
public record BookingRequest(@NotNull Long chargerId, @NotNull Long vehicleId, @NotNull Instant startAt,
                             @NotNull @Min(1) @Max(1440) Integer durationMinutes) {

    Instant endAt() {
        return startAt.plusSeconds(durationMinutes * 60L);
    }
}
