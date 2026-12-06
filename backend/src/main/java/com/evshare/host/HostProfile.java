package com.evshare.host;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;

/**
 * A host and its onboarding state ({@code host_profiles}). The payout account number is held
 * only as AES-256-GCM ciphertext ({@link #payoutAccountNumberEnc}) and is never returned by
 * the API; responses show {@code payoutAccountLast4} only. State changes go through the
 * methods below so the rules of {@link HostStatus} stay in one place.
 */
@Entity
@Table(name = "host_profiles")
class HostProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "host_type", nullable = false, length = 16)
    private HostType hostType;

    @Column(name = "display_name", nullable = false, length = 60)
    private String displayName;

    @Column(length = 1000)
    private String bio;

    @Column(name = "legal_name", length = 150)
    private String legalName;

    @Column(length = 15)
    private String gstin;

    @Column(name = "address_id")
    private Long addressId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private HostStatus status;

    @Column(name = "payout_account_holder", length = 100)
    private String payoutAccountHolder;

    @Column(name = "payout_bank_name", length = 100)
    private String payoutBankName;

    @Column(name = "payout_account_number_enc", length = 512)
    private byte[] payoutAccountNumberEnc;

    @Column(name = "payout_account_last4", length = 4)
    private String payoutAccountLast4;

    @Column(name = "payout_bank_routing_code", length = 20)
    private String payoutIfsc;

    @Column(name = "terms_accepted_at")
    private Instant termsAcceptedAt;

    @Column(name = "agreement_version", length = 32)
    private String agreementVersion;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "reviewed_by_user_id")
    private Long reviewedByUserId;

    @Column(name = "rejection_reason", length = 1000)
    private String rejectionReason;

    /** First time the host was VERIFIED. */
    @Column(name = "activated_at")
    private Instant activatedAt;

    @Column(name = "suspended_at")
    private Instant suspendedAt;

    @Column(name = "suspension_reason", length = 1000)
    private String suspensionReason;

    @Column(name = "created_at", insertable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private Instant updatedAt;

    @Version
    @Column(nullable = false)
    private long version;

    protected HostProfile() {
    }

    HostProfile(long userId, HostType hostType, String displayName, String bio) {
        this.userId = userId;
        this.hostType = hostType;
        this.displayName = displayName;
        this.bio = bio;
        this.status = HostStatus.DRAFT;
    }

    // ------------------------------------------------------------ host edits

    void updateProfile(HostType hostType, String displayName, String bio) {
        if (hostType == HostType.INDIVIDUAL) {
            this.legalName = null;
            this.gstin = null;
        }
        this.hostType = hostType;
        updateDisplay(displayName, bio);
    }

    /** Public-facing name and bio; allowed in every state except during review and suspension. */
    void updateDisplay(String displayName, String bio) {
        this.displayName = displayName;
        this.bio = bio;
    }

    void updateBusinessDetails(String legalName, String gstin, long addressId) {
        this.legalName = legalName;
        this.gstin = gstin;
        this.addressId = addressId;
    }

    void updatePayout(String holder, String bankName, byte[] accountNumberEnc, String last4, String ifsc) {
        this.payoutAccountHolder = holder;
        this.payoutBankName = bankName;
        this.payoutAccountNumberEnc = accountNumberEnc;
        this.payoutAccountLast4 = last4;
        this.payoutIfsc = ifsc;
    }

    void acceptAgreement(String version, Instant now) {
        this.agreementVersion = version;
        this.termsAcceptedAt = now;
    }

    // ------------------------------------------------------------ workflow

    void submit(Instant now) {
        this.status = HostStatus.SUBMITTED;
        this.submittedAt = now;
        this.rejectionReason = null;
        this.reviewedAt = null;
        this.reviewedByUserId = null;
    }

    void startReview(long adminId, Instant now) {
        this.status = HostStatus.UNDER_REVIEW;
        this.reviewedByUserId = adminId;
        this.reviewedAt = now;
    }

    void approve(long adminId, Instant now) {
        this.status = HostStatus.VERIFIED;
        this.reviewedByUserId = adminId;
        this.reviewedAt = now;
        this.rejectionReason = null;
        if (activatedAt == null) {
            activatedAt = now;
        }
    }

    void reject(long adminId, String reason, Instant now) {
        this.status = HostStatus.REJECTED;
        this.reviewedByUserId = adminId;
        this.reviewedAt = now;
        this.rejectionReason = reason;
    }

    void suspend(String reason, Instant now) {
        this.status = HostStatus.SUSPENDED;
        this.suspendedAt = now;
        this.suspensionReason = reason;
    }

    /** Back to VERIFIED when the host had been verified before, otherwise to DRAFT. */
    void reinstate() {
        this.status = activatedAt != null ? HostStatus.VERIFIED : HostStatus.DRAFT;
        this.suspendedAt = null;
        this.suspensionReason = null;
    }

    // ------------------------------------------------------------ read

    boolean hasPayoutDetails() {
        return payoutAccountNumberEnc != null && payoutAccountHolder != null && payoutBankName != null
                && payoutIfsc != null;
    }

    Long getId() {
        return id;
    }

    Long getUserId() {
        return userId;
    }

    HostType getHostType() {
        return hostType;
    }

    String getDisplayName() {
        return displayName;
    }

    String getBio() {
        return bio;
    }

    String getLegalName() {
        return legalName;
    }

    String getGstin() {
        return gstin;
    }

    Long getAddressId() {
        return addressId;
    }

    HostStatus getStatus() {
        return status;
    }

    String getPayoutAccountHolder() {
        return payoutAccountHolder;
    }

    String getPayoutBankName() {
        return payoutBankName;
    }

    String getPayoutAccountLast4() {
        return payoutAccountLast4;
    }

    String getPayoutIfsc() {
        return payoutIfsc;
    }

    Instant getTermsAcceptedAt() {
        return termsAcceptedAt;
    }

    String getAgreementVersion() {
        return agreementVersion;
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

    Instant getActivatedAt() {
        return activatedAt;
    }

    Instant getSuspendedAt() {
        return suspendedAt;
    }

    String getSuspensionReason() {
        return suspensionReason;
    }

    Instant getCreatedAt() {
        return createdAt;
    }

    Instant getUpdatedAt() {
        return updatedAt;
    }
}
