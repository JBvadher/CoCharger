package com.evshare.payment;

/** FLAGGED: captured, but the amount or currency is not the booking's (BR-PAY-05); an admin decides. */
public enum PaymentStatus {
    CREATED, SUCCEEDED, FAILED, FLAGGED
}
