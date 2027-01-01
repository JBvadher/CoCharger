package com.evshare.payment;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface PaymentRepository extends JpaRepository<Payment, Long> {

    Optional<Payment> findByProviderAndProviderOrderId(String provider, String providerOrderId);

    Optional<Payment> findByIdempotencyKey(String idempotencyKey);

    List<Payment> findByBookingIdOrderById(long bookingId);

    @Modifying
    @Query(value = "UPDATE payments SET reconciled_at = NULL WHERE id = :id", nativeQuery = true)
    void clearReconciled(@Param("id") long id);
}
