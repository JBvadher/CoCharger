package com.evshare.payment;

/** PENDING (not sent yet) → PROCESSING (accepted by the provider) → SUCCEEDED | FAILED. */
public enum RefundStatus {
    PENDING, PROCESSING, SUCCEEDED, FAILED
}
