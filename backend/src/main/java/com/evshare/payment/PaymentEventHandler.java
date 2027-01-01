package com.evshare.payment;

import com.evshare.payment.PaymentGateway.FailedPayment;
import com.evshare.payment.PaymentGateway.RefundUpdate;
import com.evshare.payment.PaymentGateway.VerifiedPayment;

/**
 * Implemented by the booking module, so that webhooks and reconciliation here can change bookings
 * without this module depending on it. Every method may be repeated and called in any order.
 */
public interface PaymentEventHandler {

    /** @return false if the order is not one of ours */
    boolean captured(VerifiedPayment payment);

    /** @return false if the order is not one of ours */
    boolean failed(FailedPayment payment);

    /** @return false if the refund is not one of ours */
    boolean refundUpdated(RefundUpdate update);
}
