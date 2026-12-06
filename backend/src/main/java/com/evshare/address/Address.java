package com.evshare.address;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * A postal address owned by one user ({@code addresses}). Exact address and coordinates are
 * private (BR-PRIV-01): they are only returned to the owner and admins. Deletion is soft, so
 * rows referenced by later modules stay intact.
 */
@Entity
@Table(name = "addresses")
class Address {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "address_type", nullable = false, length = 32)
    private AddressType type;

    @Column(length = 60)
    private String label;

    @Column(nullable = false, length = 200)
    private String line1;

    @Column(length = 200)
    private String line2;

    @Column(length = 120)
    private String landmark;

    @Column(length = 120)
    private String locality;

    @Column(nullable = false, length = 100)
    private String city;

    @Column(name = "state_region", length = 100)
    private String stateRegion;

    @Column(name = "postal_code", nullable = false, length = 20)
    private String postalCode;

    @Column(name = "country_code", nullable = false, length = 2)
    private String countryCode;

    @Column(precision = 9, scale = 6)
    private BigDecimal latitude;

    @Column(precision = 9, scale = 6)
    private BigDecimal longitude;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false, insertable = false, updatable = false)
    private Instant updatedAt;

    protected Address() {
    }

    Address(long userId) {
        this.userId = userId;
    }

    void apply(AddressRequest.Normalized values) {
        this.type = values.type();
        this.label = values.label();
        this.line1 = values.line1();
        this.line2 = values.line2();
        this.landmark = values.landmark();
        this.locality = values.locality();
        this.city = values.city();
        this.stateRegion = values.stateRegion();
        this.postalCode = values.postalCode();
        this.countryCode = values.countryCode();
        this.latitude = values.latitude();
        this.longitude = values.longitude();
    }

    void markDeleted(Instant now) {
        this.deletedAt = now;
    }

    Long getId() {
        return id;
    }

    Long getUserId() {
        return userId;
    }

    AddressType getType() {
        return type;
    }

    String getLabel() {
        return label;
    }

    String getLine1() {
        return line1;
    }

    String getLine2() {
        return line2;
    }

    String getLandmark() {
        return landmark;
    }

    String getLocality() {
        return locality;
    }

    String getCity() {
        return city;
    }

    String getStateRegion() {
        return stateRegion;
    }

    String getPostalCode() {
        return postalCode;
    }

    String getCountryCode() {
        return countryCode;
    }

    BigDecimal getLatitude() {
        return latitude;
    }

    BigDecimal getLongitude() {
        return longitude;
    }

    Instant getCreatedAt() {
        return createdAt;
    }

    Instant getUpdatedAt() {
        return updatedAt;
    }
}
