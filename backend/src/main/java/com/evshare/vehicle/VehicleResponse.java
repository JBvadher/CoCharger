package com.evshare.vehicle;

import com.evshare.connector.ConnectorCompatibility;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;
import java.util.TreeSet;

/**
 * A vehicle as its owner sees it. {@code compatibleConnectorTypes} lists the charger connectors
 * the vehicle can use (see {@link ConnectorCompatibility}); charger search filters on it.
 */
public record VehicleResponse(long id, String manufacturer, String model, String variant, String nickname,
                              Integer modelYear, String registrationNumber, Set<String> connectorTypes,
                              Set<String> compatibleConnectorTypes, BigDecimal batteryCapacityKwh,
                              BigDecimal acChargingKw, BigDecimal dcChargingKw, String imageKey, boolean isDefault,
                              Instant createdAt, Instant updatedAt) {

    static VehicleResponse of(Vehicle v) {
        Set<String> connectors = new TreeSet<>(v.getConnectorTypes());
        return new VehicleResponse(v.getId(), v.getMake(), v.getModel(), v.getVariant(), v.getNickname(),
                v.getModelYear(), v.getRegistrationNumber(), connectors,
                ConnectorCompatibility.chargerConnectorsFor(connectors), v.getBatteryKwh(), v.getAcChargingKw(),
                v.getDcChargingKw(), v.getImageKey(), v.isDefaultVehicle(), v.getCreatedAt(), v.getUpdatedAt());
    }
}
