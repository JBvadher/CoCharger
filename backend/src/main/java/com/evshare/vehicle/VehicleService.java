package com.evshare.vehicle;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.connector.ConnectorCompatibility;
import com.evshare.connector.ConnectorCurrent;
import com.evshare.connector.ConnectorTypeService;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The caller's vehicles (FR-VEH-01..03). Every query is scoped by owner: another user's vehicle
 * is {@code 404 NOT_FOUND}, so ids cannot be probed. Writes lock the owner's user row, so the
 * limit of {@value #MAX_VEHICLES}, the single default vehicle and per-user unique registration
 * numbers hold under concurrent requests.
 */
@Service
public class VehicleService {

    static final int MAX_VEHICLES = 10;

    private static final Pattern REGISTRATION = Pattern.compile("^[A-Z0-9]{4,20}$");
    private static final Pattern REGISTRATION_SEPARATORS = Pattern.compile("[\\s-]");
    private static final Pattern IMAGE_FILE =
            Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.jpg$");

    private final VehicleRepository vehicles;
    private final ConnectorTypeService connectorTypes;
    private final EntityManager entityManager;
    private final Clock clock;

    VehicleService(VehicleRepository vehicles, ConnectorTypeService connectorTypes, EntityManager entityManager,
                   Clock clock) {
        this.vehicles = vehicles;
        this.connectorTypes = connectorTypes;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    List<VehicleResponse> list(long userId) {
        return vehicles.findByUserIdAndDeletedAtIsNullOrderByIdAsc(userId).stream()
                .sorted(Comparator.comparing((Vehicle v) -> !v.isDefaultVehicle()))
                .map(VehicleResponse::of).toList();
    }

    @Transactional(readOnly = true)
    VehicleResponse get(long userId, long vehicleId) {
        return VehicleResponse.of(load(userId, vehicleId));
    }

    @Transactional
    VehicleResponse create(long userId, VehicleRequest request) {
        VehicleValues values = normalize(userId, request);
        vehicles.lockOwner(userId);
        long count = vehicles.countByUserIdAndDeletedAtIsNull(userId);
        if (count >= MAX_VEHICLES) {
            throw new ApiException(ErrorCode.VEHICLE_LIMIT_REACHED, ErrorCode.VEHICLE_LIMIT_REACHED.defaultMessage(),
                    Map.of("maxVehicles", MAX_VEHICLES));
        }
        requireUniqueRegistration(userId, values.registrationNumber(), 0);
        Vehicle vehicle = new Vehicle(userId);
        vehicle.apply(values);
        vehicle.setDefault(count == 0);
        return saved(vehicle);
    }

    @Transactional
    VehicleResponse update(long userId, long vehicleId, VehicleRequest request) {
        VehicleValues values = normalize(userId, request);
        vehicles.lockOwner(userId);
        Vehicle vehicle = load(userId, vehicleId);
        requireUniqueRegistration(userId, values.registrationNumber(), vehicleId);
        vehicle.apply(values);
        return saved(vehicle);
    }

    @Transactional
    VehicleResponse setDefault(long userId, long vehicleId) {
        vehicles.lockOwner(userId);
        Vehicle target = load(userId, vehicleId);
        if (!target.isDefaultVehicle()) {
            // Clear the old default first: one default per user is a unique key in MySQL.
            vehicles.findByUserIdAndDeletedAtIsNullOrderByIdAsc(userId).forEach(v -> v.setDefault(false));
            vehicles.flush();
            target.setDefault(true);
        }
        return saved(target);
    }

    /**
     * Soft-deletes the vehicle. Blocked with {@code 409 VEHICLE_IN_USE} while an unpaid, confirmed
     * or running booking that has not ended uses it (FR-VEH-02, E13). When the default vehicle is
     * deleted, the oldest remaining vehicle becomes the default.
     */
    @Transactional
    void delete(long userId, long vehicleId) {
        vehicles.lockOwner(userId);
        Vehicle vehicle = load(userId, vehicleId);
        if (vehicles.countActiveBookings(vehicleId, clock.instant()) > 0) {
            throw new ApiException(ErrorCode.VEHICLE_IN_USE);
        }
        boolean wasDefault = vehicle.isDefaultVehicle();
        vehicle.markDeleted(clock.instant());
        vehicles.flush();
        if (wasDefault) {
            vehicles.findByUserIdAndDeletedAtIsNullOrderByIdAsc(userId).stream().findFirst()
                    .ifPresent(next -> next.setDefault(true));
        }
    }

    /**
     * For charger search and booking: the charger connector types the user's vehicle can use, or
     * empty when the vehicle does not exist, is deleted or belongs to someone else.
     */
    @Transactional(readOnly = true)
    public Optional<Set<String>> findCompatibleConnectorTypes(long userId, long vehicleId) {
        return vehicles.findByIdAndUserIdAndDeletedAtIsNull(vehicleId, userId)
                .map(v -> ConnectorCompatibility.chargerConnectorsFor(v.getConnectorTypes()));
    }

    /** For booking: the user's live vehicle, or empty like {@link #findCompatibleConnectorTypes}. */
    @Transactional(readOnly = true)
    public Optional<BookingVehicle> findForBooking(long userId, long vehicleId) {
        return vehicles.findByIdAndUserIdAndDeletedAtIsNull(vehicleId, userId).map(v -> new BookingVehicle(v.getId(),
                v.getMake() + " " + v.getModel() + (v.getNickname() == null ? "" : " (" + v.getNickname() + ")"),
                v.getRegistrationNumber(), ConnectorCompatibility.chargerConnectorsFor(v.getConnectorTypes())));
    }

    /** @param label make, model and nickname */
    public record BookingVehicle(long id, String label, String registrationNumber, Set<String> chargerConnectors) {
    }

    VehicleValues normalize(long userId, VehicleRequest request) {
        Set<String> connectors = connectorTypes.requireActive(request.connectorTypes(), "connectorTypes");
        Collection<ConnectorCurrent> currents = connectorTypes
                .currents(ConnectorCompatibility.chargerConnectorsFor(connectors)).values();
        if (currents.stream().noneMatch(ConnectorCurrent::supportsAc)) {
            throw ApiException.invalidField("acChargingKw", "AC_NOT_SUPPORTED",
                    "Add the vehicle's AC connector (for example TYPE_2) to its connector types.");
        }
        if (request.dcChargingKw() != null && currents.stream().noneMatch(ConnectorCurrent::supportsDc)) {
            throw ApiException.invalidField("dcChargingKw", "DC_NOT_SUPPORTED",
                    "DC charging power needs a DC connector (for example CCS2).");
        }
        return new VehicleValues(request.manufacturer().trim(), request.model().trim(), clean(request.variant()),
                clean(request.nickname()), request.modelYear(), registration(request.registrationNumber()), connectors,
                request.batteryCapacityKwh(), request.acChargingKw(), request.dcChargingKw(),
                imageKey(userId, request.imageKey()));
    }

    static String registration(String value) {
        String compact = clean(value);
        if (compact == null) {
            return null;
        }
        compact = REGISTRATION_SEPARATORS.matcher(compact).replaceAll("").toUpperCase(Locale.ROOT);
        if (!REGISTRATION.matcher(compact).matches()) {
            throw ApiException.invalidField("registrationNumber", "INVALID_REGISTRATION",
                    "Use 4-20 letters and digits, for example KA01AB1234.");
        }
        return compact;
    }

    static String imageKey(long userId, String value) {
        String key = clean(value);
        if (key == null) {
            return null;
        }
        String prefix = "vehicles/" + userId + "/";
        if (!key.startsWith(prefix) || !IMAGE_FILE.matcher(key.substring(prefix.length())).matches()) {
            throw ApiException.invalidField("imageKey", "INVALID_IMAGE_KEY",
                    "Must be an image stored for this account: vehicles/{yourUserId}/{uuid}.jpg.");
        }
        return key;
    }

    private void requireUniqueRegistration(long userId, String registration, long excludedId) {
        if (registration != null && vehicles.existsByUserIdAndRegistrationNumberAndDeletedAtIsNullAndIdNot(
                userId, registration, excludedId)) {
            throw new ApiException(ErrorCode.VEHICLE_ALREADY_REGISTERED);
        }
    }

    private VehicleResponse saved(Vehicle vehicle) {
        vehicles.saveAndFlush(vehicle);
        entityManager.refresh(vehicle); // created_at / updated_at are set by MySQL
        return VehicleResponse.of(vehicle);
    }

    private Vehicle load(long userId, long vehicleId) {
        return vehicles.findByIdAndUserIdAndDeletedAtIsNull(vehicleId, userId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
