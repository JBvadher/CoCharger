package com.evshare.connector;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

/** Reference data row of {@code connector_types} (seeded by V10, changed only by migrations). */
@Entity
@Immutable
@Table(name = "connector_types")
class ConnectorType {

    @Id
    @Column(length = 32)
    private String code;

    @Column(nullable = false, length = 64)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "current_type", nullable = false, length = 8)
    private ConnectorCurrent currentType;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    protected ConnectorType() {
    }

    String getCode() {
        return code;
    }

    String getName() {
        return name;
    }

    ConnectorCurrent getCurrentType() {
        return currentType;
    }

    boolean isActive() {
        return active;
    }
}
