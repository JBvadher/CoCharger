package com.evshare.charger;

import com.evshare.address.AddressDirectory.SiteAddress;
import java.math.BigDecimal;
import java.util.Set;

/**
 * A validated, normalised {@link ChargerListingRequest}: trimmed text with blanks as null,
 * connector codes checked against the reference list, amenity codes resolved to ids.
 *
 * @param site null when no address was given (drafts only)
 */
record ListingValues(String name, String description, PropertyType propertyType, SiteAddress site,
                     ChargerType chargerType, Set<String> connectorTypes, BigDecimal powerKw, String manufacturer,
                     String model, Integer numberOfConnectors, boolean tetheredCable, ParkingType parkingType,
                     String parkingDetails, String accessInstructions, String houseRules, Set<Long> amenityIds,
                     BigDecimal hourlyRate, BigDecimal minimumPrice) {
}
