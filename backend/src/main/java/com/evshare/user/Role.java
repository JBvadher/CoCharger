package com.evshare.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Reference row in {@code roles} (seeded by V10, read-only for the application). */
@Entity
@Table(name = "roles")
public class Role {

    @Id
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32, insertable = false, updatable = false)
    private RoleCode code;

    protected Role() {
    }

    public Long getId() {
        return id;
    }

    public RoleCode getCode() {
        return code;
    }
}
