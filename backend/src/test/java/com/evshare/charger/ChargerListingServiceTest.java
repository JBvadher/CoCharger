package com.evshare.charger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.evshare.address.AddressDirectory;
import com.evshare.address.AddressDirectory.SiteAddress;
import com.evshare.common.config.AppProperties;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.connector.ConnectorCurrent;
import com.evshare.connector.ConnectorTypeService;
import com.evshare.host.HostDirectory;
import com.evshare.host.HostDirectory.HostInfo;
import com.evshare.host.HostStatus;
import com.evshare.security.CurrentUser;
import com.evshare.user.RoleCode;
import com.evshare.user.UserStatus;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class ChargerListingServiceTest {

    static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");
    static final Map<String, ConnectorCurrent> CURRENTS = Map.of("TYPE_2", ConnectorCurrent.AC,
            "CCS2", ConnectorCurrent.DC, "CHADEMO", ConnectorCurrent.DC, "GB_T", ConnectorCurrent.AC_DC);
    static final CurrentUser HOST_USER = new CurrentUser(5, "h@evshare.test", UserStatus.ACTIVE, true, 1,
            Set.of(RoleCode.DRIVER, RoleCode.HOST));
    static final SiteAddress SITE = new SiteAddress("1 Test Lane", null, null, "Indiranagar", "Bengaluru",
            "Karnataka", "560038", "IN", new BigDecimal("12.971900"), new BigDecimal("77.641200"));

    final ChargerRepository chargers = mock(ChargerRepository.class);
    final ChargerPricingRepository pricing = mock(ChargerPricingRepository.class);
    final ChargerImageRepository images = mock(ChargerImageRepository.class);
    final AmenityRepository amenities = mock(AmenityRepository.class);
    final HostDirectory hosts = mock(HostDirectory.class);
    final AddressDirectory addresses = mock(AddressDirectory.class);
    final ConnectorTypeService connectorTypes = mock(ConnectorTypeService.class);
    final AppProperties app = mock(AppProperties.class);
    final AvailabilityRuleRepository availabilityRules = mock(AvailabilityRuleRepository.class);
    final ChargerListingService service = new ChargerListingService(chargers, pricing, images, amenities,
            mock(ChargerPhotos.class), mock(ChargerViews.class), new ChargerProperties(5_242_880, 10, 1920), hosts,
            addresses, connectorTypes, app, mock(EntityManager.class), Clock.fixed(NOW, ZoneOffset.UTC),
            availabilityRules);

    @BeforeEach
    @SuppressWarnings("unchecked")
    void catalog() {
        when(availabilityRules.existsByChargerId(anyLong())).thenReturn(true);
        when(app.defaultTimeZone()).thenReturn(java.time.ZoneId.of("Asia/Kolkata"));
        when(connectorTypes.requireActive(anyCollection(), anyString()))
                .thenAnswer(inv -> new TreeSet<>((Collection<String>) inv.getArgument(0)));
        when(connectorTypes.currents(anyCollection())).thenAnswer(inv -> {
            Map<String, ConnectorCurrent> result = new HashMap<>();
            ((Collection<String>) inv.getArgument(0)).forEach(c -> result.put(c, CURRENTS.get(c)));
            return result;
        });
        when(app.currency()).thenReturn("INR");
        when(images.countByChargerId(anyLong())).thenReturn(1L);
    }

    @Test
    void onlyVerifiedHostsCreateListings() {
        when(hosts.lockByUserId(5)).thenReturn(Optional.of(new HostInfo(9, 5, "Ravi", HostStatus.SUBMITTED)));
        assertCode(() -> service.create(HOST_USER, draft("My driveway charger")), ErrorCode.HOST_NOT_VERIFIED);

        when(hosts.lockByUserId(5)).thenReturn(Optional.of(new HostInfo(9, 5, "Ravi", HostStatus.SUSPENDED)));
        assertCode(() -> service.create(HOST_USER, draft("My driveway charger")), ErrorCode.HOST_CAPABILITY_SUSPENDED);

        CurrentUser unverifiedEmail = new CurrentUser(5, "h@evshare.test", UserStatus.ACTIVE, false, 1,
                Set.of(RoleCode.HOST));
        assertCode(() -> service.create(unverifiedEmail, draft("My driveway charger")), ErrorCode.EMAIL_NOT_VERIFIED);
        verify(chargers, never()).saveAndFlush(any());
    }

    @Test
    void listingLimitComesFromPlatformSettings() {
        when(hosts.lockByUserId(5)).thenReturn(Optional.of(new HostInfo(9, 5, "Ravi", HostStatus.VERIFIED)));
        when(chargers.maxListingsPerHostSetting()).thenReturn(Optional.of("3"));
        when(chargers.countByHostProfileIdAndStatusNot(9, ChargerStatus.ARCHIVED)).thenReturn(3L);
        ApiException e = catchApi(() -> service.create(HOST_USER, draft("My driveway charger")));
        assertThat(e.code()).isEqualTo(ErrorCode.CHARGER_LIMIT_REACHED);
        assertThat(e.details()).containsEntry("maxListings", 3);
    }

    @Test
    void connectorsMustMatchTheChargerType() {
        assertField(() -> service.normalize(full(ChargerType.AC, List.of("CCS2"), "7.4")), "CONNECTOR_NOT_SUPPORTED");
        assertField(() -> service.normalize(full(ChargerType.DC, List.of("TYPE_2"), "30.0")), "CONNECTOR_NOT_SUPPORTED");
        assertThat(service.normalize(full(ChargerType.DC, List.of("CCS2", "GB_T"), "60.0")).connectorTypes())
                .containsExactly("CCS2", "GB_T");
    }

    @Test
    void powerMustFitTheChargerType() {
        assertField(() -> service.normalize(full(ChargerType.AC, List.of("TYPE_2"), "60.0")), "INVALID_POWER");
        assertField(() -> service.normalize(full(ChargerType.DC, List.of("CCS2"), "3.3")), "INVALID_POWER");
    }

    @Test
    void addressFieldsAreAllOrNothing() {
        ChargerListingRequest cityOnly = new ChargerListingRequest("My driveway charger", null, null, null, null, null,
                null, "Bengaluru", null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null);
        ApiException e = catchApi(() -> service.normalize(cityOnly));
        assertThat(e.fieldErrors().getFirst().field()).isEqualTo("addressLine1");
        assertThat(e.fieldErrors().getFirst().code()).isEqualTo("ADDRESS_INCOMPLETE");
        assertThat(service.normalize(draft("My driveway charger")).site()).isNull();
        assertThat(service.normalize(full(ChargerType.AC, List.of("TYPE_2"), "7.4")).site()).isEqualTo(SITE);
    }

    @Test
    void connectorCountCoversEveryType() {
        ChargerListingRequest r = full(ChargerType.DC, List.of("CCS2", "CHADEMO"), "50.0");
        ChargerListingRequest one = new ChargerListingRequest(r.name(), r.description(), r.propertyType(),
                r.addressLine1(), null, null, r.locality(), r.city(), r.state(), r.pinCode(), null, r.latitude(),
                r.longitude(), r.chargerType(), r.connectorTypes(), r.powerKw(), null, null, 1, null,
                r.parkingType(), null, null, null, null, r.pricing());
        assertField(() -> service.normalize(one), "TOO_FEW_CONNECTORS");
    }

    @Test
    void unknownAmenitiesAreRejected() {
        when(amenities.findByCodeIn(anyCollection())).thenReturn(List.of());
        ChargerListingRequest r = new ChargerListingRequest("My driveway charger", null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                List.of("HELIPAD"), null);
        assertField(() -> service.normalize(r), "INVALID_AMENITY");
    }

    @Test
    void materialEditOfAPublishedListingGoesBackToReview() {
        Charger charger = published();
        service.applyChanges(charger, 5, service.normalize(full(ChargerType.AC, List.of("TYPE_2"), "11.0")), 5);
        assertThat(charger.getStatus()).isEqualTo(ChargerStatus.SUBMITTED);
        assertThat(charger.isPublished()).isFalse();
    }

    @Test
    void nonMaterialEditOfAPublishedListingAppliesImmediately() {
        Charger charger = published();
        ChargerListingRequest r = full(ChargerType.AC, List.of("TYPE_2"), "7.4");
        ChargerListingRequest renamed = new ChargerListingRequest("Renamed driveway charger", "New text",
                r.propertyType(), r.addressLine1(), null, null, r.locality(), r.city(), r.state(), r.pinCode(), null,
                r.latitude(), r.longitude(), r.chargerType(), r.connectorTypes(), r.powerKw(), null, null, null, true,
                r.parkingType(), "Fits an SUV", null, null, null, new ChargerListingRequest.Pricing(
                        new BigDecimal("95.00"), null));
        service.applyChanges(charger, 5, service.normalize(renamed), 5);
        assertThat(charger.getStatus()).isEqualTo(ChargerStatus.PUBLISHED);
        assertThat(charger.getName()).isEqualTo("Renamed driveway charger");
        verify(pricing).saveAndFlush(any(ChargerPricing.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void approvedListingsCannotDropRequiredDetails() {
        Charger charger = published();
        ApiException e = catchApi(() -> service.applyChanges(charger, 5, service.normalize(draft("Just a name")), 5));
        assertThat(e.code()).isEqualTo(ErrorCode.CHARGER_LISTING_INCOMPLETE);
        assertThat((List<Object>) e.details().get("missingFields")).contains("address", "pricing", "powerKw");
    }

    @Test
    void lockedStatusesCannotBeEdited() {
        Charger charger = published();
        charger.submit(NOW);
        assertCode(() -> service.applyChanges(charger, 5, service.normalize(draft("Just a name")), 5),
                ErrorCode.CHARGER_LISTING_LOCKED);
    }

    @Test
    void archivingIsBlockedByActiveBookings() {
        Charger charger = published();
        when(chargers.countActiveBookings(eq(1L), any())).thenReturn(1L);
        assertCode(() -> service.archive(charger), ErrorCode.CHARGER_HAS_ACTIVE_BOOKINGS);
        when(chargers.countActiveBookings(eq(1L), any())).thenReturn(0L);
        service.archive(charger);
        assertThat(charger.getStatus()).isEqualTo(ChargerStatus.ARCHIVED);
        assertThat(charger.getArchivedAt()).isEqualTo(NOW);
        assertCode(() -> service.archive(charger), ErrorCode.CHARGER_STATUS_CONFLICT);
    }

    // ------------------------------------------------------------ helpers

    private Charger published() {
        Charger charger = new Charger(9);
        ReflectionTestUtils.setField(charger, "id", 1L);
        charger.apply(service.normalize(full(ChargerType.AC, List.of("TYPE_2"), "7.4")));
        charger.setLocation(77L, new BigDecimal("12.974300"), new BigDecimal("77.639600"));
        charger.submit(NOW);
        charger.startReview(2, NOW);
        charger.approve(2, NOW);
        charger.publish();
        when(addresses.findChargerSite(5, 77)).thenReturn(Optional.of(SITE));
        when(addresses.saveChargerSite(eq(5L), any(), any())).thenReturn(77L);
        ChargerPricing price = new ChargerPricing(1, "INR", new BigDecimal("80.00"), null, NOW.minusSeconds(3600), 5);
        when(pricing.findByChargerIdAndEffectiveToIsNull(1)).thenReturn(Optional.of(price));
        return charger;
    }

    static ChargerListingRequest draft(String name) {
        return new ChargerListingRequest(name, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    static ChargerListingRequest full(ChargerType type, List<String> connectors, String kw) {
        return new ChargerListingRequest("My driveway charger", "Wall box on a private driveway.", PropertyType.HOUSE,
                "1 Test Lane", null, null, "Indiranagar", "Bengaluru", "Karnataka", "560038", null,
                new BigDecimal("12.9719"), new BigDecimal("77.6412"), type, connectors, new BigDecimal(kw), null, null,
                null, null, ParkingType.DRIVEWAY, null, null, null, null,
                new ChargerListingRequest.Pricing(new BigDecimal("80"), null));
    }

    private static ApiException catchApi(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        try {
            call.call();
        } catch (ApiException e) {
            return e;
        } catch (Throwable t) {
            throw new AssertionError("Expected ApiException", t);
        }
        throw new AssertionError("Expected ApiException");
    }

    private static void assertCode(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorCode code) {
        assertThat(catchApi(call).code()).isEqualTo(code);
    }

    private static void assertField(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, String fieldCode) {
        ApiException e = catchApi(call);
        assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThat(e.fieldErrors().getFirst().code()).isEqualTo(fieldCode);
    }
}
