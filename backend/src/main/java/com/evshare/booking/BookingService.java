package com.evshare.booking;

import com.evshare.charger.ChargerReservations;
import com.evshare.charger.ChargerReservations.BookableCharger;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.earnings.HostEarnings;
import com.evshare.payment.PaymentGateway;
import com.evshare.security.CurrentUser;
import com.evshare.user.ProfileService;
import com.evshare.user.UserAccountService;
import com.evshare.vehicle.VehicleService;
import com.evshare.vehicle.VehicleService.BookingVehicle;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Quotes, reservations, hold expiry and completion.
 *
 * <p>Concurrency (docs/architecture.md §7.3): {@link #create} locks the driver's row, then the
 * charger's row, and only then checks the time and inserts the booking, all in one READ COMMITTED
 * transaction. Two requests for one charger therefore run one after the other, and the second sees
 * the first one's booking. The driver lock does the same for the per-driver limits and for a
 * repeated Idempotency-Key.
 */
@Service
class BookingService {

    private static final Logger log = LoggerFactory.getLogger(BookingService.class);
    private static final String REFERENCE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int EXPIRY_BATCH = 200;

    private final BookingRepository bookings;
    private final BookingHoldRepository holds;
    private final BookingLifecycle lifecycle;
    private final BookingSettings settings;
    private final BookingTransactions transactions;
    private final ChargerReservations chargers;
    private final VehicleService vehicles;
    private final UserAccountService accounts;
    private final ProfileService profiles;
    private final HostEarnings earnings;
    private final PaymentGateway gateway;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    BookingService(BookingRepository bookings, BookingHoldRepository holds, BookingLifecycle lifecycle,
                   BookingSettings settings, BookingTransactions transactions, ChargerReservations chargers,
                   VehicleService vehicles, UserAccountService accounts, ProfileService profiles,
                   HostEarnings earnings, PaymentGateway gateway, JdbcTemplate jdbc, Clock clock) {
        this.bookings = bookings;
        this.holds = holds;
        this.lifecycle = lifecycle;
        this.settings = settings;
        this.transactions = transactions;
        this.chargers = chargers;
        this.vehicles = vehicles;
        this.accounts = accounts;
        this.profiles = profiles;
        this.earnings = earnings;
        this.gateway = gateway;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Checks the time and calculates the price without reserving anything. */
    BookingOffer quote(CurrentUser caller, BookingRequest request) {
        requireDriver(caller);
        return transactions.run(() -> offer(caller.id(), request, settings.load().policy()));
    }

    /**
     * Reserves the time as PENDING_PAYMENT with a payment hold. The same key and request return the
     * booking made before; the same key with another request is {@code IDEMPOTENCY_KEY_REUSED}.
     */
    Created create(CurrentUser caller, BookingRequest request, String idempotencyKey) {
        Optional<Booking> earlier = replay(caller.id(), idempotencyKey, request);
        if (earlier.isPresent()) {
            return new Created(earlier.get().getId(), false);
        }
        requireDriver(caller);
        gateway.requireAvailable();
        // Before any lock: a host never holds the lock of their own user row while waiting for their own charger.
        requireNotOwn(caller.id(), chargers.require(request.chargerId()));
        return transactions.run(() -> {
            accounts.lock(caller.id());
            Optional<Booking> repeated = replay(caller.id(), idempotencyKey, request);
            if (repeated.isPresent()) {
                return new Created(repeated.get().getId(), false);
            }
            chargers.lock(request.chargerId());
            Instant now = now();
            BookingSettings.Values limits = settings.load();
            BookingOffer offer = offer(caller.id(), request, limits.policy());
            if (bookings.countActiveHolds(caller.id(), now) >= limits.maxPending()) {
                throw new ApiException(ErrorCode.TOO_MANY_PENDING, ErrorCode.TOO_MANY_PENDING.defaultMessage(),
                        Map.of("maxPending", limits.maxPending()));
            }
            if (bookings.countOverlapping(caller.id(), offer.startAt(), offer.endAt(), now) >= limits.maxOverlapping()) {
                throw new ApiException(ErrorCode.TOO_MANY_OVERLAPPING);
            }
            return new Created(save(caller.id(), idempotencyKey, offer, limits, now), true);
        });
    }

    /** @param isNew false when an Idempotency-Key was repeated */
    record Created(long bookingId, boolean isNew) {
    }

    private long save(long driverId, String key, BookingOffer offer, BookingSettings.Values limits, Instant now) {
        long commissionRule = bookings.findCommissionRule(offer.charger().id(), offer.charger().hostProfileId(), now)
                .orElseThrow(() -> new IllegalStateException("No commission rule in force"));
        Booking booking = bookings.saveAndFlush(
                new Booking(newReference(), driverId, key, offer, commissionRule, now));
        holds.save(new BookingHold(booking.getId(), now, now.plus(limits.hold())));
        lifecycle.created(booking, now);
        List<BookingPrice.Item> items = offer.price().items();
        for (int i = 0; i < items.size(); i++) {
            BookingPrice.Item item = items.get(i);
            jdbc.update("INSERT INTO booking_price_items (booking_id, item_type, description, quantity, unit_amount,"
                    + " amount, sort_order) VALUES (?, ?, ?, ?, ?, ?, ?)", booking.getId(), item.type().name(),
                    item.description(), item.quantity(), item.unitAmount(), item.amount(), i);
        }
        return booking.getId();
    }

    /** Validates in the order of docs/architecture.md §7.2 and prices the booking. */
    private BookingOffer offer(long driverId, BookingRequest request, CancellationPolicy policy) {
        BookableCharger charger = chargers.require(request.chargerId());
        requireNotOwn(driverId, charger);
        BookingVehicle vehicle = vehicles.findForBooking(driverId, request.vehicleId())
                .orElseThrow(() -> new ApiException(ErrorCode.VEHICLE_NOT_FOUND));
        String connector = charger.connectorTypes().stream().filter(vehicle.chargerConnectors()::contains).findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.VEHICLE_INCOMPATIBLE));
        chargers.requireBookable(charger.id(), request.startAt(), request.endAt());
        return new BookingOffer(charger, vehicle, connector, request.startAt(), request.endAt(),
                BookingPrice.of(charger.hourlyRate(), charger.minimumPrice(), request.durationMinutes()), policy);
    }

    private Optional<Booking> replay(long driverId, String key, BookingRequest request) {
        Optional<Booking> earlier = bookings.findByDriverUserIdAndIdempotencyKey(driverId, key);
        if (earlier.isPresent()) {
            Booking b = earlier.get();
            if (!b.getChargerId().equals(request.chargerId()) || !b.getVehicleId().equals(request.vehicleId())
                    || !b.getStartAt().equals(request.startAt()) || !b.getEndAt().equals(request.endAt())) {
                throw new ApiException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
            }
        }
        return earlier;
    }

    private void requireDriver(CurrentUser caller) {
        caller.requireVerifiedEmail();
        if (profiles.phoneOf(caller.id()).isEmpty()) {
            throw new ApiException(ErrorCode.PHONE_REQUIRED);
        }
    }

    private static void requireNotOwn(long driverId, BookableCharger charger) {
        if (charger.hostUserId() == driverId) {
            throw new ApiException(ErrorCode.OWN_CHARGER);
        }
    }

    // ------------------------------------------------------------ hold expiry

    /**
     * Turns unpaid bookings whose hold ended into EXPIRED. Only tidies the status: an ended hold
     * already stopped blocking the slot. Safe to run at the same time as payments and itself.
     *
     * @return how many bookings expired
     */
    int expireHolds() {
        int expired = 0;
        for (long id : bookings.findExpired(now(), Limit.of(EXPIRY_BATCH))) {
            try {
                expired += transactions.run(() -> expire(id)) ? 1 : 0;
            } catch (RuntimeException e) {
                log.warn("Could not expire booking {}", id, e); // the next run tries again
            }
        }
        return expired;
    }

    private boolean expire(long bookingId) {
        Booking booking = bookings.lockById(bookingId).orElseThrow();
        BookingHold hold = holds.findByBookingId(bookingId).orElseThrow();
        Instant now = now();
        if (booking.getStatus() != BookingStatus.PENDING_PAYMENT || hold.isActive(now)) {
            return false; // paid or cancelled while this job was waiting for the lock
        }
        hold.release(BookingStatus.EXPIRED, now);
        lifecycle.change(booking, BookingStatus.EXPIRED, BookingActor.SYSTEM, null, "Payment time ended", now);
        return true;
    }

    // ------------------------------------------------------------ completion

    /**
     * Completes confirmed bookings whose time is over, which starts the hold period of the host's
     * earnings. There is no check-in yet, so every booking ends this way (BR-CANC-05, E20).
     *
     * @return how many bookings were completed
     */
    int completeEnded() {
        int completed = 0;
        for (long id : bookings.findEnded(now(), Limit.of(EXPIRY_BATCH))) {
            try {
                completed += transactions.run(() -> complete(id)) ? 1 : 0;
            } catch (RuntimeException e) {
                log.warn("Could not complete booking {}", id, e); // the next run tries again
            }
        }
        return completed;
    }

    private boolean complete(long bookingId) {
        Booking booking = bookings.lockById(bookingId).orElseThrow();
        if (booking.getStatus() != BookingStatus.CONFIRMED) {
            return false;
        }
        Instant now = now();
        booking.markCompleted(now);
        lifecycle.change(booking, BookingStatus.COMPLETED, BookingActor.SYSTEM, null, "Booking time ended", now);
        earnings.bookingOver(bookingId, now);
        return true;
    }

    private String newReference() {
        while (true) {
            StringBuilder reference = new StringBuilder("EVS-");
            for (int i = 0; i < 6; i++) {
                reference.append(REFERENCE_ALPHABET.charAt(random.nextInt(REFERENCE_ALPHABET.length())));
            }
            if (!bookings.existsByReference(reference.toString())) {
                return reference.toString();
            }
        }
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
