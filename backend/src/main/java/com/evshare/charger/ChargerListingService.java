package com.evshare.charger;

import com.evshare.address.AddressDirectory;
import com.evshare.address.AddressDirectory.SiteAddress;
import com.evshare.common.api.PageResponse;
import com.evshare.common.config.AppProperties;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.connector.ConnectorCurrent;
import com.evshare.connector.ConnectorTypeService;
import com.evshare.host.HostDirectory;
import com.evshare.host.HostDirectory.HostInfo;
import com.evshare.host.HostStatus;
import com.evshare.security.CurrentUser;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Charger listing management for hosts (FR-CHG-*): create (always as a draft), replace, view,
 * submit for approval, publish / pause / resume, archive, and listing photos. A listing belongs
 * to one host; another host's listing is reported as {@code 404 NOT_FOUND}. Admin moderation is
 * in {@link ChargerReviewService}, which shares the editing and archiving rules below.
 *
 * <p>Rules: only a VERIFIED host may create, edit, submit or publish listings (BR-CHG-04); a
 * SUSPENDED host may still pause or archive. Drafts may be incomplete; submission needs every
 * required field, a price, at least one photo and a weekly availability window. A material
 * edit of an approved listing sends it back to review and hides it (BR-CHG-05). Every change
 * locks the host row (when the host acts) and then the listing row, so parallel edits and admin
 * decisions run one at a time.
 */
@Service
class ChargerListingService {

    static final int DEFAULT_MAX_LISTINGS = 20;
    private static final Set<ChargerStatus> HOST_DEFAULT_FILTER = EnumSet.complementOf(EnumSet.of(ChargerStatus.ARCHIVED));

    private final ChargerRepository chargers;
    private final ChargerPricingRepository pricing;
    private final ChargerImageRepository images;
    private final AmenityRepository amenities;
    private final ChargerPhotos photos;
    private final ChargerViews views;
    private final ChargerProperties properties;
    private final HostDirectory hosts;
    private final AddressDirectory addresses;
    private final ConnectorTypeService connectorTypes;
    private final AppProperties app;
    private final EntityManager entityManager;
    private final Clock clock;
    private final AvailabilityRuleRepository availabilityRules;

    ChargerListingService(ChargerRepository chargers, ChargerPricingRepository pricing, ChargerImageRepository images,
                          AmenityRepository amenities, ChargerPhotos photos, ChargerViews views,
                          ChargerProperties properties, HostDirectory hosts, AddressDirectory addresses,
                          ConnectorTypeService connectorTypes, AppProperties app, EntityManager entityManager,
                          Clock clock, AvailabilityRuleRepository availabilityRules) {
        this.availabilityRules = availabilityRules;
        this.chargers = chargers;
        this.pricing = pricing;
        this.images = images;
        this.amenities = amenities;
        this.photos = photos;
        this.views = views;
        this.properties = properties;
        this.hosts = hosts;
        this.addresses = addresses;
        this.connectorTypes = connectorTypes;
        this.app = app;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    // ------------------------------------------------------------ host: read

    @Transactional(readOnly = true)
    PageResponse<ChargerListingSummary> list(CurrentUser caller, Set<ChargerStatus> statuses, int page, int size) {
        HostInfo host = hostOf(caller);
        Set<ChargerStatus> filter = statuses == null || statuses.isEmpty() ? HOST_DEFAULT_FILTER : statuses;
        Page<Charger> found = chargers.findByHostProfileIdAndStatusIn(host.hostProfileId(), filter,
                PageRequest.of(page, size, Sort.by(Sort.Order.desc("id"))));
        return PageResponse.from(found, c -> views.summary(c, host.userId()));
    }

    @Transactional(readOnly = true)
    ChargerListingResponse get(CurrentUser caller, long chargerId) {
        return views.detail(owned(hostOf(caller), chargerId, false));
    }

    @Transactional(readOnly = true)
    Photo photo(CurrentUser caller, long chargerId, long photoId) {
        return photoOf(owned(hostOf(caller), chargerId, false), photoId);
    }

    // ------------------------------------------------------------ host: changes

    /** Creates a listing in DRAFT ("save as draft"); only the name is required. */
    @Transactional
    ChargerListingResponse create(CurrentUser caller, ChargerListingRequest request) {
        HostInfo host = lockVerifiedHost(caller);
        ListingValues values = normalize(request);
        int max = maxListingsPerHost();
        if (chargers.countByHostProfileIdAndStatusNot(host.hostProfileId(), ChargerStatus.ARCHIVED) >= max) {
            throw new ApiException(ErrorCode.CHARGER_LIMIT_REACHED, ErrorCode.CHARGER_LIMIT_REACHED.defaultMessage(),
                    Map.of("maxListings", max));
        }
        Charger charger = new Charger(host.hostProfileId());
        charger.setTimeZone(app.defaultTimeZone().getId());
        charger.apply(values);
        chargers.saveAndFlush(charger);
        applyChanges(charger, host.userId(), values, caller.id());
        return saved(charger);
    }

    /** Replaces the listing's details (PUT). */
    @Transactional
    ChargerListingResponse update(CurrentUser caller, long chargerId, ChargerListingRequest request) {
        HostInfo host = lockVerifiedHost(caller);
        ListingValues values = normalize(request);
        Charger charger = owned(host, chargerId, true);
        applyChanges(charger, host.userId(), values, caller.id());
        return saved(charger);
    }

    /** DRAFT / REJECTED → SUBMITTED once every required detail is present. */
    @Transactional
    ChargerListingResponse submit(CurrentUser caller, long chargerId) {
        HostInfo host = lockVerifiedHost(caller);
        Charger charger = owned(host, chargerId, true);
        if (!charger.getStatus().allowsIncomplete()) {
            throw conflict(charger, "submitted");
        }
        List<String> missing = ChargerViews.missingFields(charger,
                pricing.findByChargerIdAndEffectiveToIsNull(charger.getId()).isPresent(),
                images.countByChargerId(charger.getId()), availabilityRules.existsByChargerId(charger.getId()));
        if (!missing.isEmpty()) {
            throw new ApiException(ErrorCode.CHARGER_LISTING_INCOMPLETE,
                    ErrorCode.CHARGER_LISTING_INCOMPLETE.defaultMessage(), Map.of("missingFields", missing));
        }
        charger.submit(now());
        return saved(charger);
    }

    /** PUBLISHED → PAUSED: hidden from discovery, new bookings stop. Allowed even when suspended. */
    @Transactional
    ChargerListingResponse pause(CurrentUser caller, long chargerId) {
        Charger charger = owned(hostOf(caller), chargerId, true);
        if (charger.getStatus() != ChargerStatus.PUBLISHED) {
            throw conflict(charger, "paused");
        }
        charger.pause();
        return saved(charger);
    }

    /** APPROVED / PAUSED → PUBLISHED: publishes an approved listing or resumes a paused one. */
    @Transactional
    ChargerListingResponse resume(CurrentUser caller, long chargerId) {
        HostInfo host = lockVerifiedHost(caller);
        Charger charger = owned(host, chargerId, true);
        if (charger.getStatus() != ChargerStatus.APPROVED && charger.getStatus() != ChargerStatus.PAUSED) {
            throw conflict(charger, "published");
        }
        charger.publish();
        return saved(charger);
    }

    @Transactional
    ChargerListingResponse archive(CurrentUser caller, long chargerId) {
        Charger charger = owned(hostOf(caller), chargerId, true);
        archive(charger);
        return saved(charger);
    }

    @Transactional
    ChargerListingResponse addPhoto(CurrentUser caller, long chargerId, byte[] content) {
        HostInfo host = lockVerifiedHost(caller);
        Charger charger = owned(host, chargerId, true);
        requireEditable(charger);
        List<ChargerImage> existing = images.findByChargerIdOrderBySortOrderAscIdAsc(charger.getId());
        if (existing.size() >= properties.maxPhotos()) {
            throw new ApiException(ErrorCode.CHARGER_PHOTO_LIMIT_REACHED,
                    ErrorCode.CHARGER_PHOTO_LIMIT_REACHED.defaultMessage(), Map.of("maxPhotos", properties.maxPhotos()));
        }
        ChargerPhotos.Stored stored = photos.store(charger.getId(), content);
        int sortOrder = existing.isEmpty() ? 0 : existing.getLast().getSortOrder() + 1;
        images.saveAndFlush(new ChargerImage(charger.getId(), stored.key(), stored.contentType(), stored.width(),
                stored.height(), stored.sizeBytes(), sortOrder, existing.isEmpty()));
        return saved(charger);
    }

    @Transactional
    ChargerListingResponse deletePhoto(CurrentUser caller, long chargerId, long photoId) {
        HostInfo host = lockVerifiedHost(caller);
        Charger charger = owned(host, chargerId, true);
        requireEditable(charger);
        ChargerImage photo = images.findByIdAndChargerId(photoId, charger.getId()).orElseThrow(
                () -> new ApiException(ErrorCode.NOT_FOUND, "Photo not found."));
        if (!charger.getStatus().allowsIncomplete() && images.countByChargerId(charger.getId()) <= 1) {
            throw new ApiException(ErrorCode.CHARGER_PHOTO_REQUIRED);
        }
        images.delete(photo);
        images.flush();
        photos.deleteAfterCommit(photo.getStorageKey());
        if (photo.isCover()) {
            images.findByChargerIdOrderBySortOrderAscIdAsc(charger.getId()).stream().findFirst()
                    .ifPresent(next -> next.setCover(true));
        }
        return saved(charger);
    }

    @Transactional
    ChargerListingResponse setCoverPhoto(CurrentUser caller, long chargerId, long photoId) {
        HostInfo host = lockVerifiedHost(caller);
        Charger charger = owned(host, chargerId, true);
        requireEditable(charger);
        ChargerImage target = images.findByIdAndChargerId(photoId, charger.getId()).orElseThrow(
                () -> new ApiException(ErrorCode.NOT_FOUND, "Photo not found."));
        if (!target.isCover()) {
            // One cover per listing is a unique key: clear the old one first.
            images.findByChargerIdOrderBySortOrderAscIdAsc(charger.getId()).forEach(i -> i.setCover(false));
            images.flush();
            target.setCover(true);
        }
        return saved(charger);
    }

    // ------------------------------------------------------------ shared with admin moderation

    /**
     * Applies validated details: edits are allowed in DRAFT, REJECTED, APPROVED, PUBLISHED and
     * PAUSED. Approved listings must stay complete; a material change (address, coordinates,
     * charger type, connectors, power) sends them back to SUBMITTED (BR-CHG-05).
     */
    void applyChanges(Charger charger, long hostUserId, ListingValues values, long actorUserId) {
        requireEditable(charger);
        ChargerStatus status = charger.getStatus();
        SiteAddress currentSite = charger.getAddressId() == null ? null
                : addresses.findChargerSite(hostUserId, charger.getAddressId()).orElse(null);
        boolean material = !Objects.equals(currentSite, values.site())
                || charger.getChargerType() != values.chargerType()
                || !charger.getConnectorTypes().equals(values.connectorTypes())
                || !samePower(charger.getPowerKw(), values.powerKw());
        Instant now = now();
        saveLocation(charger, hostUserId, currentSite, values.site(), now);
        charger.apply(values);
        savePrice(charger, values, actorUserId, now);
        if (!status.allowsIncomplete()) {
            List<String> missing = ChargerViews.missingFields(charger, values.hourlyRate() != null,
                    images.countByChargerId(charger.getId()), availabilityRules.existsByChargerId(charger.getId()));
            if (!missing.isEmpty()) {
                // Rolls the whole change back, including any address or price row written above.
                throw new ApiException(ErrorCode.CHARGER_LISTING_INCOMPLETE,
                        "An approved listing must keep all required details.", Map.of("missingFields", missing));
            }
        }
        if (material && ChargerStatus.LIVE.contains(status)) {
            charger.submit(now);
        }
    }

    /** Any status → ARCHIVED, unless unpaid, confirmed or running bookings still need the charger. */
    void archive(Charger charger) {
        if (charger.getStatus() == ChargerStatus.ARCHIVED) {
            throw conflict(charger, "archived");
        }
        if (chargers.countActiveBookings(charger.getId(), clock.instant()) > 0) {
            throw new ApiException(ErrorCode.CHARGER_HAS_ACTIVE_BOOKINGS);
        }
        charger.archive(now());
    }

    Photo photoOf(Charger charger, long photoId) {
        ChargerImage image = images.findByIdAndChargerId(photoId, charger.getId()).orElseThrow(
                () -> new ApiException(ErrorCode.NOT_FOUND, "Photo not found."));
        return new Photo(photos.read(image.getStorageKey()), image.getContentType());
    }

    ChargerListingResponse saved(Charger charger) {
        chargers.flush();
        entityManager.refresh(charger); // created_at / updated_at are set by MySQL
        return views.detail(charger);
    }

    /** Validates a request and resolves connector and amenity codes. */
    ListingValues normalize(ChargerListingRequest r) {
        SiteAddress site = site(r);
        Set<String> connectors = r.connectorTypes() == null || r.connectorTypes().isEmpty() ? Set.of()
                : connectorTypes.requireActive(r.connectorTypes(), "connectorTypes");
        if (r.chargerType() != null && !connectors.isEmpty()) {
            Map<String, ConnectorCurrent> currents = connectorTypes.currents(connectors);
            for (String code : connectors) {
                ConnectorCurrent current = currents.get(code);
                boolean fits = r.chargerType() == ChargerType.AC ? current.supportsAc() : current.supportsDc();
                if (!fits) {
                    throw ApiException.invalidField("connectorTypes", "CONNECTOR_NOT_SUPPORTED",
                            code + " is not an " + r.chargerType() + " connector.");
                }
            }
        }
        if (r.chargerType() != null && r.powerKw() != null
                && (r.powerKw().compareTo(r.chargerType().minKw()) < 0
                    || r.powerKw().compareTo(r.chargerType().maxKw()) > 0)) {
            throw ApiException.invalidField("powerKw", "INVALID_POWER", r.chargerType() + " chargers must have "
                    + r.chargerType().minKw() + "–" + r.chargerType().maxKw() + " kW.");
        }
        if (r.numberOfConnectors() != null && r.numberOfConnectors() < connectors.size()) {
            throw ApiException.invalidField("numberOfConnectors", "TOO_FEW_CONNECTORS",
                    "There must be at least one connector per connector type.");
        }
        BigDecimal rate = r.pricing() == null ? null : r.pricing().hourlyRate().setScale(2, RoundingMode.UNNECESSARY);
        BigDecimal minimum = r.pricing() == null || r.pricing().minimumPrice() == null ? null
                : r.pricing().minimumPrice().setScale(2, RoundingMode.UNNECESSARY);
        return new ListingValues(r.name().trim(), clean(r.description()), r.propertyType(), site, r.chargerType(),
                connectors, r.powerKw() == null ? null : r.powerKw().setScale(1, RoundingMode.UNNECESSARY),
                clean(r.manufacturer()), clean(r.model()), r.numberOfConnectors(),
                Boolean.TRUE.equals(r.tetheredCable()), r.parkingType(), clean(r.parkingDetails()),
                clean(r.accessInstructions()), clean(r.houseRules()), amenityIds(r.amenities()), rate, minimum);
    }

    // ------------------------------------------------------------ internals

    private void saveLocation(Charger charger, long hostUserId, SiteAddress current, SiteAddress next, Instant now) {
        if (next == null) {
            if (charger.getAddressId() != null) {
                addresses.deleteChargerSite(hostUserId, charger.getAddressId(), now);
                charger.setLocation(null, null, null);
            }
            return;
        }
        if (next.equals(current)) {
            return;
        }
        long addressId = addresses.saveChargerSite(hostUserId, charger.getAddressId(), next);
        boolean moved = current == null || current.latitude().compareTo(next.latitude()) != 0
                || current.longitude().compareTo(next.longitude()) != 0;
        if (moved || charger.getPublicLatitude() == null) {
            PublicLocation location = PublicLocation.obfuscate(next.latitude(), next.longitude());
            charger.setLocation(addressId, location.latitude(), location.longitude());
        } else {
            charger.setLocation(addressId, charger.getPublicLatitude(), charger.getPublicLongitude());
        }
    }

    /**
     * Keeps the price history (BR-CHG-06): a draft's price is corrected in place (no driver has
     * seen it); otherwise a change closes the current row and starts a new one.
     */
    private void savePrice(Charger charger, ListingValues v, long actorUserId, Instant now) {
        ChargerPricing current = pricing.findByChargerIdAndEffectiveToIsNull(charger.getId()).orElse(null);
        if (v.hourlyRate() == null) {
            if (current != null) {
                current.close(closingInstant(current, now));
            }
            return;
        }
        if (current != null && current.sameAs(v.hourlyRate(), v.minimumPrice())) {
            return;
        }
        if (current != null && charger.getStatus() == ChargerStatus.DRAFT) {
            current.correct(v.hourlyRate(), v.minimumPrice(), actorUserId);
            return;
        }
        Instant from = now;
        if (current != null) {
            from = closingInstant(current, now);
            current.close(from);
            pricing.flush(); // only one current price per listing (unique key)
        }
        pricing.saveAndFlush(new ChargerPricing(charger.getId(), app.currency(), v.hourlyRate(), v.minimumPrice(),
                from, actorUserId));
    }

    private static Instant closingInstant(ChargerPricing current, Instant now) {
        return now.isAfter(current.getEffectiveFrom()) ? now : current.getEffectiveFrom().plus(1, ChronoUnit.MICROS);
    }

    private static SiteAddress site(ChargerListingRequest r) {
        Map<String, Object> group = new LinkedHashMap<>();
        group.put("addressLine1", clean(r.addressLine1()));
        group.put("city", clean(r.city()));
        group.put("state", clean(r.state()));
        group.put("pinCode", clean(r.pinCode()));
        group.put("latitude", r.latitude());
        group.put("longitude", r.longitude());
        boolean anyAddress = group.values().stream().anyMatch(Objects::nonNull) || clean(r.addressLine2()) != null
                || clean(r.landmark()) != null || clean(r.locality()) != null;
        if (!anyAddress) {
            return null;
        }
        for (Map.Entry<String, Object> field : group.entrySet()) {
            if (field.getValue() == null) {
                throw ApiException.invalidField(field.getKey(), "ADDRESS_INCOMPLETE",
                        "Address line 1, city, state, PIN code, latitude and longitude are required together.");
            }
        }
        return new SiteAddress(clean(r.addressLine1()), clean(r.addressLine2()), clean(r.landmark()),
                clean(r.locality()), clean(r.city()), clean(r.state()), r.pinCode().trim(), "IN",
                r.latitude().setScale(6, RoundingMode.UNNECESSARY), r.longitude().setScale(6, RoundingMode.UNNECESSARY));
    }

    private Set<Long> amenityIds(List<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return Set.of();
        }
        Set<String> normalized = codes.stream().map(c -> c.trim().toUpperCase(Locale.ROOT))
                .collect(Collectors.toCollection(TreeSet::new));
        Map<String, Amenity> found = new HashMap<>();
        amenities.findByCodeIn(normalized).forEach(a -> found.put(a.getCode(), a));
        Set<Long> ids = new TreeSet<>();
        for (String code : normalized) {
            Amenity amenity = found.get(code);
            if (amenity == null || !amenity.isActive()) {
                throw ApiException.invalidField("amenities", "INVALID_AMENITY",
                        "Unknown amenity: " + code + ". See GET /api/v1/public/amenities.");
            }
            ids.add(amenity.getId());
        }
        return ids;
    }

    private int maxListingsPerHost() {
        try {
            return chargers.maxListingsPerHostSetting().map(Integer::parseInt).orElse(DEFAULT_MAX_LISTINGS);
        } catch (NumberFormatException e) {
            return DEFAULT_MAX_LISTINGS;
        }
    }

    private HostInfo hostOf(CurrentUser caller) {
        return hosts.findByUserId(caller.id()).orElseThrow(() -> new ApiException(ErrorCode.HOST_NOT_VERIFIED));
    }

    /** Locks the host row; the host must be VERIFIED with an active, email-verified account. */
    private HostInfo lockVerifiedHost(CurrentUser caller) {
        caller.requireVerifiedEmail();
        HostInfo host = hosts.lockByUserId(caller.id())
                .orElseThrow(() -> new ApiException(ErrorCode.HOST_NOT_VERIFIED));
        if (host.status() == HostStatus.SUSPENDED) {
            throw new ApiException(ErrorCode.HOST_CAPABILITY_SUSPENDED);
        }
        if (host.status() != HostStatus.VERIFIED) {
            throw new ApiException(ErrorCode.HOST_NOT_VERIFIED);
        }
        return host;
    }

    private Charger owned(HostInfo host, long chargerId, boolean lock) {
        return (lock ? chargers.lockById(chargerId) : chargers.findById(chargerId))
                .filter(c -> c.getHostProfileId() == host.hostProfileId())
                .orElseThrow(ChargerListingService::notFound);
    }

    private static void requireEditable(Charger charger) {
        if (!charger.getStatus().editable()) {
            throw new ApiException(ErrorCode.CHARGER_LISTING_LOCKED,
                    "This listing cannot be changed while it is " + charger.getStatus() + ".");
        }
    }

    static ApiException conflict(Charger charger, String action) {
        return new ApiException(ErrorCode.CHARGER_STATUS_CONFLICT,
                "A " + charger.getStatus() + " listing cannot be " + action + ".");
    }

    static ApiException notFound() {
        return new ApiException(ErrorCode.NOT_FOUND, "Charger listing not found.");
    }

    private static boolean samePower(BigDecimal a, BigDecimal b) {
        return a == null ? b == null : b != null && a.compareTo(b) == 0;
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    record Photo(byte[] content, String contentType) {
    }
}
