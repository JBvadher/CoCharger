package com.evshare.charger;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface BlockedPeriodRepository extends JpaRepository<BlockedPeriod, Long> {

    Optional<BlockedPeriod> findByIdAndChargerId(long id, long chargerId);

    /** Blocks that have not ended yet, earliest first. */
    List<BlockedPeriod> findByChargerIdAndEndAtAfterOrderByStartAtAscIdAsc(long chargerId, Instant now);

    long countByChargerIdAndEndAtAfter(long chargerId, Instant now);

    /** Blocks overlapping {@code [from, to)} (BR-AVL-04 overlap test). */
    @Query("""
            SELECT b FROM BlockedPeriod b
             WHERE b.chargerId = :chargerId AND b.startAt < :to AND b.endAt > :from
             ORDER BY b.startAt, b.id""")
    List<BlockedPeriod> findOverlapping(@Param("chargerId") long chargerId, @Param("from") Instant from,
                                        @Param("to") Instant to);

    /** As {@link #findOverlapping} for several listings. */
    @Query("""
            SELECT b FROM BlockedPeriod b
             WHERE b.chargerId IN :chargerIds AND b.startAt < :to AND b.endAt > :from
             ORDER BY b.startAt, b.id""")
    List<BlockedPeriod> findOverlappingIn(@Param("chargerIds") Collection<Long> chargerIds,
                                          @Param("from") Instant from, @Param("to") Instant to);
}
