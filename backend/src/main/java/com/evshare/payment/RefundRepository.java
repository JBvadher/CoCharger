package com.evshare.payment;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface RefundRepository extends JpaRepository<Refund, Long> {

    List<Refund> findByPaymentId(long paymentId);

    @Query("SELECT r FROM Refund r, Payment p WHERE p.id = r.paymentId AND p.bookingId = :bookingId ORDER BY r.id")
    List<Refund> findByBookingId(@Param("bookingId") long bookingId);

    Optional<Refund> findByIdempotencyKey(String idempotencyKey);

    @Query("SELECT r FROM Refund r, Payment p WHERE p.id = r.paymentId AND p.provider = :provider"
            + " AND r.providerRefundId = :refundId")
    Optional<Refund> findByProviderRefund(@Param("provider") String provider, @Param("refundId") String refundId);

    /** Refunds not handed to the provider yet, oldest first. */
    @Query("SELECT r.id FROM Refund r, Payment p WHERE p.id = r.paymentId AND p.provider = :provider"
            + " AND r.status = com.evshare.payment.RefundStatus.PENDING"
            + " AND r.createdAt < :before ORDER BY r.createdAt")
    List<Long> findUnsent(@Param("provider") String provider, @Param("before") Instant before, Limit limit);
}
