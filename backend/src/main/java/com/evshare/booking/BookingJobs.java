package com.evshare.booking;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Background work of the booking engine (docs/architecture.md §13). Every run is safe to repeat. */
@Component
class BookingJobs {

    private static final Logger log = LoggerFactory.getLogger(BookingJobs.class);

    private final BookingService bookings;
    private final BookingRefunds refunds;

    BookingJobs(BookingService bookings, BookingRefunds refunds) {
        this.bookings = bookings;
        this.refunds = refunds;
    }

    @Scheduled(fixedDelay = 30_000, initialDelay = 10_000)
    void expireHolds() {
        int expired = bookings.expireHolds();
        if (expired > 0) {
            log.info("Expired {} unpaid bookings", expired);
        }
    }

    @Scheduled(fixedDelay = 300_000, initialDelay = 30_000)
    void completeEnded() {
        int completed = bookings.completeEnded();
        if (completed > 0) {
            log.info("Completed {} ended bookings", completed);
        }
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 20_000)
    void retryRefunds() {
        refunds.retryUnsent();
    }
}
