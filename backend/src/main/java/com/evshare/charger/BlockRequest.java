package com.evshare.charger;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * Blocks dates or a time range. Either whole local dates ({@code startDate}, optional inclusive
 * {@code endDate}, default one day) or a time range ({@code startAt}, {@code endAt}): an
 * ISO-8601 instant with {@code Z} or an offset, or a local date-time without offset that is read
 * in the listing's time zone. Time ranges must be on the 30-minute grid.
 */
public record BlockRequest(@NotNull BlockType type, LocalDate startDate, LocalDate endDate,
                           @Size(max = 40) String startAt, @Size(max = 40) String endAt,
                           @Size(max = 255) String reason) {
}
