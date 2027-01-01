package com.evshare.charger;

import com.evshare.address.AddressDirectory;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.host.HostDirectory;
import com.evshare.host.HostDirectory.HostInfo;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the booking module needs from listings. {@link #lock} is the per-charger mutex of the
 * booking engine (docs/architecture.md §7.3): every transaction that starts to occupy a charger's
 * time takes it before checking the time and keeps it until commit.
 */
@Service
public class ChargerReservations {

    /** Violations that mean the time itself is taken or closed, as opposed to booking rules. */
    private static final Set<ChargerAvailability.Violation> NOT_FREE = EnumSet.of(
            ChargerAvailability.Violation.OUTSIDE_AVAILABILITY, ChargerAvailability.Violation.TEMPORARILY_CLOSED,
            ChargerAvailability.Violation.SLOT_BLOCKED, ChargerAvailability.Violation.SLOT_UNAVAILABLE);

    private final ChargerRepository chargers;
    private final ChargerPricingRepository pricing;
    private final AvailabilityService availability;
    private final HostDirectory hosts;
    private final AddressDirectory addresses;
    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;

    ChargerReservations(ChargerRepository chargers, ChargerPricingRepository pricing,
                        AvailabilityService availability, HostDirectory hosts, AddressDirectory addresses,
                        NamedParameterJdbcTemplate jdbc, Clock clock) {
        this.chargers = chargers;
        this.pricing = pricing;
        this.availability = availability;
        this.hosts = hosts;
        this.addresses = addresses;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Locks the charger row ({@code SELECT … FOR UPDATE}). Lock order: users, chargers, bookings. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lock(long chargerId) {
        chargers.lockById(chargerId).orElseThrow(() -> new ApiException(ErrorCode.CHARGER_NOT_AVAILABLE));
    }

    /** The listing with its current price; {@code CHARGER_NOT_AVAILABLE} unless discoverable (BR-CHG-07). */
    @Transactional(readOnly = true)
    public BookableCharger require(long chargerId) {
        if (!chargers.isDiscoverable(chargerId)) {
            throw new ApiException(ErrorCode.CHARGER_NOT_AVAILABLE);
        }
        Charger c = chargers.findById(chargerId).orElseThrow();
        HostInfo host = hosts.findById(c.getHostProfileId()).orElseThrow();
        ChargerPricing price = pricing.findByChargerIdAndEffectiveToIsNull(chargerId)
                .orElseThrow(() -> new ApiException(ErrorCode.CHARGER_NOT_AVAILABLE));
        return new BookableCharger(chargerId, host.hostProfileId(), host.userId(), c.getTimeZone(),
                c.getConnectorTypes(), price.getId(), price.getCurrency(), price.getHourlyRate(),
                price.getMinimumPrice());
    }

    /** Throws the first rule {@code [start, end)} breaks. Authoritative only while {@link #lock} is held. */
    @Transactional(readOnly = true)
    public void requireBookable(long chargerId, Instant start, Instant end) {
        Instant now = clock.instant();
        if (start.isBefore(now)) {
            throw new ApiException(ErrorCode.LEAD_TIME_TOO_SHORT);
        }
        if (start.isAfter(now.plus(Duration.ofDays(AvailabilityService.MAX_BLOCK_DAYS)))) {
            throw new ApiException(ErrorCode.BEYOND_BOOKING_HORIZON);
        }
        List<ChargerAvailability.Problem> problems = availability.problems(
                chargers.findById(chargerId).orElseThrow(), start, end);
        if (!problems.isEmpty()) {
            ChargerAvailability.Problem first = problems.getFirst();
            throw new ApiException(ErrorCode.valueOf(first.code().name()), first.message(), Map.of("violations",
                    problems.stream().map(p -> p.code().name()).toList()));
        }
    }

    /**
     * For a payment that arrives after its hold ended (BR-PAY-07): the listing can still be booked,
     * the start is in the future and nobody else has the time. Needs {@link #lock}.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean isStillFree(long chargerId, Instant start, Instant end) {
        return start.isAfter(clock.instant()) && chargers.isDiscoverable(chargerId)
                && availability.problems(chargers.findById(chargerId).orElseThrow(), start, end).stream()
                        .noneMatch(p -> NOT_FREE.contains(p.code()));
    }

    /** Name, area and time zone for booking lists, in any listing status. */
    @Transactional(readOnly = true)
    public Map<Long, ChargerLabel> labels(Collection<Long> chargerIds) {
        Map<Long, ChargerLabel> result = new HashMap<>();
        if (!chargerIds.isEmpty()) {
            jdbc.query("""
                    SELECT c.id, c.title, a.locality, a.city, c.time_zone, h.user_id, h.display_name
                      FROM chargers c JOIN host_profiles h ON h.id = c.host_profile_id
                      LEFT JOIN addresses a ON a.id = c.address_id
                     WHERE c.id IN (:ids)""", Map.of("ids", chargerIds), rs -> {
                        result.put(rs.getLong(1), new ChargerLabel(rs.getLong(1), rs.getString(2), rs.getString(3),
                                rs.getString(4), rs.getString(5), rs.getLong(6), rs.getString(7)));
                    });
        }
        return result;
    }

    /** Exact address and access instructions. Callers must apply BR-PRIV-01 first. */
    @Transactional(readOnly = true)
    public Optional<ExactSite> exactSite(long chargerId) {
        Charger c = chargers.findById(chargerId).orElseThrow();
        long hostUserId = hosts.findById(c.getHostProfileId()).orElseThrow().userId();
        return c.getAddressId() == null ? Optional.empty() : addresses.findChargerSite(hostUserId, c.getAddressId())
                .map(a -> new ExactSite(a.line1(), a.line2(), a.landmark(), a.locality(), a.city(), a.stateRegion(),
                        a.postalCode(), a.latitude(), a.longitude(), c.getAccessInstructions()));
    }

    public record BookableCharger(long id, long hostProfileId, long hostUserId, String timeZone,
                                  Set<String> connectorTypes, long pricingId, String currency, BigDecimal hourlyRate,
                                  BigDecimal minimumPrice) {
    }

    public record ChargerLabel(long id, String name, String area, String city, String timeZone, long hostUserId,
                               String hostName) {
    }

    public record ExactSite(String addressLine1, String addressLine2, String landmark, String area, String city,
                            String state, String pinCode, BigDecimal latitude, BigDecimal longitude,
                            String accessInstructions) {
    }
}
