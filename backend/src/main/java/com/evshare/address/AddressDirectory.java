package com.evshare.address;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Address access for other modules: a user's own HOME / BILLING addresses (for example the host
 * business address chosen during host onboarding), and the CHARGER_SITE addresses that charger
 * listings own. Deleted addresses and other users' addresses are never returned.
 */
@Service
public class AddressDirectory {

    private final AddressRepository addresses;

    AddressDirectory(AddressRepository addresses) {
        this.addresses = addresses;
    }

    /**
     * Creates the user's CHARGER_SITE address, or updates it in place when {@code addressId} is
     * one of the user's charger site addresses. Values must already be validated by the caller.
     *
     * @return the address id
     */
    @Transactional
    public long saveChargerSite(long userId, Long addressId, SiteAddress site) {
        Address address = addressId == null ? new Address(userId) : findSite(userId, addressId)
                .orElseThrow(() -> new IllegalStateException("Charger site address not found"));
        address.apply(new AddressRequest.Normalized(AddressType.CHARGER_SITE, null, site.line1(), site.line2(),
                site.landmark(), site.locality(), site.city(), site.stateRegion(), site.postalCode(),
                site.countryCode(), site.latitude(), site.longitude()));
        return addresses.saveAndFlush(address).getId();
    }

    @Transactional(readOnly = true)
    public Optional<SiteAddress> findChargerSite(long userId, long addressId) {
        return findSite(userId, addressId).map(a -> new SiteAddress(a.getLine1(), a.getLine2(), a.getLandmark(),
                a.getLocality(), a.getCity(), a.getStateRegion(), a.getPostalCode(), a.getCountryCode(),
                a.getLatitude(), a.getLongitude()));
    }

    /** Soft-deletes a charger site address that a draft listing no longer uses. */
    @Transactional
    public void deleteChargerSite(long userId, long addressId, Instant now) {
        findSite(userId, addressId).ifPresent(address -> address.markDeleted(now));
    }

    private Optional<Address> findSite(long userId, long addressId) {
        return addresses.findByIdAndUserIdAndTypeInAndDeletedAtIsNull(addressId, userId,
                EnumSet.of(AddressType.CHARGER_SITE));
    }

    @Transactional(readOnly = true)
    public Optional<AddressResponse> findLiveAddress(long userId, long addressId) {
        return addresses.findByIdAndUserIdAndTypeInAndDeletedAtIsNull(addressId, userId,
                AddressService.MANAGED_TYPES).map(AddressResponse::of);
    }

    /** The exact (private) address of a charger site (BR-PRIV-01). */
    public record SiteAddress(String line1, String line2, String landmark, String locality, String city,
                              String stateRegion, String postalCode, String countryCode, BigDecimal latitude,
                              BigDecimal longitude) {
    }
}
