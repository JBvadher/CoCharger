package com.evshare.charger;

import com.evshare.charger.PublicChargerSummary.ApproximateLocation;
import com.evshare.charger.PublicChargerSummary.Price;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Public details of one listing (FR-DET-01/02). Like {@link PublicChargerSummary} it has no
 * exact address, PIN code, exact coordinates, access instructions or host contact fields.
 *
 * @param photoIds images at {@code /chargers/{id}/photos/{photoId}}, cover first
 */
public record PublicChargerDetail(
        long id, String name, String description, String area, String city, String state,
        ApproximateLocation approximateLocation, PropertyType propertyType, ChargerType chargerType,
        List<String> connectorTypes, BigDecimal powerKw, String manufacturer, String model, int numberOfConnectors,
        boolean tetheredCable, ParkingType parkingType, String parkingDetails, String houseRules,
        List<AmenityResponse> amenities, Price pricing, BigDecimal averageRating, int reviewCount, Host host,
        String timeZone, BookingRules bookingRules, List<Long> photoIds) {

    public record Host(String displayName, LocalDate memberSince) {
    }
}
