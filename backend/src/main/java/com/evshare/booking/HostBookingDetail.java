package com.evshare.booking;

import java.util.List;

/**
 * A booking as the charger's host sees it.
 *
 * @param driverPhone         only while BR-PRIV-04 allows it, like {@code vehicleRegistration}
 */
public record HostBookingDetail(BookingSummary booking, String driverFirstName, String driverPhone,
                                String connectorType, String vehicleRegistration,
                                BookingDetail.Cancellation cancellation,
                                List<BookingDetail.StatusEntry> statusHistory) {
}
