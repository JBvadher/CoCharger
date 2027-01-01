package com.evshare.earnings;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** @param earnings the rows it paid, only when one payout is read */
public record PayoutResponse(long id, long hostProfileId, String hostName, BigDecimal amount, String currency,
                             PayoutMethod method, String externalReference, Instant paidAt, List<EarningResponse> earnings) {
}
