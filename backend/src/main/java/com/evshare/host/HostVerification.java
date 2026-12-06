package com.evshare.host;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * One verification check of a host ({@code host_verifications}): an identity or business
 * document, or the payout bank account. Only the document type and the last 4 characters of
 * its number are stored; the file itself is encrypted in {@code FileStorage} and removed once
 * an admin has decided ({@link #clearDocument()}).
 */
@Entity
@Table(name = "host_verifications")
class HostVerification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "host_profile_id", nullable = false, updatable = false)
    private Long hostProfileId;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_type", nullable = false, updatable = false, length = 32)
    private VerificationType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private VerificationStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", length = 40)
    private DocumentType documentType;

    @Column(name = "document_last4", length = 4)
    private String documentLast4;

    @Column(name = "document_storage_key", length = 255)
    private String documentStorageKey;

    @Column(name = "document_content_type", length = 32)
    private String documentContentType;

    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt;

    @Column(name = "reviewed_by_user_id")
    private Long reviewedByUserId;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "rejection_reason", length = 1000)
    private String rejectionReason;

    protected HostVerification() {
    }

    HostVerification(long hostProfileId, VerificationType type, Instant now) {
        this.hostProfileId = hostProfileId;
        this.type = type;
        this.status = VerificationStatus.PENDING;
        this.submittedAt = now;
    }

    void attachDocument(DocumentType documentType, String last4, String storageKey, String contentType,
                        Instant now) {
        this.documentType = documentType;
        this.documentLast4 = last4;
        this.documentStorageKey = storageKey;
        this.documentContentType = contentType;
        this.submittedAt = now;
    }

    void describeBankAccount(String last4, Instant now) {
        this.documentLast4 = last4;
        this.submittedAt = now;
    }

    void approve(long adminId, Instant now) {
        this.status = VerificationStatus.APPROVED;
        this.reviewedByUserId = adminId;
        this.reviewedAt = now;
    }

    void reject(long adminId, String reason, Instant now) {
        this.status = VerificationStatus.REJECTED;
        this.reviewedByUserId = adminId;
        this.reviewedAt = now;
        this.rejectionReason = reason;
    }

    void clearDocument() {
        this.documentStorageKey = null;
        this.documentContentType = null;
    }

    Long getId() {
        return id;
    }

    Long getHostProfileId() {
        return hostProfileId;
    }

    VerificationType getType() {
        return type;
    }

    VerificationStatus getStatus() {
        return status;
    }

    DocumentType getDocumentType() {
        return documentType;
    }

    String getDocumentLast4() {
        return documentLast4;
    }

    String getDocumentStorageKey() {
        return documentStorageKey;
    }

    String getDocumentContentType() {
        return documentContentType;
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
}
