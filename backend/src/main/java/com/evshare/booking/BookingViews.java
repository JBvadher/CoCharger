package com.evshare.booking;

import com.evshare.charger.ChargerReservations;
import com.evshare.charger.ChargerReservations.ChargerLabel;
import com.evshare.common.api.PageResponse;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.payment.PaymentLedger;
import com.evshare.user.ProfileService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read side of bookings. Someone else's booking is always {@code 404}. */
@Service
class BookingViews {

    /** How long after the end contact details and the exact address stay visible (BR-PRIV-01/04). */
    private static final Duration CONTACT_AFTER_END = Duration.ofHours(24);
    private static final Set<BookingStatus> CONTACT_STATUSES = EnumSet.of(BookingStatus.CONFIRMED,
            BookingStatus.IN_PROGRESS, BookingStatus.COMPLETED, BookingStatus.DISPUTED);

    private final BookingRepository bookings;
    private final BookingHoldRepository holds;
    private final BookingStatusChangeRepository history;
    private final PaymentLedger ledger;
    private final ChargerReservations chargers;
    private final ProfileService profiles;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    BookingViews(BookingRepository bookings, BookingHoldRepository holds, BookingStatusChangeRepository history,
                 PaymentLedger ledger, ChargerReservations chargers, ProfileService profiles, JdbcTemplate jdbc,
                 Clock clock) {
        this.bookings = bookings;
        this.holds = holds;
        this.history = history;
        this.ledger = ledger;
        this.chargers = chargers;
        this.profiles = profiles;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    static ApiException notFound() {
        return new ApiException(ErrorCode.NOT_FOUND, "Booking not found.");
    }

    QuoteResponse quote(BookingOffer o) {
        ZoneId zone = ZoneId.of(o.charger().timeZone());
        return new QuoteResponse(o.charger().id(), o.vehicle().id(), o.connectorType(), o.startAt(), o.endAt(),
                LocalDateTime.ofInstant(o.startAt(), zone), LocalDateTime.ofInstant(o.endAt(), zone), zone.getId(),
                o.charger().currency(), o.price().total(), o.price().items().stream().map(i ->
                        new QuoteResponse.PriceItem(i.type().name(), i.description(), i.quantity(), i.unitAmount(),
                                i.amount())).toList(), o.policy());
    }

    @Transactional(readOnly = true)
    PageResponse<BookingSummary> forDriver(long driverId, Set<BookingStatus> statuses, BookingPeriod period, int page,
                                           int size) {
        Instant now = clock.instant();
        return page(bookings.findForDriver(driverId, statuses(statuses), endsAfter(period, now), endedBy(period, now),
                request(period, page, size)));
    }

    @Transactional(readOnly = true)
    PageResponse<BookingSummary> forHost(long hostUserId, Long chargerId, Set<BookingStatus> statuses,
                                         BookingPeriod period, int page, int size) {
        Instant now = clock.instant();
        List<Long> own = bookings.findChargerIdsOfHost(hostUserId, chargerId);
        if (own.isEmpty()) {
            return new PageResponse<>(List.of(), page, size, 0, 0);
        }
        return page(bookings.findForChargers(own, statuses(statuses), endsAfter(period, now), endedBy(period, now),
                request(period, page, size)));
    }

    @Transactional(readOnly = true)
    BookingDetail driverDetail(long driverId, String reference) {
        return driverDetail(bookings.findByReferenceAndDriverUserId(reference, driverId)
                .orElseThrow(BookingViews::notFound));
    }

    @Transactional(readOnly = true)
    BookingDetail driverDetail(long bookingId) {
        return driverDetail(bookings.findById(bookingId).orElseThrow());
    }

    private BookingDetail driverDetail(Booking b) {
        Instant now = clock.instant();
        ChargerLabel charger = chargers.labels(List.of(b.getChargerId())).get(b.getChargerId());
        boolean contact = contactVisible(b, now);
        Instant payBefore = b.getStatus() != BookingStatus.PENDING_PAYMENT ? null
                : holds.findByBookingId(b.getId()).filter(h -> h.isActive(now)).map(BookingHold::getExpiresAt)
                        .orElse(null);
        List<QuoteResponse.PriceItem> items = jdbc.query("SELECT item_type, description, quantity, unit_amount, amount"
                + " FROM booking_price_items WHERE booking_id = ? ORDER BY sort_order",
                (rs, n) -> new QuoteResponse.PriceItem(rs.getString(1), rs.getString(2), rs.getBigDecimal(3),
                        rs.getBigDecimal(4), rs.getBigDecimal(5)), b.getId());
        return new BookingDetail(summary(b, charger), charger.hostName(), b.getConnectorType(),
                b.getVehicleRegistration(), items, b.policy(), payBefore, cancellation(b),
                ledger.refundsOf(b.getId()).stream().map(r -> new BookingDetail.RefundInfo(r.getAmount(),
                        r.getCurrency(), r.getRefundPercent(), r.getStatus(), r.getProcessedAt())).toList(),
                contact ? chargers.exactSite(b.getChargerId()).orElse(null) : null,
                contact ? profiles.phoneOf(charger.hostUserId()).orElse(null) : null, statusHistory(b));
    }

    @Transactional(readOnly = true)
    HostBookingDetail hostDetail(long hostUserId, String reference) {
        Booking b = bookings.findById(bookings.findIdForHost(reference, hostUserId)
                .orElseThrow(BookingViews::notFound)).orElseThrow();
        boolean contact = contactVisible(b, clock.instant());
        return new HostBookingDetail(summary(b, chargers.labels(List.of(b.getChargerId())).get(b.getChargerId())),
                profiles.firstNameOf(b.getDriverUserId()).orElse(null),
                contact ? profiles.phoneOf(b.getDriverUserId()).orElse(null) : null, b.getConnectorType(),
                contact ? b.getVehicleRegistration() : null, cancellation(b), statusHistory(b));
    }

    private static boolean contactVisible(Booking b, Instant now) {
        return CONTACT_STATUSES.contains(b.getStatus()) && now.isBefore(b.getEndAt().plus(CONTACT_AFTER_END));
    }

    private static BookingDetail.Cancellation cancellation(Booking b) {
        return b.getCancelledAt() == null ? null : new BookingDetail.Cancellation(b.getCancelledAt(),
                b.getCancelledByRole(), b.getCancellationReason());
    }

    private List<BookingDetail.StatusEntry> statusHistory(Booking b) {
        return history.findByBookingIdOrderById(b.getId()).stream().map(h -> new BookingDetail.StatusEntry(
                h.getFromStatus(), h.getToStatus(), h.getActor(), h.getReason(), h.getCreatedAt())).toList();
    }

    private PageResponse<BookingSummary> page(Page<Booking> found) {
        Map<Long, ChargerLabel> labels = chargers.labels(found.stream().map(Booking::getChargerId).distinct().toList());
        return PageResponse.from(found, b -> summary(b, labels.get(b.getChargerId())));
    }

    private static BookingSummary summary(Booking b, ChargerLabel c) {
        ZoneId zone = ZoneId.of(c.timeZone());
        return new BookingSummary(b.getReference(), b.getStatus(), c.id(), c.name(), c.area(), c.city(), b.getStartAt(),
                b.getEndAt(), LocalDateTime.ofInstant(b.getStartAt(), zone), LocalDateTime.ofInstant(b.getEndAt(), zone),
                zone.getId(), b.getVehicleLabel(), b.getCurrency(), b.getTotalAmount(), b.getCreatedAt());
    }

    private static Collection<BookingStatus> statuses(Set<BookingStatus> filter) {
        return filter == null || filter.isEmpty() ? EnumSet.allOf(BookingStatus.class) : filter;
    }

    private static Instant endsAfter(BookingPeriod period, Instant now) {
        return period == BookingPeriod.UPCOMING ? now : null;
    }

    private static Instant endedBy(BookingPeriod period, Instant now) {
        return period == BookingPeriod.PAST ? now : null;
    }

    /** Upcoming bookings: the next one first. Otherwise the latest start first. */
    private static PageRequest request(BookingPeriod period, int page, int size) {
        Sort.Direction direction = period == BookingPeriod.UPCOMING ? Sort.Direction.ASC : Sort.Direction.DESC;
        return PageRequest.of(page, size, Sort.by(direction, "startAt", "id"));
    }
}
