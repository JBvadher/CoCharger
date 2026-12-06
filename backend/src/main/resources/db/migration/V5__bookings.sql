-- EVShare initial schema, part 5: bookings, payment holds, status history and price breakdown.

CREATE TABLE bookings (
    id                              BIGINT        NOT NULL AUTO_INCREMENT,
    reference                       CHAR(10)      NOT NULL COMMENT 'EVS- + 6 chars, unambiguous alphabet (BR-BOOK-09)',
    charger_id                      BIGINT        NOT NULL,
    driver_user_id                  BIGINT        NOT NULL,
    vehicle_id                      BIGINT        NOT NULL,
    connector_type                  VARCHAR(32)   NOT NULL COMMENT 'Connector matched at booking time',
    vehicle_label                   VARCHAR(140)  NOT NULL COMMENT 'Snapshot: make model (nickname)',
    vehicle_registration            VARCHAR(20)   NULL     COMMENT 'Snapshot; private (BR-PRIV-04)',
    start_at                        DATETIME(6)   NOT NULL COMMENT 'UTC',
    end_at                          DATETIME(6)   NOT NULL COMMENT 'UTC, exclusive',
    status                          VARCHAR(32)   NOT NULL DEFAULT 'PENDING_PAYMENT',
    currency                        CHAR(3)       NOT NULL,
    total_amount                    DECIMAL(12,2) NOT NULL COMMENT 'Backend-calculated amount the driver pays = sum of booking_price_items',
    charger_pricing_id              BIGINT        NOT NULL COMMENT 'Price snapshot (immutable row)',
    commission_rule_id              BIGINT        NOT NULL COMMENT 'Commission snapshot (immutable row)',
    cancel_full_refund_min_hours    SMALLINT      NOT NULL COMMENT 'Policy snapshot (BR-CANC-01)',
    cancel_partial_refund_min_hours SMALLINT      NOT NULL,
    cancel_partial_refund_percent   DECIMAL(5,2)  NOT NULL,
    idempotency_key                 VARCHAR(64)   NOT NULL COMMENT 'Client Idempotency-Key header (E35)',
    checked_in_at                   DATETIME(6)   NULL,
    completed_at                    DATETIME(6)   NULL,
    cancelled_at                    DATETIME(6)   NULL,
    cancelled_by_user_id            BIGINT        NULL,
    cancellation_reason             VARCHAR(1000) NULL,
    version                         BIGINT        NOT NULL DEFAULT 0,
    created_at                      DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at                      DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_bookings PRIMARY KEY (id),
    CONSTRAINT uk_bookings_reference UNIQUE (reference),
    CONSTRAINT uk_bookings_idempotency UNIQUE (driver_user_id, idempotency_key),
    CONSTRAINT uk_bookings_id_charger UNIQUE (id, charger_id) COMMENT 'Target of composite FKs that must agree on the charger',
    CONSTRAINT fk_bookings_charger FOREIGN KEY (charger_id) REFERENCES chargers (id) ON DELETE RESTRICT,
    CONSTRAINT fk_bookings_driver FOREIGN KEY (driver_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_bookings_vehicle FOREIGN KEY (vehicle_id) REFERENCES vehicles (id) ON DELETE RESTRICT,
    CONSTRAINT fk_bookings_connector FOREIGN KEY (connector_type) REFERENCES connector_types (code) ON DELETE RESTRICT,
    CONSTRAINT fk_bookings_pricing FOREIGN KEY (charger_pricing_id) REFERENCES charger_pricing (id) ON DELETE RESTRICT,
    CONSTRAINT fk_bookings_commission FOREIGN KEY (commission_rule_id) REFERENCES commission_rules (id) ON DELETE RESTRICT,
    CONSTRAINT fk_bookings_cancelled_by FOREIGN KEY (cancelled_by_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT ck_bookings_reference CHECK (reference REGEXP '^EVS-[A-HJ-NP-Z2-9]{6}$'),
    CONSTRAINT ck_bookings_status CHECK (status IN ('PENDING_PAYMENT', 'CONFIRMED', 'IN_PROGRESS', 'COMPLETED', 'NO_SHOW',
                                                    'EXPIRED', 'CANCELLED_BY_DRIVER', 'CANCELLED_BY_HOST', 'CANCELLED_BY_ADMIN')),
    CONSTRAINT ck_bookings_range CHECK (end_at > start_at),
    CONSTRAINT ck_bookings_slot_alignment CHECK (
        MINUTE(start_at) % 30 = 0 AND SECOND(start_at) = 0 AND MICROSECOND(start_at) = 0
        AND MINUTE(end_at) % 30 = 0 AND SECOND(end_at) = 0 AND MICROSECOND(end_at) = 0),
    CONSTRAINT ck_bookings_currency CHECK (currency REGEXP '^[A-Z]{3}$'),
    CONSTRAINT ck_bookings_total CHECK (total_amount > 0),
    CONSTRAINT ck_bookings_policy CHECK (
        cancel_full_refund_min_hours >= cancel_partial_refund_min_hours AND cancel_partial_refund_min_hours >= 0
        AND cancel_partial_refund_percent BETWEEN 0 AND 100),
    CONSTRAINT ck_bookings_cancelled CHECK ((status IN ('CANCELLED_BY_DRIVER', 'CANCELLED_BY_HOST', 'CANCELLED_BY_ADMIN')) = (cancelled_at IS NOT NULL)),
    CONSTRAINT ck_bookings_completed CHECK (status <> 'COMPLETED' OR completed_at IS NOT NULL),
    INDEX ix_bookings_overlap (charger_id, status, start_at, end_at),
    INDEX ix_bookings_driver (driver_user_id, start_at),
    INDEX ix_bookings_status_start (status, start_at),
    INDEX ix_bookings_status_end (status, end_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- The 10-minute payment hold of a PENDING_PAYMENT booking (BR-BOOK-06). A booking in
-- PENDING_PAYMENT blocks its slot only while its hold is unreleased and unexpired, so
-- correctness never depends on the expiry job (docs/architecture.md §7.3).
CREATE TABLE booking_holds (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    booking_id     BIGINT      NOT NULL,
    expires_at     DATETIME(6) NOT NULL,
    released_at    DATETIME(6) NULL,
    release_reason VARCHAR(16) NULL,
    created_at     DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at     DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_booking_holds PRIMARY KEY (id),
    CONSTRAINT uk_booking_holds_booking UNIQUE (booking_id),
    CONSTRAINT fk_booking_holds_booking FOREIGN KEY (booking_id) REFERENCES bookings (id) ON DELETE RESTRICT,
    CONSTRAINT ck_booking_holds_release CHECK ((released_at IS NULL) = (release_reason IS NULL)),
    CONSTRAINT ck_booking_holds_reason CHECK (release_reason IS NULL OR release_reason IN ('CONFIRMED', 'EXPIRED', 'CANCELLED')),
    INDEX ix_booking_holds_expiry (released_at, expires_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Append-only transition log (BR-BOOK-10). No updated_at: rows are never changed.
CREATE TABLE booking_status_history (
    id                 BIGINT        NOT NULL AUTO_INCREMENT,
    booking_id         BIGINT        NOT NULL,
    from_status        VARCHAR(32)   NULL COMMENT 'NULL for the creation entry',
    to_status          VARCHAR(32)   NOT NULL,
    actor_type         VARCHAR(16)   NOT NULL,
    changed_by_user_id BIGINT        NULL COMMENT 'NULL when actor_type = SYSTEM',
    reason             VARCHAR(1000) NULL,
    created_at         DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_booking_status_history PRIMARY KEY (id),
    CONSTRAINT fk_booking_status_history_booking FOREIGN KEY (booking_id) REFERENCES bookings (id) ON DELETE RESTRICT,
    CONSTRAINT fk_booking_status_history_user FOREIGN KEY (changed_by_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT ck_booking_status_history_actor CHECK (actor_type IN ('DRIVER', 'HOST', 'ADMIN', 'SYSTEM')),
    CONSTRAINT ck_booking_status_history_change CHECK (from_status IS NULL OR from_status <> to_status),
    INDEX ix_booking_status_history_booking (booking_id, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Driver-facing price breakdown lines; their sum equals bookings.total_amount (BR-PAY-02).
CREATE TABLE booking_price_items (
    id          BIGINT        NOT NULL AUTO_INCREMENT,
    booking_id  BIGINT        NOT NULL,
    item_type   VARCHAR(32)   NOT NULL,
    description VARCHAR(200)  NOT NULL,
    quantity    DECIMAL(10,2) NOT NULL COMMENT 'Hours for TIME_CHARGE, 1 otherwise',
    unit_amount DECIMAL(12,2) NOT NULL,
    amount      DECIMAL(12,2) NOT NULL COMMENT 'Rounded HALF_UP to 2 dp',
    sort_order  INT           NOT NULL DEFAULT 0,
    created_at  DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at  DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_booking_price_items PRIMARY KEY (id),
    CONSTRAINT uk_booking_price_items_type UNIQUE (booking_id, item_type),
    CONSTRAINT fk_booking_price_items_booking FOREIGN KEY (booking_id) REFERENCES bookings (id) ON DELETE RESTRICT,
    CONSTRAINT ck_booking_price_items_type CHECK (item_type IN ('TIME_CHARGE', 'MINIMUM_PRICE_ADJUSTMENT')),
    CONSTRAINT ck_booking_price_items_amounts CHECK (quantity > 0 AND unit_amount >= 0 AND amount >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
