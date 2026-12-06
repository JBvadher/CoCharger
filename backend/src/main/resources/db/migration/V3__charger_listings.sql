-- EVShare initial schema, part 3: charger listings, connectors, images, amenities,
-- pricing, weekly availability rules and blocked periods.

CREATE TABLE amenities (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    code       VARCHAR(40) NOT NULL,
    name       VARCHAR(80) NOT NULL,
    active     BOOLEAN     NOT NULL DEFAULT TRUE COMMENT 'Retired amenities are deactivated, never deleted',
    sort_order INT         NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_amenities PRIMARY KEY (id),
    CONSTRAINT uk_amenities_code UNIQUE (code),
    CONSTRAINT ck_amenities_code CHECK (code REGEXP '^[A-Z0-9_]+$')
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- A charger listing. Exact location lives in addresses (private); only the
-- obfuscated public coordinates are stored here (BR-PRIV-02).
CREATE TABLE chargers (
    id                   BIGINT        NOT NULL AUTO_INCREMENT,
    host_profile_id      BIGINT        NOT NULL,
    address_id           BIGINT        NOT NULL,
    title                VARCHAR(100)  NOT NULL,
    description          VARCHAR(2000) NULL,
    charger_type         VARCHAR(8)    NOT NULL COMMENT 'AC or DC',
    power_kw             DECIMAL(5,1)  NOT NULL,
    tethered_cable       BOOLEAN       NOT NULL DEFAULT FALSE,
    parking_type         VARCHAR(32)   NOT NULL,
    access_instructions  VARCHAR(1000) NULL COMMENT 'Private until booking confirmation (BR-PRIV-01)',
    house_rules          VARCHAR(1000) NULL,
    time_zone            VARCHAR(64)   NOT NULL DEFAULT 'Asia/Kolkata' COMMENT 'IANA zone for availability rules',
    public_latitude      DECIMAL(9,6)  NOT NULL COMMENT 'Obfuscated 200-500 m, fixed per charger',
    public_longitude     DECIMAL(9,6)  NOT NULL,
    status               VARCHAR(32)   NOT NULL DEFAULT 'DRAFT',
    published            BOOLEAN       NOT NULL DEFAULT FALSE COMMENT 'Host pause flag; only meaningful when APPROVED',
    submitted_at         DATETIME(6)   NULL,
    reviewed_by_user_id  BIGINT        NULL COMMENT 'Admin who approved/rejected/suspended last',
    reviewed_at          DATETIME(6)   NULL,
    rejection_reason     VARCHAR(1000) NULL,
    average_rating       DECIMAL(3,2)  NULL COMMENT 'Cache of visible reviews, maintained by the review module',
    review_count         INT           NOT NULL DEFAULT 0,
    deleted_at           DATETIME(6)   NULL COMMENT 'Soft deletion (status DELETED)',
    version              BIGINT        NOT NULL DEFAULT 0,
    created_at           DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at           DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_chargers PRIMARY KEY (id),
    CONSTRAINT fk_chargers_host FOREIGN KEY (host_profile_id) REFERENCES host_profiles (id) ON DELETE RESTRICT,
    CONSTRAINT fk_chargers_address FOREIGN KEY (address_id) REFERENCES addresses (id) ON DELETE RESTRICT,
    CONSTRAINT fk_chargers_reviewer FOREIGN KEY (reviewed_by_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT ck_chargers_type CHECK (charger_type IN ('AC', 'DC')),
    CONSTRAINT ck_chargers_power CHECK (power_kw BETWEEN 0.1 AND 350.0),
    CONSTRAINT ck_chargers_parking CHECK (parking_type IN ('DRIVEWAY', 'GARAGE', 'STREET', 'CAR_PARK')),
    CONSTRAINT ck_chargers_status CHECK (status IN ('DRAFT', 'PENDING_APPROVAL', 'APPROVED', 'REJECTED', 'SUSPENDED', 'DELETED')),
    CONSTRAINT ck_chargers_published CHECK (published = FALSE OR status = 'APPROVED'),
    CONSTRAINT ck_chargers_deleted CHECK ((status = 'DELETED') = (deleted_at IS NOT NULL)),
    CONSTRAINT ck_chargers_rejected CHECK (status <> 'REJECTED' OR rejection_reason IS NOT NULL),
    CONSTRAINT ck_chargers_coordinates CHECK (public_latitude BETWEEN -90 AND 90 AND public_longitude BETWEEN -180 AND 180),
    CONSTRAINT ck_chargers_rating CHECK ((average_rating IS NULL OR average_rating BETWEEN 1 AND 5) AND review_count >= 0),
    INDEX ix_chargers_discovery (status, published, public_latitude, public_longitude),
    INDEX ix_chargers_host (host_profile_id, status),
    INDEX ix_chargers_address (address_id),
    INDEX ix_chargers_review_queue (status, submitted_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE charger_connectors (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    charger_id     BIGINT       NOT NULL,
    connector_type VARCHAR(32)  NOT NULL,
    max_power_kw   DECIMAL(5,1) NULL COMMENT 'NULL = charger power_kw',
    created_at     DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at     DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_charger_connectors PRIMARY KEY (id),
    CONSTRAINT uk_charger_connectors UNIQUE (charger_id, connector_type),
    CONSTRAINT fk_charger_connectors_charger FOREIGN KEY (charger_id) REFERENCES chargers (id) ON DELETE CASCADE,
    CONSTRAINT fk_charger_connectors_type FOREIGN KEY (connector_type) REFERENCES connector_types (code) ON DELETE RESTRICT,
    CONSTRAINT ck_charger_connectors_power CHECK (max_power_kw IS NULL OR max_power_kw BETWEEN 0.1 AND 350.0),
    INDEX ix_charger_connectors_type (connector_type, charger_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE charger_images (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    charger_id   BIGINT       NOT NULL,
    storage_key  VARCHAR(255) NOT NULL COMMENT 'Relative key under STORAGE_DIR; re-encoded JPEG without EXIF',
    content_type VARCHAR(64)  NOT NULL,
    width_px     INT          NOT NULL,
    height_px    INT          NOT NULL,
    size_bytes   INT          NOT NULL,
    sort_order   INT          NOT NULL DEFAULT 0,
    is_cover     BOOLEAN      NOT NULL DEFAULT FALSE,
    cover_marker TINYINT GENERATED ALWAYS AS (IF(is_cover, 1, NULL)) STORED,
    created_at   DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at   DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_charger_images PRIMARY KEY (id),
    CONSTRAINT uk_charger_images_storage_key UNIQUE (storage_key),
    CONSTRAINT uk_charger_images_one_cover UNIQUE (charger_id, cover_marker),
    CONSTRAINT fk_charger_images_charger FOREIGN KEY (charger_id) REFERENCES chargers (id) ON DELETE CASCADE,
    CONSTRAINT ck_charger_images_dimensions CHECK (width_px > 0 AND height_px > 0 AND size_bytes > 0),
    INDEX ix_charger_images_order (charger_id, sort_order)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE charger_amenities (
    charger_id BIGINT      NOT NULL,
    amenity_id BIGINT      NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_charger_amenities PRIMARY KEY (charger_id, amenity_id),
    CONSTRAINT fk_charger_amenities_charger FOREIGN KEY (charger_id) REFERENCES chargers (id) ON DELETE CASCADE,
    CONSTRAINT fk_charger_amenities_amenity FOREIGN KEY (amenity_id) REFERENCES amenities (id) ON DELETE RESTRICT,
    INDEX ix_charger_amenities_amenity (amenity_id, charger_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Price history. Rows are immutable: a price change closes the current row
-- (effective_to) and inserts a new one, so bookings keep pointing at the price
-- they were created with (BR-CHG-06, BR-BOOK-08).
CREATE TABLE charger_pricing (
    id                 BIGINT        NOT NULL AUTO_INCREMENT,
    charger_id         BIGINT        NOT NULL,
    currency           CHAR(3)       NOT NULL DEFAULT 'INR',
    hourly_rate        DECIMAL(12,2) NOT NULL,
    minimum_price      DECIMAL(12,2) NULL,
    effective_from     DATETIME(6)   NOT NULL,
    effective_to       DATETIME(6)   NULL COMMENT 'NULL = current price',
    created_by_user_id BIGINT        NULL,
    current_marker     TINYINT GENERATED ALWAYS AS (IF(effective_to IS NULL, 1, NULL)) STORED,
    created_at         DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_charger_pricing PRIMARY KEY (id),
    CONSTRAINT uk_charger_pricing_current UNIQUE (charger_id, current_marker),
    CONSTRAINT fk_charger_pricing_charger FOREIGN KEY (charger_id) REFERENCES chargers (id) ON DELETE RESTRICT,
    CONSTRAINT fk_charger_pricing_created_by FOREIGN KEY (created_by_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT ck_charger_pricing_currency CHECK (currency REGEXP '^[A-Z]{3}$'),
    CONSTRAINT ck_charger_pricing_amounts CHECK (hourly_rate > 0 AND (minimum_price IS NULL OR minimum_price >= 0)),
    CONSTRAINT ck_charger_pricing_period CHECK (effective_to IS NULL OR effective_to > effective_from),
    INDEX ix_charger_pricing_history (charger_id, effective_from)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Weekly windows in the charger's local time zone (BR-AVL-01/02).
-- Minutes from local midnight; end_minute may be 1440 (24:00).
CREATE TABLE availability_rules (
    id           BIGINT      NOT NULL AUTO_INCREMENT,
    charger_id   BIGINT      NOT NULL,
    day_of_week  TINYINT     NOT NULL COMMENT 'ISO-8601: 1 = Monday ... 7 = Sunday',
    start_minute SMALLINT    NOT NULL,
    end_minute   SMALLINT    NOT NULL,
    created_at   DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at   DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_availability_rules PRIMARY KEY (id),
    CONSTRAINT uk_availability_rules_start UNIQUE (charger_id, day_of_week, start_minute),
    CONSTRAINT fk_availability_rules_charger FOREIGN KEY (charger_id) REFERENCES chargers (id) ON DELETE CASCADE,
    CONSTRAINT ck_availability_rules_day CHECK (day_of_week BETWEEN 1 AND 7),
    CONSTRAINT ck_availability_rules_range CHECK (
        start_minute >= 0 AND end_minute <= 1440 AND start_minute < end_minute
        AND start_minute % 30 = 0 AND end_minute % 30 = 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Host-blocked periods ("blocked dates"), stored as UTC instants (BR-AVL-05).
CREATE TABLE charger_blocked_periods (
    id                 BIGINT       NOT NULL AUTO_INCREMENT,
    charger_id         BIGINT       NOT NULL,
    start_at           DATETIME(6)  NOT NULL,
    end_at             DATETIME(6)  NOT NULL,
    reason             VARCHAR(255) NULL,
    created_by_user_id BIGINT       NOT NULL,
    created_at         DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_charger_blocked_periods PRIMARY KEY (id),
    CONSTRAINT fk_charger_blocked_periods_charger FOREIGN KEY (charger_id) REFERENCES chargers (id) ON DELETE CASCADE,
    CONSTRAINT fk_charger_blocked_periods_created_by FOREIGN KEY (created_by_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT ck_charger_blocked_periods_range CHECK (end_at > start_at),
    INDEX ix_charger_blocked_periods_range (charger_id, start_at, end_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
