package com.evshare.payment;

/**
 * CREATED: order not paid yet. FAILED: the last attempt failed; the same order can still be paid.
 * FLAGGED: captured, but the amount or currency is not the booking's (BR-PAY-05); an admin decides.
 */
public enum PaymentStatus {
    CREATED, SUCCEEDED, FAILED, FLAGGED
}
