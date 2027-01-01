package com.evshare.charger;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface AvailabilityRuleRepository extends JpaRepository<AvailabilityRule, Long> {

    List<AvailabilityRule> findByChargerId(long chargerId);

    List<AvailabilityRule> findByChargerIdIn(Collection<Long> chargerIds);

    boolean existsByChargerId(long chargerId);

    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("DELETE FROM AvailabilityRule r WHERE r.chargerId = :chargerId")
    void deleteByChargerId(@Param("chargerId") long chargerId);
}
