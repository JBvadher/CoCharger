package com.evshare.booking;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

/** Price and terms of a possible booking. Nothing is reserved. */
public record QuoteResponse(long chargerId, long vehicleId, String connectorType, Instant startAt, Instant endAt,
                            LocalDateTime localStart, LocalDateTime localEnd, String timeZone, String currency,
                            BigDecimal totalAmount, List<PriceItem> priceItems, CancellationPolicy cancellationPolicy) {

    /** @param quantity hours for TIME_CHARGE, otherwise 1 */
    public record PriceItem(String type, String description, BigDecimal quantity, BigDecimal unitAmount,
                            BigDecimal amount) {
    }
}
