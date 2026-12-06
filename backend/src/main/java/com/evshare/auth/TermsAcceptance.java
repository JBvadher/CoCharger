package com.evshare.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Record that a user accepted a version of the Terms or Privacy Policy ({@code terms_acceptances}). */
@Entity
@Table(name = "terms_acceptances")
class TermsAcceptance {

    static final String TERMS_OF_SERVICE = "TERMS_OF_SERVICE";
    static final String PRIVACY_POLICY = "PRIVACY_POLICY";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "document_type", nullable = false, length = 32)
    private String documentType;

    @Column(name = "document_version", nullable = false, length = 32)
    private String documentVersion;

    @Column(name = "accepted_at", nullable = false)
    private Instant acceptedAt;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    protected TermsAcceptance() {
    }

    TermsAcceptance(long userId, String documentType, String documentVersion, Instant acceptedAt, String ipAddress) {
        this.userId = userId;
        this.documentType = documentType;
        this.documentVersion = documentVersion;
        this.acceptedAt = acceptedAt;
        this.ipAddress = ipAddress;
    }
}
