package com.evshare.address;

import java.math.BigDecimal;
import java.time.Instant;

/** A user's address, returned only to its owner and admins (BR-PRIV-01). */
public record AddressResponse(long id, AddressType type, String label, String line1, String line2, String landmark,
                              String locality, String city, String stateRegion, String postalCode,
                              String countryCode, BigDecimal latitude, BigDecimal longitude, Instant createdAt,
                              Instant updatedAt) {

    static AddressResponse of(Address a) {
        return new AddressResponse(a.getId(), a.getType(), a.getLabel(), a.getLine1(), a.getLine2(), a.getLandmark(),
                a.getLocality(), a.getCity(), a.getStateRegion(), a.getPostalCode(), a.getCountryCode(),
                a.getLatitude(), a.getLongitude(), a.getCreatedAt(), a.getUpdatedAt());
    }
}
