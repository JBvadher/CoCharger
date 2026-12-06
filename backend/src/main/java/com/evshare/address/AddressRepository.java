package com.evshare.address;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface AddressRepository extends JpaRepository<Address, Long> {

    List<Address> findByUserIdAndTypeInAndDeletedAtIsNullOrderByIdAsc(long userId, Collection<AddressType> types);

    Optional<Address> findByIdAndUserIdAndTypeInAndDeletedAtIsNull(long id, long userId,
                                                                    Collection<AddressType> types);

    long countByUserIdAndTypeInAndDeletedAtIsNull(long userId, Collection<AddressType> types);
}
