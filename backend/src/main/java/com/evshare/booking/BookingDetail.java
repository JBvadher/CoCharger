package com.evshare.booking;

import com.evshare.charger.ChargerReservations.ExactSite;
import com.evshare.payment.RefundStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * A booking as its driver sees it.
 *
 * @param payBefore end of the payment hold, only while the booking can still be paid
 * @param site      exact address and host phone, only when BR-PRIV-01 allows it
 */
public record BookingDetail(BookingSummary booking, String hostName, String connectorType, String vehicleRegistration,
                            List<QuoteResponse.PriceItem> priceItems, CancellationPolicy cancellationPolicy,
                            Instant payBefore, Cancellation cancellation, List<RefundInfo> refunds, ExactSite site,
                            String hostPhone, List<StatusEntry> statusHistory) {

    public record Cancellation(Instant at, BookingActor by, String reason) {
    }

    public record RefundInfo(BigDecimal amount, String currency, BigDecimal percent, RefundStatus status,
                             Instant processedAt) {
    }

    public record StatusEntry(BookingStatus from, BookingStatus to, BookingActor by, String reason, Instant at) {
    }
}
