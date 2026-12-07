package com.evshare.charger;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;

/**
 * A charger listing ({@code chargers}). The exact address and coordinates live in the
 * CHARGER_SITE address ({@link #addressId}, private); this row keeps only the obfuscated public
 * coordinates (BR-PRIV-02). Status changes go through the methods below; {@code published} is
 * kept equal to {@code status == PUBLISHED} (database check {@code ck_chargers_published}).
 */
@Entity
@Table(name = "chargers")
class Charger {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "host_profile_id", nullable = false, updatable = false)
    private Long hostProfileId;

    @Column(name = "address_id")
    private Long addressId;

    @Column(name = "title", nullable = false, length = 100)
    private String name;

    @Column(length = 2000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "property_type", length = 32)
    private PropertyType propertyType;

    @Enumerated(EnumType.STRING)
    @Column(name = "charger_type", length = 8)
    private ChargerType chargerType;

    @Column(name = "power_kw", precision = 5, scale = 1)
    private BigDecimal powerKw;

    @Column(length = 80)
    private String manufacturer;

    @Column(length = 80)
    private String model;

    @Column(name = "connector_count", nullable = false)
    private int connectorCount = 1;

    @Column(name = "tethered_cable", nullable = false)
    private boolean tetheredCable;

    @Enumerated(EnumType.STRING)
    @Column(name = "parking_type", length = 32)
    private ParkingType parkingType;

    @Column(name = "parking_details", length = 500)
    private String parkingDetails;

    @Column(name = "access_instructions", length = 1000)
    private String accessInstructions;

    @Column(name = "house_rules", length = 1000)
    private String houseRules;

    @Column(name = "public_latitude", precision = 9, scale = 6)
    private BigDecimal publicLatitude;

    @Column(name = "public_longitude", precision = 9, scale = 6)
    private BigDecimal publicLongitude;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ChargerStatus status = ChargerStatus.DRAFT;

    @Column(nullable = false)
    private boolean published;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "reviewed_by_user_id")
    private Long reviewedByUserId;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "rejection_reason", length = 1000)
    private String rejectionReason;

    @Column(name = "suspension_reason", length = 1000)
    private String suspensionReason;

    @Column(name = "archived_at")
    private Instant archivedAt;

    /** IANA zone in which the weekly windows and whole-day blocks are interpreted (FR-AVL-03). */
    @Column(name = "time_zone", nullable = false, length = 64)
    private String timeZone = "Asia/Kolkata";

    @Column(name = "min_booking_minutes")
    private Integer minBookingMinutes;

    @Column(name = "max_booking_minutes")
    private Integer maxBookingMinutes;

    @Column(name = "advance_booking_days")
    private Integer advanceBookingDays;

    @Column(name = "min_notice_minutes")
    private Integer minNoticeMinutes;

    @Column(name = "closed_from")
    private Instant closedFrom;

    @Column(name = "closed_until")
    private Instant closedUntil;

    @Column(name = "closure_reason", length = 255)
    private String closureReason;

    @ElementCollection
    @CollectionTable(name = "charger_connectors", joinColumns = @JoinColumn(name = "charger_id"))
    @Column(name = "connector_type", length = 32)
    private Set<String> connectorTypes = new HashSet<>();

    @ElementCollection
    @CollectionTable(name = "charger_amenities", joinColumns = @JoinColumn(name = "charger_id"))
    @Column(name = "amenity_id")
    private Set<Long> amenityIds = new HashSet<>();

    @Column(name = "created_at", insertable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private Instant updatedAt;

    @Version
    @Column(nullable = false)
    private long version;

    protected Charger() {
    }

    Charger(long hostProfileId) {
        this.hostProfileId = hostProfileId;
    }

    // ------------------------------------------------------------ listing details

    void apply(ListingValues v) {
        this.name = v.name();
        this.description = v.description();
        this.propertyType = v.propertyType();
        this.chargerType = v.chargerType();
        this.powerKw = v.powerKw();
        this.manufacturer = v.manufacturer();
        this.model = v.model();
        this.connectorCount = v.numberOfConnectors() == null ? 1 : v.numberOfConnectors();
        this.tetheredCable = v.tetheredCable();
        this.parkingType = v.parkingType();
        this.parkingDetails = v.parkingDetails();
        this.accessInstructions = v.accessInstructions();
        this.houseRules = v.houseRules();
        this.connectorTypes.retainAll(v.connectorTypes());
        this.connectorTypes.addAll(v.connectorTypes());
        this.amenityIds.retainAll(v.amenityIds());
        this.amenityIds.addAll(v.amenityIds());
    }

    void setLocation(Long addressId, BigDecimal publicLatitude, BigDecimal publicLongitude) {
        this.addressId = addressId;
        this.publicLatitude = publicLatitude;
        this.publicLongitude = publicLongitude;
    }

    // ------------------------------------------------------------ workflow

    void submit(Instant now) {
        this.status = ChargerStatus.SUBMITTED;
        this.published = false;
        this.submittedAt = now;
        this.rejectionReason = null;
    }

    void startReview(long adminId, Instant now) {
        this.status = ChargerStatus.UNDER_REVIEW;
        this.reviewedByUserId = adminId;
        this.reviewedAt = now;
    }

    void approve(long adminId, Instant now) {
        this.status = ChargerStatus.APPROVED;
        this.reviewedByUserId = adminId;
        this.reviewedAt = now;
        this.rejectionReason = null;
    }

    void reject(long adminId, String reason, Instant now) {
        this.status = ChargerStatus.REJECTED;
        this.reviewedByUserId = adminId;
        this.reviewedAt = now;
        this.rejectionReason = reason;
    }

    void publish() {
        this.status = ChargerStatus.PUBLISHED;
        this.published = true;
    }

    void pause() {
        this.status = ChargerStatus.PAUSED;
        this.published = false;
    }

    void suspend(long adminId, String reason, Instant now) {
        this.status = ChargerStatus.SUSPENDED;
        this.published = false;
        this.suspensionReason = reason;
        this.reviewedByUserId = adminId;
        this.reviewedAt = now;
    }

    /** Back to APPROVED; the host publishes again when ready. */
    void reinstate(long adminId, Instant now) {
        this.status = ChargerStatus.APPROVED;
        this.suspensionReason = null;
        this.reviewedByUserId = adminId;
        this.reviewedAt = now;
    }

    void archive(Instant now) {
        this.status = ChargerStatus.ARCHIVED;
        this.published = false;
        this.archivedAt = now;
    }

    // ------------------------------------------------------------ availability

    void setTimeZone(String timeZone) {
        this.timeZone = timeZone;
    }

    /** Per-listing booking rules; {@code null} keeps the platform default. */
    void setBookingRules(Integer minBookingMinutes, Integer maxBookingMinutes, Integer advanceBookingDays,
                         Integer minNoticeMinutes) {
        this.minBookingMinutes = minBookingMinutes;
        this.maxBookingMinutes = maxBookingMinutes;
        this.advanceBookingDays = advanceBookingDays;
        this.minNoticeMinutes = minNoticeMinutes;
    }

    void close(Instant from, Instant until, String reason) {
        this.closedFrom = from;
        this.closedUntil = until;
        this.closureReason = reason;
    }

    void reopen() {
        close(null, null, null);
    }

    String getTimeZone() {
        return timeZone;
    }

    Integer getMinBookingMinutes() {
        return minBookingMinutes;
    }

    Integer getMaxBookingMinutes() {
        return maxBookingMinutes;
    }

    Integer getAdvanceBookingDays() {
        return advanceBookingDays;
    }

    Integer getMinNoticeMinutes() {
        return minNoticeMinutes;
    }

    Instant getClosedFrom() {
        return closedFrom;
    }

    Instant getClosedUntil() {
        return closedUntil;
    }

    String getClosureReason() {
        return closureReason;
    }

    // ------------------------------------------------------------ read

    Long getId() {
        return id;
    }

    Long getHostProfileId() {
        return hostProfileId;
    }

    Long getAddressId() {
        return addressId;
    }

    String getName() {
        return name;
    }

    String getDescription() {
        return description;
    }

    PropertyType getPropertyType() {
        return propertyType;
    }

    ChargerType getChargerType() {
        return chargerType;
    }

    BigDecimal getPowerKw() {
        return powerKw;
    }

    String getManufacturer() {
        return manufacturer;
    }

    String getModel() {
        return model;
    }

    int getConnectorCount() {
        return connectorCount;
    }

    boolean isTetheredCable() {
        return tetheredCable;
    }

    ParkingType getParkingType() {
        return parkingType;
    }

    String getParkingDetails() {
        return parkingDetails;
    }

    String getAccessInstructions() {
        return accessInstructions;
    }

    String getHouseRules() {
        return houseRules;
    }

    BigDecimal getPublicLatitude() {
        return publicLatitude;
    }

    BigDecimal getPublicLongitude() {
        return publicLongitude;
    }

    ChargerStatus getStatus() {
        return status;
    }

    boolean isPublished() {
        return published;
    }

    Instant getSubmittedAt() {
        return submittedAt;
    }

    Instant getReviewedAt() {
        return reviewedAt;
    }

    String getRejectionReason() {
        return rejectionReason;
    }

    String getSuspensionReason() {
        return suspensionReason;
    }

    Instant getArchivedAt() {
        return archivedAt;
    }

    Set<String> getConnectorTypes() {
        return new TreeSet<>(connectorTypes);
    }

    Set<Long> getAmenityIds() {
        return new TreeSet<>(amenityIds);
    }

    Instant getCreatedAt() {
        return createdAt;
    }

    Instant getUpdatedAt() {
        return updatedAt;
    }
}
