package com.evshare.earnings;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** How paid money is shared (BR-EARN-01): commission is rounded HALF_UP once, the host gets the rest. */
record CommissionSplit(BigDecimal gross, BigDecimal commission, BigDecimal net) {

    static CommissionSplit of(BigDecimal gross, BigDecimal ratePercent) {
        BigDecimal commission = gross.multiply(ratePercent).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        return new CommissionSplit(gross, commission, gross.subtract(commission));
    }

    /** The change from {@code before} to this split; the parts of a payment and its refunds always add up. */
    CommissionSplit minus(CommissionSplit before) {
        return new CommissionSplit(gross.subtract(before.gross), commission.subtract(before.commission),
                net.subtract(before.net));
    }
}
