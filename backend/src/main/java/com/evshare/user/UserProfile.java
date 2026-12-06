package com.evshare.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;

/**
 * Personal information of an account ({@code user_profiles}), created at registration and
 * edited through {@link ProfileService} (FR-PROF-01). The phone number and its verification
 * time are private (BR-PRIV-04).
 */
@Entity
@Table(name = "user_profiles")
class UserProfile {

    static final String DEFAULT_LOCALE = "en-IN";

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "full_name", nullable = false, length = 100)
    private String fullName;

    @Column(name = "phone_e164", length = 16)
    private String phoneE164;

    @Column(name = "phone_verified_at")
    private Instant phoneVerifiedAt;

    @Column(length = 100)
    private String city;

    @Column(name = "avatar_storage_key", length = 255)
    private String avatarStorageKey;

    @Column(name = "preferred_locale", nullable = false, length = 10)
    private String preferredLocale;

    @Column(name = "updated_at", nullable = false, insertable = false, updatable = false)
    private Instant updatedAt;

    protected UserProfile() {
    }

    UserProfile(Long userId, String fullName) {
        this.userId = userId;
        this.fullName = fullName;
        this.preferredLocale = DEFAULT_LOCALE;
    }

    void updatePersonalInfo(String fullName, String city, String preferredLocale) {
        this.fullName = fullName;
        this.city = city;
        if (preferredLocale != null) {
            this.preferredLocale = preferredLocale;
        }
    }

    /** A new number is unverified until the (future) phone verification confirms it. */
    void changePhone(String phoneE164) {
        if (!Objects.equals(this.phoneE164, phoneE164)) {
            this.phoneE164 = phoneE164;
            this.phoneVerifiedAt = null;
        }
    }

    void changeAvatar(String storageKey) {
        this.avatarStorageKey = storageKey;
    }

    Long getUserId() {
        return userId;
    }

    String getFullName() {
        return fullName;
    }

    String getPhoneE164() {
        return phoneE164;
    }

    boolean isPhoneVerified() {
        return phoneVerifiedAt != null;
    }

    String getCity() {
        return city;
    }

    String getAvatarStorageKey() {
        return avatarStorageKey;
    }

    String getPreferredLocale() {
        return preferredLocale;
    }

    Instant getUpdatedAt() {
        return updatedAt;
    }
}
