package com.evshare.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** One login on one device: a refresh-token family ({@code auth_sessions}). */
@Entity
@Table(name = "auth_sessions")
class AuthSession {

    enum RevokeReason { LOGOUT, LOGOUT_ALL, REUSE_DETECTED, PASSWORD_CHANGED, PASSWORD_RESET, ACCOUNT_DEACTIVATED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "last_used_at", nullable = false)
    private Instant lastUsedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "revoke_reason", length = 32)
    private RevokeReason revokeReason;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "user_agent", length = 255)
    private String userAgent;

    protected AuthSession() {
    }

    AuthSession(long userId, Instant now, String ipAddress, String userAgent) {
        this.userId = userId;
        this.lastUsedAt = now;
        this.ipAddress = ipAddress;
        this.userAgent = userAgent == null || userAgent.length() <= 255 ? userAgent : userAgent.substring(0, 255);
    }

    boolean isRevoked() {
        return revokedAt != null;
    }

    void revoke(RevokeReason reason, Instant now) {
        if (revokedAt == null) {
            revokedAt = now;
            revokeReason = reason;
        }
    }

    void touch(Instant now) {
        lastUsedAt = now;
    }

    Long getId() {
        return id;
    }

    Long getUserId() {
        return userId;
    }

    RevokeReason getRevokeReason() {
        return revokeReason;
    }
}
