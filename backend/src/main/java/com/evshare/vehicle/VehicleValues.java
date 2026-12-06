package com.evshare.vehicle;

import java.math.BigDecimal;
import java.util.Set;

/** A {@link VehicleRequest} after normalisation and the service-level checks. */
record VehicleValues(String manufacturer, String model, String variant, String nickname, Integer modelYear,
                     String registrationNumber, Set<String> connectorTypes, BigDecimal batteryCapacityKwh,
                     BigDecimal acChargingKw, BigDecimal dcChargingKw, String imageKey) {
}
