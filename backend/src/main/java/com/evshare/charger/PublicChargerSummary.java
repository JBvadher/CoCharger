package com.evshare.charger;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

/**
 * A listing as anyone may see it in search results. Has no exact address, PIN code, exact
 * coordinates or access instructions at all (BR-PRIV-01/02, docs/api-conventions.md §12).
 *
 * @param distanceKm from the searched point to the approximate location (BR-PRIV-03); only when
 *                   the search had coordinates
 * @param coverPhotoId  image at {@code /chargers/{id}/photos/{coverPhotoId}}; missing without photos
 * @param nextAvailable first bookable start in the next 7 days; missing when there is none
 */
public record PublicChargerSummary(
        long id, String name, String area, String city, String state, ApproximateLocation approximateLocation,
        BigDecimal distanceKm, PropertyType propertyType, ChargerType chargerType, List<String> connectorTypes,
        BigDecimal powerKw, int numberOfConnectors, Price pricing, BigDecimal averageRating, int reviewCount,
        List<String> amenities, Long coverPhotoId, NextAvailable nextAvailable) {

    /** First bookable start, also as local time in the charger's {@code timeZone}. */
    public record NextAvailable(Instant startAt, LocalDateTime localStart, String timeZone) {
    }

    /** The charger is somewhere within {@code radiusMeters} of this point; show an area, not a pin. */
    public record ApproximateLocation(BigDecimal latitude, BigDecimal longitude, int radiusMeters) {
    }

    public record Price(String currency, BigDecimal hourlyRate, BigDecimal minimumPrice) {
    }
}
