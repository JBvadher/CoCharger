package com.evshare.booking;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The checkout's result as received by the client. */
public record VerifyPaymentRequest(@NotBlank @Size(max = 64) String orderId, @NotBlank @Size(max = 64) String paymentId,
                                   @NotBlank @Size(max = 256) String signature) {
}
