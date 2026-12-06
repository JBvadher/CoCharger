package com.evshare.charger;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * A listing as its owner and admins see it, including the private exact address and access
 * instructions (BR-PRIV-01). Never returned to other users. {@code missingFields} lists what
 * must still be added before the listing can be submitted (empty when complete).
 */
public record ChargerListingResponse(
        long id, long hostProfileId, String hostDisplayName, ChargerStatus status, String name, String description,
        PropertyType propertyType, Address address, Location publicLocation, ChargerType chargerType,
        List<String> connectorTypes, BigDecimal powerKw, String manufacturer, String model, int numberOfConnectors,
        boolean tetheredCable, ParkingType parkingType, String parkingDetails, String accessInstructions,
        String houseRules, List<AmenityResponse> amenities, Price pricing, List<Photo> photos,
        List<String> missingFields, boolean canSubmit, String rejectionReason, String suspensionReason,
        Instant submittedAt, Instant reviewedAt, Instant archivedAt, Instant createdAt, Instant updatedAt) {

    /** Exact (private) charger address. */
    public record Address(String addressLine1, String addressLine2, String landmark, String locality, String city,
                          String state, String pinCode, String country, BigDecimal latitude, BigDecimal longitude) {
    }

    /** Obfuscated coordinates that discovery will show (200–500 m from the exact point). */
    public record Location(BigDecimal latitude, BigDecimal longitude) {
    }

    public record Price(String currency, BigDecimal hourlyRate, BigDecimal minimumPrice, Instant effectiveFrom) {
    }

    /** Photo metadata; the image is served by the {@code /photos/{photoId}} endpoint of the same API. */
    public record Photo(long id, String contentType, int width, int height, int sizeBytes, int sortOrder,
                        boolean cover, Instant createdAt) {
    }
}
