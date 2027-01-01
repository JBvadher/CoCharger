package com.evshare.booking;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface BookingStatusChangeRepository extends JpaRepository<BookingStatusChange, Long> {

    List<BookingStatusChange> findByBookingIdOrderById(long bookingId);
}
