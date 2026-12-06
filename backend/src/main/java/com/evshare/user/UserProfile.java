package com.evshare.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * The {@code user_profiles} row created at registration. Only the name is written here; the
 * rest of the profile (phone, avatar, locale) belongs to the profile module (later phase).
 */
@Entity
@Table(name = "user_profiles")
class UserProfile {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "full_name", nullable = false, length = 100)
    private String fullName;

    protected UserProfile() {
    }

    UserProfile(Long userId, String fullName) {
        this.userId = userId;
        this.fullName = fullName;
    }
}
