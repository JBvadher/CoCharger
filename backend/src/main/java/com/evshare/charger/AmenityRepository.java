package com.evshare.charger;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface AmenityRepository extends JpaRepository<Amenity, Long> {

    List<Amenity> findByActiveTrueOrderBySortOrderAscCodeAsc();

    List<Amenity> findByCodeIn(Collection<String> codes);
}
