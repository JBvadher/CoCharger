package com.evshare.charger;

import com.evshare.address.AddressDirectory;
import com.evshare.address.AddressDirectory.SiteAddress;
import com.evshare.host.HostDirectory;
import com.evshare.host.HostDirectory.HostInfo;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/** Builds listing responses and decides which details are still missing for submission. */
@Component
class ChargerViews {

    private final AddressDirectory addresses;
    private final HostDirectory hosts;
    private final ChargerPricingRepository pricing;
    private final ChargerImageRepository images;
    private final AmenityRepository amenities;
    private final AvailabilityRuleRepository availability;

    ChargerViews(AddressDirectory addresses, HostDirectory hosts, ChargerPricingRepository pricing,
                 ChargerImageRepository images, AmenityRepository amenities, AvailabilityRuleRepository availability) {
        this.availability = availability;
        this.addresses = addresses;
        this.hosts = hosts;
        this.pricing = pricing;
        this.images = images;
        this.amenities = amenities;
    }

    /**
     * Required details that are missing (BR-CHG-04). Order follows the listing form; weekly
     * availability ({@code availability}) is set on its own endpoint and comes last.
     */
    static List<String> missingFields(Charger c, boolean hasPrice, long photoCount, boolean hasAvailability) {
        List<String> missing = new ArrayList<>();
        if (c.getDescription() == null) {
            missing.add("description");
        }
        if (c.getPropertyType() == null) {
            missing.add("propertyType");
        }
        if (c.getAddressId() == null) {
            missing.add("address");
        }
        if (c.getChargerType() == null) {
            missing.add("chargerType");
        }
        if (c.getConnectorTypes().isEmpty()) {
            missing.add("connectorTypes");
        }
        if (c.getPowerKw() == null) {
            missing.add("powerKw");
        }
        if (c.getParkingType() == null) {
            missing.add("parkingType");
        }
        if (!hasPrice) {
            missing.add("pricing");
        }
        if (photoCount == 0) {
            missing.add("photos");
        }
        if (!hasAvailability) {
            missing.add("availability");
        }
        return missing;
    }

    ChargerListingResponse detail(Charger c) {
        HostInfo host = hosts.findById(c.getHostProfileId()).orElseThrow();
        ChargerListingResponse.Address address = c.getAddressId() == null ? null
                : addresses.findChargerSite(host.userId(), c.getAddressId()).map(ChargerViews::address).orElse(null);
        ChargerListingResponse.Location location = c.getPublicLatitude() == null ? null
                : new ChargerListingResponse.Location(c.getPublicLatitude(), c.getPublicLongitude());
        ChargerListingResponse.Price price = pricing.findByChargerIdAndEffectiveToIsNull(c.getId())
                .map(p -> new ChargerListingResponse.Price(p.getCurrency(), p.getHourlyRate(), p.getMinimumPrice(),
                        p.getEffectiveFrom()))
                .orElse(null);
        List<ChargerListingResponse.Photo> photos = images.findByChargerIdOrderBySortOrderAscIdAsc(c.getId()).stream()
                .map(i -> new ChargerListingResponse.Photo(i.getId(), i.getContentType(), i.getWidthPx(),
                        i.getHeightPx(), i.getSizeBytes(), i.getSortOrder(), i.isCover(), i.getCreatedAt()))
                .toList();
        List<AmenityResponse> amenityList = amenities.findAllById(c.getAmenityIds()).stream()
                .sorted((a, b) -> Integer.compare(a.getSortOrder(), b.getSortOrder()))
                .map(AmenityResponse::of).toList();
        List<String> missing = missingFields(c, price != null, photos.size(),
                availability.existsByChargerId(c.getId()));
        boolean canSubmit = missing.isEmpty() && c.getStatus().allowsIncomplete();
        return new ChargerListingResponse(c.getId(), c.getHostProfileId(), host.displayName(), c.getStatus(),
                c.getName(), c.getDescription(), c.getPropertyType(), address, location, c.getChargerType(),
                List.copyOf(c.getConnectorTypes()), c.getPowerKw(), c.getManufacturer(), c.getModel(),
                c.getConnectorCount(), c.isTetheredCable(), c.getParkingType(), c.getParkingDetails(),
                c.getAccessInstructions(), c.getHouseRules(), amenityList, price, photos, missing, canSubmit,
                c.getRejectionReason(), c.getSuspensionReason(), c.getSubmittedAt(), c.getReviewedAt(),
                c.getArchivedAt(), c.getCreatedAt(), c.getUpdatedAt());
    }

    ChargerListingSummary summary(Charger c, long hostUserId) {
        SiteAddress site = c.getAddressId() == null ? null
                : addresses.findChargerSite(hostUserId, c.getAddressId()).orElse(null);
        var price = pricing.findByChargerIdAndEffectiveToIsNull(c.getId()).orElse(null);
        List<ChargerImage> photos = images.findByChargerIdOrderBySortOrderAscIdAsc(c.getId());
        Long cover = photos.stream().filter(ChargerImage::isCover).map(ChargerImage::getId).findFirst().orElse(null);
        return new ChargerListingSummary(c.getId(), c.getHostProfileId(), c.getName(), c.getStatus(),
                site == null ? null : site.city(), site == null ? null : site.locality(), c.getChargerType(),
                List.copyOf(c.getConnectorTypes()), c.getPowerKw(), price == null ? null : price.getCurrency(),
                price == null ? null : price.getHourlyRate(), photos.size(), cover, c.getSubmittedAt(),
                c.getUpdatedAt());
    }

    private static ChargerListingResponse.Address address(SiteAddress s) {
        return new ChargerListingResponse.Address(s.line1(), s.line2(), s.landmark(), s.locality(), s.city(),
                s.stateRegion(), s.postalCode(), s.countryCode(), s.latitude(), s.longitude());
    }
}
