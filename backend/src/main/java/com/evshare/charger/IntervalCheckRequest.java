package com.evshare.charger;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * A requested booking interval {@code [start, end)}: ISO-8601 instants with {@code Z} or an
 * offset ({@code 2026-12-10T08:00:00+05:30}), or local date-times without offset
 * ({@code 2026-12-10T08:00}) that are read in the listing's time zone.
 */
public record IntervalCheckRequest(@NotBlank @Size(max = 40) String start, @NotBlank @Size(max = 40) String end) {
}
