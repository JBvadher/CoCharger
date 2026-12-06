package com.evshare.charger;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface ChargerImageRepository extends JpaRepository<ChargerImage, Long> {

    List<ChargerImage> findByChargerIdOrderBySortOrderAscIdAsc(long chargerId);

    Optional<ChargerImage> findByIdAndChargerId(long id, long chargerId);

    long countByChargerId(long chargerId);
}
