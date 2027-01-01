package com.evshare.booking;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface BookingHoldRepository extends JpaRepository<BookingHold, Long> {

    Optional<BookingHold> findByBookingId(long bookingId);
}
