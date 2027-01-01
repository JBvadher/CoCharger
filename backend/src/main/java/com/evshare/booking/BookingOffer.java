package com.evshare.booking;

import com.evshare.charger.ChargerReservations.BookableCharger;
import com.evshare.vehicle.VehicleService.BookingVehicle;
import java.time.Instant;

/** Everything the server worked out for a requested booking; the client only chose ids and time. */
record BookingOffer(BookableCharger charger, BookingVehicle vehicle, String connectorType, Instant startAt,
                    Instant endAt, BookingPrice price, CancellationPolicy policy) {
}
