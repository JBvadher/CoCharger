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
 * Host capability of an account ({@code host_profiles}). Only the fields needed to enable the
 * capability are mapped here; payout details (encrypted, FR-HOST-02/04) are added by the host
 * onboarding module and are never read or returned by this class.
 */
@Entity
@Table(name = "host_profiles")
class HostProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "display_name", nullable = false, length = 60)
    private String displayName;

    @Column(length = 1000)
    private String bio;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private HostStatus status;

    @Column(name = "terms_accepted_at")
    private Instant termsAcceptedAt;

    @Column(name = "activated_at")
    private Instant activatedAt;

    @Version
    @Column(nullable = false)
    private long version;

    protected HostProfile() {
    }

    HostProfile(long userId, String displayName, String bio) {
        this.userId = userId;
        this.displayName = displayName;
        this.bio = bio;
        this.status = HostStatus.ONBOARDING;
    }

    /** ONBOARDING → ACTIVE with the host terms accepted now (ck_host_profiles_active). */
    void activate(String displayName, String bio, Instant now) {
        this.displayName = displayName;
        this.bio = bio;
        this.termsAcceptedAt = now;
        this.activatedAt = now;
        this.status = HostStatus.ACTIVE;
    }

    Long getUserId() {
        return userId;
    }

    String getDisplayName() {
        return displayName;
    }

    String getBio() {
        return bio;
    }

    HostStatus getStatus() {
        return status;
    }

    Instant getActivatedAt() {
        return activatedAt;
    }
}
