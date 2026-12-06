package com.evshare.user;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.Objects;

/** Grant of a role to a user ({@code user_roles}). */
@Entity
@Table(name = "user_roles")
class UserRole {

    @EmbeddedId
    private Key id;

    @Column(name = "granted_by_user_id")
    private Long grantedByUserId;

    protected UserRole() {
    }

    UserRole(long userId, long roleId, Long grantedByUserId) {
        this.id = new Key(userId, roleId);
        this.grantedByUserId = grantedByUserId;
    }

    @Embeddable
    static class Key implements Serializable {

        @Column(name = "user_id", nullable = false)
        private Long userId;

        @Column(name = "role_id", nullable = false)
        private Long roleId;

        protected Key() {
        }

        Key(Long userId, Long roleId) {
            this.userId = userId;
            this.roleId = roleId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(userId, k.userId) && Objects.equals(roleId, k.roleId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, roleId);
        }
    }
}
