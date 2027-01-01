package com.evshare.booking;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The only place that changes a booking's status: checks {@link BookingStatus#next()} and writes
 * the history row in the same transaction (BR-BOOK-10). Callers hold the booking's row lock.
 */
@Component
class BookingLifecycle {

    private final BookingStatusChangeRepository history;

    BookingLifecycle(BookingStatusChangeRepository history) {
        this.history = history;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    void created(Booking booking, Instant now) {
        history.save(new BookingStatusChange(booking.getId(), null, booking.getStatus(), BookingActor.DRIVER,
                booking.getDriverUserId(), null, now));
    }

    /** @param userId null when the system acts */
    @Transactional(propagation = Propagation.MANDATORY)
    void change(Booking booking, BookingStatus to, BookingActor actor, Long userId, String reason, Instant now) {
        BookingStatus from = booking.getStatus();
        if (!from.next().contains(to)) {
            throw new ApiException(ErrorCode.INVALID_BOOKING_STATE, "A " + from + " booking cannot become " + to + ".");
        }
        booking.setStatus(to);
        history.save(new BookingStatusChange(booking.getId(), from, to, actor, userId, reason, now));
    }
}
