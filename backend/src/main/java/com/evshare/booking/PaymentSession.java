package com.evshare.booking;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

/**
 * What the browser needs to pay. Receiving it does not mean anything is paid.
 *
 * @param checkout provider-specific public values; the FAKE provider returns a ready test result
 */
public record PaymentSession(String reference, String provider, String orderId, BigDecimal amount, String currency,
                             Instant payBefore, Map<String, String> checkout) {
}
