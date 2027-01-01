package com.evshare.earnings;

/** PENDING (booking or hold period not over) → AVAILABLE → PAID_OUT. REVERSED: fully refunded. ON_HOLD: dispute. */
public enum EarningStatus {
    PENDING, AVAILABLE, ON_HOLD, PAID_OUT, REVERSED
}
