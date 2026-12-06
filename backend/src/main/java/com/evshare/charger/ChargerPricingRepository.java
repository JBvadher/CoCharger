package com.evshare.charger;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface ChargerPricingRepository extends JpaRepository<ChargerPricing, Long> {

    Optional<ChargerPricing> findByChargerIdAndEffectiveToIsNull(long chargerId);
}
