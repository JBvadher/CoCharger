package com.evshare.address;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.security.CurrentUser;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The caller's HOME and BILLING addresses. An address of another user is reported as
 * {@code 404 NOT_FOUND}, never as 403, so ids of other users' addresses cannot be probed.
 * Admins can read (not edit) any user's addresses.
 */
@Service
class AddressService {

    static final int MAX_ADDRESSES = 10;
    static final Set<AddressType> MANAGED_TYPES = EnumSet.of(AddressType.HOME, AddressType.BILLING);

    private final AddressRepository addresses;
    private final EntityManager entityManager;
    private final Clock clock;

    AddressService(AddressRepository addresses, EntityManager entityManager, Clock clock) {
        this.addresses = addresses;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    List<AddressResponse> list(CurrentUser caller, long userId) {
        caller.requireSelfOrAdmin(userId);
        return addresses.findByUserIdAndTypeInAndDeletedAtIsNullOrderByIdAsc(userId, MANAGED_TYPES).stream()
                .map(AddressResponse::of).toList();
    }

    @Transactional(readOnly = true)
    AddressResponse get(long userId, long addressId) {
        return AddressResponse.of(load(userId, addressId));
    }

    @Transactional
    AddressResponse create(long userId, AddressRequest request) {
        AddressRequest.Normalized values = request.normalize();
        if (addresses.countByUserIdAndTypeInAndDeletedAtIsNull(userId, MANAGED_TYPES) >= MAX_ADDRESSES) {
            throw new ApiException(ErrorCode.ADDRESS_LIMIT_REACHED, ErrorCode.ADDRESS_LIMIT_REACHED.defaultMessage(),
                    Map.of("maxAddresses", MAX_ADDRESSES));
        }
        Address address = new Address(userId);
        address.apply(values);
        return saved(address);
    }

    @Transactional
    AddressResponse update(long userId, long addressId, AddressRequest request) {
        AddressRequest.Normalized values = request.normalize();
        Address address = load(userId, addressId);
        address.apply(values);
        return saved(address);
    }

    @Transactional
    void delete(long userId, long addressId) {
        load(userId, addressId).markDeleted(clock.instant());
    }

    private AddressResponse saved(Address address) {
        addresses.saveAndFlush(address);
        entityManager.refresh(address); // created_at / updated_at are set by MySQL
        return AddressResponse.of(address);
    }

    private Address load(long userId, long addressId) {
        return addresses.findByIdAndUserIdAndTypeInAndDeletedAtIsNull(addressId, userId, MANAGED_TYPES)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    }
}
