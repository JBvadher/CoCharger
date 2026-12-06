package com.evshare.vehicle;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;
import java.util.TreeSet;

/**
 * A driver's electric vehicle ({@code vehicles} + {@code vehicle_connectors}). Deletion is soft:
 * bookings keep referencing the row. The generated columns {@code default_marker} and
 * {@code registration_marker} are maintained by MySQL and not mapped.
 */
@Entity
@Table(name = "vehicles")
class Vehicle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(length = 60)
    private String nickname;

    @Column(nullable = false, length = 60)
    private String make;

    @Column(nullable = false, length = 60)
    private String model;

    @Column(length = 60)
    private String variant;

    @Column(name = "model_year")
    private Short modelYear;

    @Column(name = "battery_kwh", precision = 6, scale = 2)
    private BigDecimal batteryKwh;

    @Column(name = "ac_charging_kw", precision = 6, scale = 2)
    private BigDecimal acChargingKw;

    @Column(name = "dc_charging_kw", precision = 6, scale = 2)
    private BigDecimal dcChargingKw;

    @Column(name = "registration_number", length = 20)
    private String registrationNumber;

    @Column(name = "image_key", length = 255)
    private String imageKey;

    @Column(name = "is_default", nullable = false)
    private boolean defaultVehicle;

    @ElementCollection
    @CollectionTable(name = "vehicle_connectors", joinColumns = @JoinColumn(name = "vehicle_id"))
    @Column(name = "connector_type", nullable = false, length = 32)
    private Set<String> connectorTypes = new TreeSet<>();

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false, insertable = false, updatable = false)
    private Instant updatedAt;

    protected Vehicle() {
    }

    Vehicle(long userId) {
        this.userId = userId;
    }

    void apply(VehicleValues values) {
        this.make = values.manufacturer();
        this.model = values.model();
        this.variant = values.variant();
        this.nickname = values.nickname();
        this.modelYear = values.modelYear() == null ? null : values.modelYear().shortValue();
        this.registrationNumber = values.registrationNumber();
        this.batteryKwh = values.batteryCapacityKwh();
        this.acChargingKw = values.acChargingKw();
        this.dcChargingKw = values.dcChargingKw();
        this.imageKey = values.imageKey();
        this.connectorTypes.retainAll(values.connectorTypes());
        this.connectorTypes.addAll(values.connectorTypes());
    }

    void setDefault(boolean value) {
        this.defaultVehicle = value;
    }

    void markDeleted(Instant now) {
        this.deletedAt = now;
        this.defaultVehicle = false;
    }

    Long getId() {
        return id;
    }

    Long getUserId() {
        return userId;
    }

    String getNickname() {
        return nickname;
    }

    String getMake() {
        return make;
    }

    String getModel() {
        return model;
    }

    String getVariant() {
        return variant;
    }

    Integer getModelYear() {
        return modelYear == null ? null : modelYear.intValue();
    }

    BigDecimal getBatteryKwh() {
        return batteryKwh;
    }

    BigDecimal getAcChargingKw() {
        return acChargingKw;
    }

    BigDecimal getDcChargingKw() {
        return dcChargingKw;
    }

    String getRegistrationNumber() {
        return registrationNumber;
    }

    String getImageKey() {
        return imageKey;
    }

    boolean isDefaultVehicle() {
        return defaultVehicle;
    }

    Set<String> getConnectorTypes() {
        return connectorTypes;
    }

    Instant getCreatedAt() {
        return createdAt;
    }

    Instant getUpdatedAt() {
        return updatedAt;
    }
}
