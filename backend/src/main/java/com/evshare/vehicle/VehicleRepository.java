package com.evshare.vehicle;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface VehicleRepository extends JpaRepository<Vehicle, Long> {

    List<Vehicle> findByUserIdAndDeletedAtIsNullOrderByIdAsc(long userId);

    Optional<Vehicle> findByIdAndUserIdAndDeletedAtIsNull(long id, long userId);

    long countByUserIdAndDeletedAtIsNull(long userId);

    boolean existsByUserIdAndRegistrationNumberAndDeletedAtIsNullAndIdNot(long userId, String registrationNumber,
                                                                         long excludedId);

    /**
     * Locks the owner's {@code users} row so vehicle writes of one user run one at a time:
     * the vehicle limit, the single default and unique registration numbers stay consistent.
     */
    @Query(value = "SELECT id FROM users WHERE id = :userId FOR UPDATE", nativeQuery = true)
    Long lockOwner(@Param("userId") long userId);

    /** Bookings that still need the vehicle: unpaid, confirmed or in progress and not yet ended. */
    @Query(value = """
            SELECT COUNT(*) FROM bookings
             WHERE vehicle_id = :vehicleId
               AND status IN ('PENDING_PAYMENT', 'CONFIRMED', 'IN_PROGRESS', 'DISPUTED')
               AND end_at > :now""", nativeQuery = true)
    long countActiveBookings(@Param("vehicleId") long vehicleId, @Param("now") Instant now);
}
