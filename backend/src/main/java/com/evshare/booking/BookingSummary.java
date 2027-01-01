package com.evshare.booking;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;

/** One line of the booking history, for the driver and for the host. */
public record BookingSummary(String reference, BookingStatus status, long chargerId, String chargerName, String area,
                             String city, Instant startAt, Instant endAt, LocalDateTime localStart,
                             LocalDateTime localEnd, String timeZone, String vehicle, String currency,
                             BigDecimal totalAmount, Instant createdAt) {
}
