package com.evshare.charger;

/** An amenity a listing can offer, e.g. {@code COVERED_PARKING}. */
public record AmenityResponse(String code, String name) {

    static AmenityResponse of(Amenity amenity) {
        return new AmenityResponse(amenity.getCode(), amenity.getName());
    }
}
