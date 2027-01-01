package com.evshare.charger;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface ChargerRepository extends JpaRepository<Charger, Long> {

    /** Row lock for every listing change, so host edits and admin decisions cannot interleave. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Charger c WHERE c.id = :id")
    Optional<Charger> lockById(@Param("id") long id);

    Page<Charger> findByHostProfileId(long hostProfileId, Pageable pageable);

    Page<Charger> findByHostProfileIdAndStatusIn(long hostProfileId, Collection<ChargerStatus> statuses,
                                                 Pageable pageable);

    Page<Charger> findByStatusIn(Collection<ChargerStatus> statuses, Pageable pageable);

    long countByHostProfileIdAndStatusNot(long hostProfileId, ChargerStatus status);

    /** Bookings that still need the charger: unpaid, confirmed or in progress and not yet ended. */
    @Query(value = """
            SELECT COUNT(*) FROM bookings
             WHERE charger_id = :chargerId
               AND status IN ('PENDING_PAYMENT', 'CONFIRMED', 'IN_PROGRESS', 'DISPUTED')
               AND end_at > :now""", nativeQuery = true)
    long countActiveBookings(@Param("chargerId") long chargerId, @Param("now") Instant now);

    /**
     * The one definition of a discoverable listing (BR-CHG-07), also used by public search:
     * PUBLISHED (so approved), its host VERIFIED and the host's account ACTIVE. Aliases:
     * {@code c} charger, {@code h} host profile, {@code u} host user. {@code published} always
     * equals the status; naming it lets MySQL use ix_chargers_discovery.
     */
    String DISCOVERABLE_FROM = """
             FROM chargers c
             JOIN host_profiles h ON h.id = c.host_profile_id AND h.status = 'VERIFIED'
             JOIN users u ON u.id = h.user_id AND u.status = 'ACTIVE'
            """;
    String DISCOVERABLE_WHERE = " WHERE c.status = 'PUBLISHED' AND c.published = TRUE ";

    /** Returns 1 when the listing is discoverable, otherwise 0. */
    @Query(value = "SELECT COUNT(*) " + DISCOVERABLE_FROM + DISCOVERABLE_WHERE + "AND c.id = :chargerId",
            nativeQuery = true)
    long countDiscoverable(@Param("chargerId") long chargerId);

    default boolean isDiscoverable(long chargerId) {
        return countDiscoverable(chargerId) > 0;
    }

    /** Listing limit per host (BR-CHG-08), an admin-editable platform setting. */
    @Query(value = "SELECT setting_value FROM system_settings WHERE setting_key = 'host.max_chargers'",
            nativeQuery = true)
    Optional<String> maxListingsPerHostSetting();
}
