package com.evshare.earnings;

import java.math.BigDecimal;
import java.util.List;

/**
 * What a host can be paid now.
 *
 * @param amount   sum of the host's AVAILABLE earnings; can be negative after refunds
 * @param earnings the rows, only when one host is read
 */
public record DuePayout(long hostProfileId, String hostName, String hostStatus, BigDecimal amount, String currency,
                        int entries, String accountHolder, String bankName, String ifsc, String accountLast4,
                        List<EarningResponse> earnings) {
}
