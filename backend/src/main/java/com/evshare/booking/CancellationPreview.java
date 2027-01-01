package com.evshare.booking;

import java.math.BigDecimal;

/** Refund if the driver cancelled now. The cancellation itself calculates it again. */
public record CancellationPreview(String reference, String currency, BigDecimal paidAmount, BigDecimal refundPercent,
                                  BigDecimal refundAmount, CancellationPolicy policy) {
}
