package com.evshare.booking;

import com.evshare.payment.PaymentEventHandler;
import com.evshare.payment.PaymentGateway;
import com.evshare.payment.PaymentGateway.FailedPayment;
import com.evshare.payment.PaymentGateway.RefundUpdate;
import com.evshare.payment.PaymentGateway.VerifiedPayment;
import com.evshare.payment.PaymentLedger;
import org.springframework.stereotype.Component;

/** Applies verified provider events to bookings. Orders that EVShare does not know are left alone. */
@Component
class BookingPaymentEvents implements PaymentEventHandler {

    private final BookingPayments payments;
    private final BookingRefunds refunds;
    private final PaymentLedger ledger;
    private final PaymentGateway gateway;

    BookingPaymentEvents(BookingPayments payments, BookingRefunds refunds, PaymentLedger ledger,
                         PaymentGateway gateway) {
        this.payments = payments;
        this.refunds = refunds;
        this.ledger = ledger;
        this.gateway = gateway;
    }

    @Override
    public boolean captured(VerifiedPayment payment) {
        if (isOurs(payment.orderId())) {
            payments.apply(payment); // a wrong amount is flagged there, so the event is done either way
            return true;
        }
        return false;
    }

    @Override
    public boolean failed(FailedPayment payment) {
        if (isOurs(payment.orderId())) {
            payments.failed(payment);
            return true;
        }
        return false;
    }

    @Override
    public boolean refundUpdated(RefundUpdate update) {
        return refunds.update(update);
    }

    private boolean isOurs(String orderId) {
        return ledger.findByOrder(gateway.provider(), orderId).isPresent();
    }
}
