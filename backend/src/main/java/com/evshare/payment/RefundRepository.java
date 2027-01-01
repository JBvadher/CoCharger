package com.evshare.payment;

import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface RefundRepository extends JpaRepository<Refund, Long> {

    List<Refund> findByPaymentId(long paymentId);

    @Query("SELECT r FROM Refund r, Payment p WHERE p.id = r.paymentId AND p.bookingId = :bookingId ORDER BY r.id")
    List<Refund> findByBookingId(@Param("bookingId") long bookingId);

    /** Refunds not handed to the provider yet, oldest first. */
    @Query("SELECT r.id FROM Refund r WHERE r.status = com.evshare.payment.RefundStatus.PENDING"
            + " AND r.createdAt < :before ORDER BY r.createdAt")
    List<Long> findUnsent(@Param("before") Instant before, Limit limit);
}
