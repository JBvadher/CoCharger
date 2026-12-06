package com.evshare.address;

import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read access to a user's own HOME / BILLING addresses for other modules (for example the host
 * business address chosen during host onboarding). Deleted addresses and other users'
 * addresses are never returned.
 */
@Service
public class AddressDirectory {

    private final AddressRepository addresses;

    AddressDirectory(AddressRepository addresses) {
        this.addresses = addresses;
    }

    @Transactional(readOnly = true)
    public Optional<AddressResponse> findLiveAddress(long userId, long addressId) {
        return addresses.findByIdAndUserIdAndTypeInAndDeletedAtIsNull(addressId, userId,
                AddressService.MANAGED_TYPES).map(AddressResponse::of);
    }
}
