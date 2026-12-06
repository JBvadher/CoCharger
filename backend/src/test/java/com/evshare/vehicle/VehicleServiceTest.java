package com.evshare.vehicle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.connector.ConnectorCurrent;
import com.evshare.connector.ConnectorTypeService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.test.util.ReflectionTestUtils;

class VehicleServiceTest {

    static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");
    static final Map<String, ConnectorCurrent> CURRENTS = Map.of("TYPE_1", ConnectorCurrent.AC,
            "TYPE_2", ConnectorCurrent.AC, "CCS1", ConnectorCurrent.DC, "CCS2", ConnectorCurrent.DC,
            "CHADEMO", ConnectorCurrent.DC, "DOMESTIC_SOCKET", ConnectorCurrent.AC);

    final VehicleRepository repository = mock(VehicleRepository.class);
    final ConnectorTypeService connectorTypes = mock(ConnectorTypeService.class);
    final VehicleService service = new VehicleService(repository, connectorTypes, mock(EntityManager.class),
            Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    @SuppressWarnings("unchecked")
    void connectorCatalog() {
        when(connectorTypes.requireActive(anyCollection(), anyString()))
                .thenAnswer(inv -> new TreeSet<>((Collection<String>) inv.getArgument(0)));
        when(connectorTypes.currents(anyCollection())).thenAnswer(inv -> {
            Collection<String> codes = inv.getArgument(0);
            Map<String, ConnectorCurrent> result = new java.util.HashMap<>();
            codes.forEach(c -> result.put(c, CURRENTS.get(c)));
            return result;
        });
    }

    static VehicleRequest request(List<String> connectors, String dcKw) {
        return new VehicleRequest(" Tata ", " Nexon EV ", " ", null, 2024, "ka-01 ab 1234", connectors,
                new BigDecimal("40.50"), new BigDecimal("7.20"), dcKw == null ? null : new BigDecimal(dcKw), null);
    }

    static VehicleRequest valid() {
        return request(List.of("CCS2"), "60.00");
    }

    @Test
    void valuesAreNormalised() {
        VehicleValues values = service.normalize(5, valid());
        assertThat(values.manufacturer()).isEqualTo("Tata");
        assertThat(values.model()).isEqualTo("Nexon EV");
        assertThat(values.variant()).isNull();
        assertThat(values.registrationNumber()).isEqualTo("KA01AB1234");
        assertThat(values.connectorTypes()).containsExactly("CCS2");
    }

    @Test
    void dcPowerNeedsADcConnectorAndEveryVehicleNeedsAnAcConnector() {
        assertThatThrownBy(() -> service.normalize(5, request(List.of("TYPE_2"), "50.00")))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.fieldErrors().getFirst().code()).isEqualTo("DC_NOT_SUPPORTED"));
        assertThatThrownBy(() -> service.normalize(5, request(List.of("CHADEMO"), "50.00")))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.fieldErrors().getFirst().code()).isEqualTo("AC_NOT_SUPPORTED"));
        assertThat(service.normalize(5, request(List.of("TYPE_2"), null)).dcChargingKw()).isNull();
        assertThat(service.normalize(5, request(List.of("CHADEMO", "TYPE_1"), "50"))).isNotNull();
    }

    @Test
    void registrationAndImageKeyRules() {
        assertThat(VehicleService.registration(null)).isNull();
        assertThat(VehicleService.registration("  ")).isNull();
        assertThat(VehicleService.registration("22 BH 1234 AA")).isEqualTo("22BH1234AA");
        assertThatThrownBy(() -> VehicleService.registration("KA/01")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> VehicleService.registration("AB1")).isInstanceOf(ApiException.class);

        String uuid = "3f2a1c9e-8d4b-4e7a-9c1d-2b5e6f7a8b9c";
        assertThat(VehicleService.imageKey(5, "vehicles/5/" + uuid + ".jpg")).isEqualTo("vehicles/5/" + uuid + ".jpg");
        for (String bad : List.of("vehicles/6/" + uuid + ".jpg", "avatars/5/" + uuid + ".jpg",
                "vehicles/5/../6/" + uuid + ".jpg", "vehicles/5/photo.jpg")) {
            assertThatThrownBy(() -> VehicleService.imageKey(5, bad)).as(bad)
                    .isInstanceOfSatisfying(ApiException.class,
                            e -> assertThat(e.fieldErrors().getFirst().code()).isEqualTo("INVALID_IMAGE_KEY"));
        }
    }

    @Test
    void eleventhVehicleIsRejectedAfterLockingTheOwner() {
        when(repository.countByUserIdAndDeletedAtIsNull(1)).thenReturn(10L);
        assertThatThrownBy(() -> service.create(1, valid())).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.code()).isEqualTo(ErrorCode.VEHICLE_LIMIT_REACHED);
            assertThat(e.details()).containsEntry("maxVehicles", 10);
        });
        InOrder order = inOrder(repository);
        order.verify(repository).lockOwner(1);
        order.verify(repository).countByUserIdAndDeletedAtIsNull(1);
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void firstVehicleBecomesDefaultLaterOnesDoNot() {
        when(repository.countByUserIdAndDeletedAtIsNull(1)).thenReturn(0L, 1L);
        when(repository.saveAndFlush(any())).thenAnswer(inv -> {
            ReflectionTestUtils.setField((Object) inv.getArgument(0), "id", 9L);
            return inv.getArgument(0);
        });
        assertThat(service.create(1, valid()).isDefault()).isTrue();
        assertThat(service.create(1, request(List.of("TYPE_2"), null)).isDefault()).isFalse();
    }

    @Test
    void duplicateRegistrationIsAConflict() {
        when(repository.existsByUserIdAndRegistrationNumberAndDeletedAtIsNullAndIdNot(1, "KA01AB1234", 0))
                .thenReturn(true);
        assertThatThrownBy(() -> service.create(1, valid())).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.VEHICLE_ALREADY_REGISTERED));
    }

    @Test
    void vehiclesOfOtherUsersAreNotFound() {
        when(repository.findByIdAndUserIdAndDeletedAtIsNull(eq(7L), anyLong())).thenReturn(Optional.empty());
        for (Runnable call : new Runnable[] {
                () -> service.get(1, 7), () -> service.update(1, 7, valid()), () -> service.delete(1, 7),
                () -> service.setDefault(1, 7)}) {
            assertThatThrownBy(call::run).isInstanceOfSatisfying(ApiException.class,
                    e -> assertThat(e.code()).isEqualTo(ErrorCode.NOT_FOUND));
        }
        assertThat(service.findCompatibleConnectorTypes(1, 7)).isEmpty();
    }

    @Test
    void settingTheDefaultClearsTheOldOneFirst() {
        Vehicle old = vehicle(1, 3, true);
        Vehicle target = vehicle(1, 4, false);
        when(repository.findByIdAndUserIdAndDeletedAtIsNull(4, 1)).thenReturn(Optional.of(target));
        when(repository.findByUserIdAndDeletedAtIsNullOrderByIdAsc(1)).thenReturn(List.of(old, target));
        assertThat(service.setDefault(1, 4).isDefault()).isTrue();
        assertThat(old.isDefaultVehicle()).isFalse();
        InOrder order = inOrder(repository);
        order.verify(repository).lockOwner(1);
        order.verify(repository).flush();
        order.verify(repository).saveAndFlush(target);
    }

    @Test
    void deletingIsSoftAndPromotesTheOldestRemainingVehicle() {
        Vehicle deleted = vehicle(1, 3, true);
        Vehicle next = vehicle(1, 5, false);
        when(repository.findByIdAndUserIdAndDeletedAtIsNull(3, 1)).thenReturn(Optional.of(deleted));
        when(repository.findByUserIdAndDeletedAtIsNullOrderByIdAsc(1)).thenReturn(List.of(next));
        service.delete(1, 3);
        assertThat(ReflectionTestUtils.getField(deleted, "deletedAt")).isEqualTo(NOW);
        assertThat(deleted.isDefaultVehicle()).isFalse();
        assertThat(next.isDefaultVehicle()).isTrue();
        verify(repository, never()).delete(any());
    }

    @Test
    void vehicleOfAnActiveBookingCannotBeDeleted() {
        Vehicle vehicle = vehicle(1, 3, false);
        when(repository.findByIdAndUserIdAndDeletedAtIsNull(3, 1)).thenReturn(Optional.of(vehicle));
        when(repository.countActiveBookings(3, NOW)).thenReturn(1L);
        assertThatThrownBy(() -> service.delete(1, 3)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.VEHICLE_IN_USE));
        assertThat(ReflectionTestUtils.getField(vehicle, "deletedAt")).isNull();
    }

    @Test
    void compatibleConnectorsOfAnOwnedVehicle() {
        Vehicle vehicle = vehicle(1, 3, true);
        when(repository.findByIdAndUserIdAndDeletedAtIsNull(3, 1)).thenReturn(Optional.of(vehicle));
        assertThat(service.findCompatibleConnectorTypes(1, 3)).contains(Set.of("CCS2", "TYPE_2"));
    }

    private Vehicle vehicle(long userId, long id, boolean isDefault) {
        Vehicle vehicle = new Vehicle(userId);
        vehicle.apply(service.normalize(userId, valid()));
        vehicle.setDefault(isDefault);
        ReflectionTestUtils.setField(vehicle, "id", id);
        return vehicle;
    }
}
