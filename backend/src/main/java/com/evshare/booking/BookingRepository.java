package com.evshare.booking;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface BookingRepository extends JpaRepository<Booking, Long> {

    /** Row lock for every status change, so a payment, a cancellation and the expiry job run one at a time. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Booking b WHERE b.id = :id")
    Optional<Booking> lockById(@Param("id") long id);

    Optional<Booking> findByDriverUserIdAndIdempotencyKey(long driverUserId, String idempotencyKey);

    Optional<Booking> findByReferenceAndDriverUserId(String reference, long driverUserId);

    @Query("SELECT b.id FROM Booking b WHERE b.reference = :reference AND b.driverUserId = :driver")
    Optional<Long> findIdForDriver(@Param("reference") String reference, @Param("driver") long driverUserId);

    @Query(value = "SELECT b.id FROM bookings b JOIN chargers c ON c.id = b.charger_id"
            + " JOIN host_profiles h ON h.id = c.host_profile_id WHERE b.reference = :reference AND h.user_id = :host",
            nativeQuery = true)
    Optional<Long> findIdForHost(@Param("reference") String reference, @Param("host") long hostUserId);

    @Query("SELECT b.chargerId FROM Booking b WHERE b.id = :id")
    long findChargerId(@Param("id") long id);

    boolean existsByReference(String reference);

    /** Unpaid bookings of a driver that still hold a slot. */
    @Query("""
            SELECT COUNT(b) FROM Booking b, BookingHold h
             WHERE h.bookingId = b.id AND b.driverUserId = :driver AND b.status = com.evshare.booking.BookingStatus.PENDING_PAYMENT
               AND h.releasedAt IS NULL AND h.expiresAt > :now""")
    long countActiveHolds(@Param("driver") long driverUserId, @Param("now") Instant now);

    /** The driver's paid or held bookings, on any charger, that overlap {@code [start, end)}. */
    @Query("""
            SELECT COUNT(b) FROM Booking b JOIN BookingHold h ON h.bookingId = b.id
             WHERE b.driverUserId = :driver AND b.startAt < :end AND b.endAt > :start
               AND (b.status IN (com.evshare.booking.BookingStatus.CONFIRMED, com.evshare.booking.BookingStatus.IN_PROGRESS)
                    OR (b.status = com.evshare.booking.BookingStatus.PENDING_PAYMENT
                        AND h.releasedAt IS NULL AND h.expiresAt > :now))""")
    long countOverlapping(@Param("driver") long driverUserId, @Param("start") Instant start, @Param("end") Instant end,
                          @Param("now") Instant now);

    @Query("""
            SELECT b.id FROM Booking b, BookingHold h
             WHERE h.bookingId = b.id AND h.releasedAt IS NULL AND h.expiresAt <= :now
               AND b.status = com.evshare.booking.BookingStatus.PENDING_PAYMENT ORDER BY h.expiresAt""")
    List<Long> findExpired(@Param("now") Instant now, Limit limit);

    @Query("SELECT b.id FROM Booking b WHERE b.status = com.evshare.booking.BookingStatus.CONFIRMED"
            + " AND b.endAt <= :now ORDER BY b.endAt")
    List<Long> findEnded(@Param("now") Instant now, Limit limit);

    @Query("""
            SELECT b FROM Booking b
             WHERE b.driverUserId = :driver AND b.status IN :statuses
               AND (:endsAfter IS NULL OR b.endAt > :endsAfter) AND (:endedBy IS NULL OR b.endAt <= :endedBy)""")
    Page<Booking> findForDriver(@Param("driver") long driverUserId, @Param("statuses") Collection<BookingStatus> statuses,
                                @Param("endsAfter") Instant endsAfter, @Param("endedBy") Instant endedBy,
                                Pageable pageable);

    @Query("""
            SELECT b FROM Booking b
             WHERE b.chargerId IN :chargers AND b.status IN :statuses
               AND (:endsAfter IS NULL OR b.endAt > :endsAfter) AND (:endedBy IS NULL OR b.endAt <= :endedBy)""")
    Page<Booking> findForChargers(@Param("chargers") Collection<Long> chargerIds,
                                  @Param("statuses") Collection<BookingStatus> statuses,
                                  @Param("endsAfter") Instant endsAfter, @Param("endedBy") Instant endedBy,
                                  Pageable pageable);

    @Query(value = "SELECT c.id FROM chargers c JOIN host_profiles h ON h.id = c.host_profile_id"
            + " WHERE h.user_id = :host AND (:charger IS NULL OR c.id = :charger)", nativeQuery = true)
    List<Long> findChargerIdsOfHost(@Param("host") long hostUserId, @Param("charger") Long chargerId);

    /** The rule in force, most specific first: charger, host, global (BR-EARN-01). */
    @Query(value = """
            SELECT id FROM commission_rules
             WHERE effective_from <= :now AND (effective_to IS NULL OR effective_to > :now)
               AND (scope = 'GLOBAL' OR charger_id = :charger OR host_profile_id = :host)
             ORDER BY FIELD(scope, 'CHARGER', 'HOST', 'GLOBAL'), effective_from DESC LIMIT 1""", nativeQuery = true)
    Optional<Long> findCommissionRule(@Param("charger") long chargerId, @Param("host") long hostProfileId,
                                      @Param("now") Instant now);
}
