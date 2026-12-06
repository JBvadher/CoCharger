-- EVShare initial schema, part 4: commission rules and platform settings.

-- Commission rates (BR-EARN-01). Rows are immutable once used: a change closes the
-- current rule (effective_to) and inserts a new one. Bookings reference the rule
-- that applied when they were created (BR-BOOK-08).
CREATE TABLE commission_rules (
    id                 BIGINT        NOT NULL AUTO_INCREMENT,
    scope              VARCHAR(16)   NOT NULL COMMENT 'GLOBAL, HOST or CHARGER (most specific wins)',
    host_profile_id    BIGINT        NULL,
    charger_id         BIGINT        NULL,
    rate_percent       DECIMAL(5,2)  NOT NULL,
    effective_from     DATETIME(6)   NOT NULL,
    effective_to       DATETIME(6)   NULL COMMENT 'NULL = current rule for its scope',
    reason             VARCHAR(255)  NULL,
    created_by_user_id BIGINT        NULL,
    scope_key          VARCHAR(48) GENERATED ALWAYS AS
                           (CONCAT(scope, ':', COALESCE(host_profile_id, 0), ':', COALESCE(charger_id, 0))) STORED,
    current_marker     TINYINT GENERATED ALWAYS AS (IF(effective_to IS NULL, 1, NULL)) STORED,
    version            BIGINT        NOT NULL DEFAULT 0,
    created_at         DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_commission_rules PRIMARY KEY (id),
    CONSTRAINT uk_commission_rules_current UNIQUE (scope_key, current_marker),
    CONSTRAINT fk_commission_rules_host FOREIGN KEY (host_profile_id) REFERENCES host_profiles (id) ON DELETE RESTRICT,
    CONSTRAINT fk_commission_rules_charger FOREIGN KEY (charger_id) REFERENCES chargers (id) ON DELETE RESTRICT,
    CONSTRAINT fk_commission_rules_created_by FOREIGN KEY (created_by_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT ck_commission_rules_scope CHECK (
        (scope = 'GLOBAL'  AND host_profile_id IS NULL     AND charger_id IS NULL)
     OR (scope = 'HOST'    AND host_profile_id IS NOT NULL AND charger_id IS NULL)
     OR (scope = 'CHARGER' AND host_profile_id IS NULL     AND charger_id IS NOT NULL)),
    CONSTRAINT ck_commission_rules_rate CHECK (rate_percent >= 0 AND rate_percent <= 100),
    CONSTRAINT ck_commission_rules_period CHECK (effective_to IS NULL OR effective_to > effective_from),
    INDEX ix_commission_rules_lookup (scope, effective_from)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Admin-editable platform settings (FR-ADM-08). Values that bookings depend on are
-- snapshotted on the booking, so changes only affect new bookings (BR-ADM-02).
CREATE TABLE system_settings (
    id                 BIGINT       NOT NULL AUTO_INCREMENT,
    setting_key        VARCHAR(100) NOT NULL,
    setting_value      VARCHAR(500) NOT NULL,
    value_type         VARCHAR(16)  NOT NULL,
    description        VARCHAR(255) NOT NULL,
    updated_by_user_id BIGINT       NULL COMMENT 'NULL = seeded by migration',
    version            BIGINT       NOT NULL DEFAULT 0,
    created_at         DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_system_settings PRIMARY KEY (id),
    CONSTRAINT uk_system_settings_key UNIQUE (setting_key),
    CONSTRAINT fk_system_settings_updated_by FOREIGN KEY (updated_by_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT ck_system_settings_key CHECK (setting_key REGEXP '^[a-z][a-z0-9_.]*$'),
    CONSTRAINT ck_system_settings_type CHECK (value_type IN ('INTEGER', 'DECIMAL', 'BOOLEAN', 'STRING'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
