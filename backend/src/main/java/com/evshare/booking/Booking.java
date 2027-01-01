package com.evshare.booking;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * A reservation of a charger for {@code [startAt, endAt)}. Price, commission rule and cancellation
 * policy are snapshots taken at creation (BR-BOOK-08). The status changes only through
 * {@link BookingLifecycle}.
 */
@Entity
@Table(name = "bookings")
class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 10, updatable = false)
    private String reference;

    @Column(name = "charger_id", nullable = false, updatable = false)
    private Long chargerId;

    @Column(name = "driver_user_id", nullable = false, updatable = false)
    private Long driverUserId;

    @Column(name = "vehicle_id", nullable = false, updatable = false)
    private Long vehicleId;

    @Column(name = "connector_type", nullable = false, length = 32, updatable = false)
    private String connectorType;

    @Column(name = "vehicle_label", nullable = false, length = 140, updatable = false)
    private String vehicleLabel;

    @Column(name = "vehicle_registration", length = 20, updatable = false)
    private String vehicleRegistration;

    @Column(name = "start_at", nullable = false, updatable = false)
    private Instant startAt;

    @Column(name = "end_at", nullable = false, updatable = false)
    private Instant endAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private BookingStatus status = BookingStatus.PENDING_PAYMENT;

    @Column(nullable = false, length = 3, updatable = false)
    private String currency;

    @Column(name = "total_amount", nullable = false, precision = 12, scale = 2, updatable = false)
    private BigDecimal totalAmount;

    @Column(name = "charger_pricing_id", nullable = false, updatable = false)
    private Long chargerPricingId;

    @Column(name = "commission_rule_id", nullable = false, updatable = false)
    private Long commissionRuleId;

    @Column(name = "cancel_full_refund_min_hours", nullable = false, updatable = false)
    private short fullRefundMinHours;

    @Column(name = "cancel_partial_refund_min_hours", nullable = false, updatable = false)
    private short partialRefundMinHours;

    @Column(name = "cancel_partial_refund_percent", nullable = false, precision = 5, scale = 2, updatable = false)
    private BigDecimal partialRefundPercent;

    @Column(name = "idempotency_key", nullable = false, length = 64, updatable = false)
    private String idempotencyKey;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancelled_by_user_id")
    private Long cancelledByUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "cancelled_by_role", length = 16)
    private BookingActor cancelledByRole;

    @Column(name = "cancellation_reason", length = 1000)
    private String cancellationReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    @Column(nullable = false)
    private long version;

    protected Booking() {
    }

    Booking(String reference, long driverUserId, String idempotencyKey, BookingOffer offer, long commissionRuleId,
            Instant now) {
        this.reference = reference;
        this.driverUserId = driverUserId;
        this.idempotencyKey = idempotencyKey;
        this.chargerId = offer.charger().id();
        this.vehicleId = offer.vehicle().id();
        this.connectorType = offer.connectorType();
        String label = offer.vehicle().label();
        this.vehicleLabel = label.length() > 140 ? label.substring(0, 140) : label;
        this.vehicleRegistration = offer.vehicle().registrationNumber();
        this.startAt = offer.startAt();
        this.endAt = offer.endAt();
        this.currency = offer.charger().currency();
        this.totalAmount = offer.price().total();
        this.chargerPricingId = offer.charger().pricingId();
        this.commissionRuleId = commissionRuleId;
        this.fullRefundMinHours = (short) offer.policy().fullRefundMinHours();
        this.partialRefundMinHours = (short) offer.policy().partialRefundMinHours();
        this.partialRefundPercent = offer.policy().partialRefundPercent();
        this.createdAt = now;
    }

    void setStatus(BookingStatus status) {
        this.status = status;
    }

    void markCompleted(Instant now) {
        this.completedAt = now;
    }

    void markCancelled(BookingActor role, long userId, String reason, Instant now) {
        this.cancelledAt = now;
        this.cancelledByRole = role;
        this.cancelledByUserId = userId;
        this.cancellationReason = reason;
    }

    CancellationPolicy policy() {
        return new CancellationPolicy(fullRefundMinHours, partialRefundMinHours, partialRefundPercent);
    }

    Long getId() {
        return id;
    }

    String getReference() {
        return reference;
    }

    Long getChargerId() {
        return chargerId;
    }

    Long getDriverUserId() {
        return driverUserId;
    }

    Long getVehicleId() {
        return vehicleId;
    }

    String getConnectorType() {
        return connectorType;
    }

    String getVehicleLabel() {
        return vehicleLabel;
    }

    String getVehicleRegistration() {
        return vehicleRegistration;
    }

    Instant getStartAt() {
        return startAt;
    }

    Instant getEndAt() {
        return endAt;
    }

    BookingStatus getStatus() {
        return status;
    }

    String getCurrency() {
        return currency;
    }

    BigDecimal getTotalAmount() {
        return totalAmount;
    }

    Instant getCancelledAt() {
        return cancelledAt;
    }

    BookingActor getCancelledByRole() {
        return cancelledByRole;
    }

    String getCancellationReason() {
        return cancellationReason;
    }

    Instant getCreatedAt() {
        return createdAt;
    }
}
