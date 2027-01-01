package com.evshare.booking;

import com.evshare.payment.PaymentStatus;
import com.evshare.payment.RefundReason;
import com.evshare.payment.RefundStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * A payment with its refunds, for its driver and for admins. Never contains card or UPI details,
 * because EVShare does not receive or store them.
 *
 * @param method         card, upi, netbanking … as reported by the provider
 * @param paidAt         when EVShare verified the payment
 * @param failureReason  why the last attempt failed, or what is wrong with a FLAGGED payment
 * @param capturedAmount only differs from amount when FLAGGED
 * @param ledger         bookings in the ledger, only for admins reading one payment
 */
public record PaymentView(long id, String bookingReference, BigDecimal amount, String currency, PaymentStatus status,
                          String provider, String providerOrderId, String providerPaymentId, String method,
                          BigDecimal capturedAmount, String failureReason, Instant createdAt, Instant paidAt,
                          List<RefundView> refunds, List<LedgerLine> ledger) {

    public record RefundView(long id, BigDecimal amount, BigDecimal percent, RefundReason reason, RefundStatus status,
                             String providerRefundId, Instant requestedAt, Instant processedAt, String failureReason) {
    }

    public record LedgerLine(String transaction, String account, String direction, BigDecimal amount, Instant at) {
    }
}
