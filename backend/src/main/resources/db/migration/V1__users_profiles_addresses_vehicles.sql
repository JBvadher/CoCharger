-- EVShare initial schema, part 1: identity, roles, profiles, addresses, vehicles.
-- Conventions (docs/database-design.md §2): InnoDB, utf8mb4_0900_ai_ci, BIGINT ids,
-- DATETIME(6) in UTC, DECIMAL money, VARCHAR codes guarded by CHECK constraints.
-- Additive only: no DROP / TRUNCATE / destructive ALTER.

CREATE TABLE roles (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    code        VARCHAR(32)  NOT NULL,
    name        VARCHAR(64)  NOT NULL,
    description VARCHAR(255) NULL,
    created_at  DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at  DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_roles PRIMARY KEY (id),
    CONSTRAINT uk_roles_code UNIQUE (code),
    CONSTRAINT ck_roles_code CHECK (code REGEXP '^[A-Z][A-Z_]*$')
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE users (
    id                 BIGINT       NOT NULL AUTO_INCREMENT,
    email              VARCHAR(254) NOT NULL COMMENT 'Stored trimmed and lowercase (BR-ACC-01); anonymised on deletion',
    password_hash      VARCHAR(100) NULL     COMMENT 'BCrypt hash; NULL after deletion',
    status             VARCHAR(32)  NOT NULL DEFAULT 'PENDING_VERIFICATION',
    email_verified_at  DATETIME(6)  NULL,
    token_version      INT          NOT NULL DEFAULT 0 COMMENT 'Incremented to revoke all access tokens',
    failed_login_count INT          NOT NULL DEFAULT 0,
    login_locked_until DATETIME(6)  NULL,
    last_login_at      DATETIME(6)  NULL,
    deleted_at         DATETIME(6)  NULL     COMMENT 'Soft deletion (status DELETED)',
    version            BIGINT       NOT NULL DEFAULT 0,
    created_at         DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_users PRIMARY KEY (id),
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT ck_users_status CHECK (status IN ('PENDING_VERIFICATION', 'ACTIVE', 'SUSPENDED', 'DELETED')),
    CONSTRAINT ck_users_deleted CHECK ((status = 'DELETED') = (deleted_at IS NOT NULL)),
    CONSTRAINT ck_users_counters CHECK (failed_login_count >= 0 AND token_version >= 0),
    INDEX ix_users_status (status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE user_roles (
    user_id            BIGINT      NOT NULL,
    role_id            BIGINT      NOT NULL,
    granted_by_user_id BIGINT      NULL COMMENT 'NULL = system (registration, onboarding, bootstrap)',
    created_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_user_roles PRIMARY KEY (user_id, role_id),
    CONSTRAINT fk_user_roles_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_user_roles_role FOREIGN KEY (role_id) REFERENCES roles (id) ON DELETE RESTRICT,
    CONSTRAINT fk_user_roles_granted_by FOREIGN KEY (granted_by_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    INDEX ix_user_roles_role (role_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE user_profiles (
    user_id            BIGINT       NOT NULL,
    full_name          VARCHAR(100) NOT NULL,
    phone_e164         VARCHAR(16)  NULL COMMENT 'E.164, e.g. +919876543210; private (BR-PRIV-04)',
    phone_verified_at  DATETIME(6)  NULL,
    avatar_storage_key VARCHAR(255) NULL,
    preferred_locale   VARCHAR(10)  NOT NULL DEFAULT 'en-IN',
    created_at         DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_user_profiles PRIMARY KEY (user_id),
    CONSTRAINT fk_user_profiles_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT ck_user_profiles_phone CHECK (phone_e164 IS NULL OR phone_e164 REGEXP '^\\+[1-9][0-9]{6,14}$')
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE addresses (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    user_id        BIGINT       NOT NULL COMMENT 'Owner of the address',
    address_type   VARCHAR(32)  NOT NULL,
    label          VARCHAR(60)  NULL,
    line1          VARCHAR(200) NOT NULL,
    line2          VARCHAR(200) NULL,
    landmark       VARCHAR(120) NULL,
    locality       VARCHAR(120) NULL COMMENT 'Neighbourhood; public for charger sites (BR-PRIV-02)',
    city           VARCHAR(100) NOT NULL,
    state_region   VARCHAR(100) NULL,
    postal_code    VARCHAR(20)  NOT NULL,
    country_code   CHAR(2)      NOT NULL DEFAULT 'IN' COMMENT 'ISO 3166-1 alpha-2',
    latitude       DECIMAL(9,6) NULL     COMMENT 'Exact coordinates: private (BR-PRIV-01)',
    longitude      DECIMAL(9,6) NULL,
    deleted_at     DATETIME(6)  NULL,
    created_at     DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at     DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_addresses PRIMARY KEY (id),
    CONSTRAINT fk_addresses_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT ck_addresses_type CHECK (address_type IN ('HOME', 'BILLING', 'CHARGER_SITE')),
    CONSTRAINT ck_addresses_country CHECK (country_code REGEXP '^[A-Z]{2}$'),
    CONSTRAINT ck_addresses_coordinates CHECK (
        (latitude IS NULL AND longitude IS NULL)
        OR (latitude BETWEEN -90 AND 90 AND longitude BETWEEN -180 AND 180)),
    INDEX ix_addresses_user (user_id, deleted_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Lookup of plug standards shared by vehicles and chargers (BR-CHG-03).
CREATE TABLE connector_types (
    code         VARCHAR(32) NOT NULL,
    name         VARCHAR(64) NOT NULL,
    current_type VARCHAR(8)  NOT NULL COMMENT 'AC, DC or AC_DC',
    active       BOOLEAN     NOT NULL DEFAULT TRUE,
    sort_order   INT         NOT NULL DEFAULT 0,
    created_at   DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at   DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_connector_types PRIMARY KEY (code),
    CONSTRAINT ck_connector_types_code CHECK (code REGEXP '^[A-Z0-9_]+$'),
    CONSTRAINT ck_connector_types_current CHECK (current_type IN ('AC', 'DC', 'AC_DC'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE vehicles (
    id                  BIGINT       NOT NULL AUTO_INCREMENT,
    user_id             BIGINT       NOT NULL,
    nickname            VARCHAR(60)  NULL,
    make                VARCHAR(60)  NOT NULL,
    model               VARCHAR(60)  NOT NULL,
    model_year          SMALLINT     NULL,
    battery_kwh         DECIMAL(6,2) NULL,
    registration_number VARCHAR(20)  NULL COMMENT 'Private (BR-PRIV-04)',
    is_default          BOOLEAN      NOT NULL DEFAULT FALSE,
    deleted_at          DATETIME(6)  NULL COMMENT 'Soft deletion; bookings keep referencing the row',
    -- 1 for the user's live default vehicle, otherwise NULL: makes "one default per user" a unique key.
    default_marker      TINYINT GENERATED ALWAYS AS (IF(is_default AND deleted_at IS NULL, 1, NULL)) STORED,
    created_at          DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at          DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_vehicles PRIMARY KEY (id),
    CONSTRAINT fk_vehicles_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT uk_vehicles_one_default UNIQUE (user_id, default_marker),
    CONSTRAINT ck_vehicles_year CHECK (model_year IS NULL OR model_year BETWEEN 1990 AND 2100),
    CONSTRAINT ck_vehicles_battery CHECK (battery_kwh IS NULL OR battery_kwh > 0),
    INDEX ix_vehicles_user (user_id, deleted_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE vehicle_connectors (
    vehicle_id     BIGINT      NOT NULL,
    connector_type VARCHAR(32) NOT NULL,
    created_at     DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at     DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_vehicle_connectors PRIMARY KEY (vehicle_id, connector_type),
    CONSTRAINT fk_vehicle_connectors_vehicle FOREIGN KEY (vehicle_id) REFERENCES vehicles (id) ON DELETE CASCADE,
    CONSTRAINT fk_vehicle_connectors_type FOREIGN KEY (connector_type) REFERENCES connector_types (code) ON DELETE RESTRICT,
    INDEX ix_vehicle_connectors_type (connector_type)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
