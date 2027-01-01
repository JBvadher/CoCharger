package com.evshare.booking;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.earnings.HostEarnings;
import com.evshare.payment.Payment;
import com.evshare.payment.PaymentLedger;
import com.evshare.payment.PaymentStatus;
import com.evshare.payment.RefundReason;
import com.evshare.user.UserAccountService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Cancellation by the driver (refund by the booking's policy snapshot, BR-CANC-01/02) and by the
 * host (always a full refund, BR-CANC-03), only before the start. Repeating one's own cancellation
 * changes nothing.
 */
@Service
class BookingCancellations {

    private final BookingRepository bookings;
    private final BookingHoldRepository holds;
    private final BookingLifecycle lifecycle;
    private final BookingTransactions transactions;
    private final BookingRefunds refunds;
    private final PaymentLedger ledger;
    private final HostEarnings earnings;
    private final UserAccountService accounts;
    private final Clock clock;

    BookingCancellations(BookingRepository bookings, BookingHoldRepository holds, BookingLifecycle lifecycle,
                         BookingTransactions transactions, BookingRefunds refunds, PaymentLedger ledger,
                         HostEarnings earnings, UserAccountService accounts, Clock clock) {
        this.bookings = bookings;
        this.holds = holds;
        this.lifecycle = lifecycle;
        this.transactions = transactions;
        this.refunds = refunds;
        this.ledger = ledger;
        this.earnings = earnings;
        this.accounts = accounts;
        this.clock = clock;
    }

    /** What the driver would get back when cancelling now (FR-CANC-05). */
    CancellationPreview preview(long driverId, String reference) {
        return transactions.run(() -> {
            Booking booking = bookings.findByReferenceAndDriverUserId(reference, driverId)
                    .orElseThrow(BookingViews::notFound);
            Instant now = clock.instant();
            requireCancellable(booking, BookingActor.DRIVER, now);
            Optional<Payment> payment = payment(booking);
            BigDecimal paid = payment.map(Payment::getAmount).orElse(CancellationPolicy.NONE);
            BigDecimal percent = payment.isEmpty() ? CancellationPolicy.NONE
                    : booking.policy().driverRefundPercent(booking.getStartAt(), now);
            return new CancellationPreview(reference, booking.getCurrency(), paid, percent,
                    CancellationPolicy.refundAmount(paid, percent), booking.policy());
        });
    }

    long cancelByDriver(long driverId, String reference, String reason) {
        long id = bookings.findIdForDriver(reference, driverId).orElseThrow(BookingViews::notFound);
        return cancel(id, driverId, BookingActor.DRIVER, reason);
    }

    long cancelByHost(long hostUserId, String reference, String reason) {
        long id = bookings.findIdForHost(reference, hostUserId).orElseThrow(BookingViews::notFound);
        return cancel(id, hostUserId, BookingActor.HOST, reason);
    }

    private long cancel(long bookingId, long userId, BookingActor actor, String reason) {
        Long refundId = transactions.run(() -> {
            accounts.lock(userId); // lock order users, bookings; the history row refers to this user
            Booking booking = bookings.lockById(bookingId).orElseThrow();
            if (booking.getCancelledByRole() == actor) {
                return null;
            }
            Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
            requireCancellable(booking, actor, now);
            Optional<Payment> payment = payment(booking);
            booking.markCancelled(actor, userId, reason, now);
            holds.findByBookingId(bookingId).ifPresent(hold -> hold.release(BookingStatus.CANCELLED, now));
            lifecycle.change(booking, BookingStatus.CANCELLED, actor, userId, reason, now);
            if (payment.isEmpty()) {
                return null;
            }
            earnings.bookingOver(bookingId, booking.getEndAt()); // for what the host keeps after the refund
            boolean byHost = actor == BookingActor.HOST;
            BigDecimal percent = byHost ? CancellationPolicy.FULL
                    : booking.policy().driverRefundPercent(booking.getStartAt(), now);
            return refunds.request(booking, payment.get(), percent,
                    byHost ? RefundReason.HOST_CANCELLATION : RefundReason.DRIVER_CANCELLATION, null, actor, userId,
                    now);
        });
        refunds.sendQuietly(refundId);
        return bookingId;
    }

    private static void requireCancellable(Booking booking, BookingActor actor, Instant now) {
        boolean allowed = booking.getStatus() == BookingStatus.CONFIRMED
                || booking.getStatus() == BookingStatus.PENDING_PAYMENT && actor == BookingActor.DRIVER;
        if (!allowed) {
            throw new ApiException(ErrorCode.INVALID_BOOKING_STATE,
                    "A " + booking.getStatus() + " booking cannot be cancelled.");
        }
        if (!booking.getStartAt().isAfter(now)) {
            throw new ApiException(ErrorCode.CANCELLATION_NOT_ALLOWED);
        }
    }

    private Optional<Payment> payment(Booking booking) {
        return ledger.paymentsOf(booking.getId()).stream().filter(p -> p.getStatus() == PaymentStatus.SUCCEEDED)
                .findFirst();
    }
}
