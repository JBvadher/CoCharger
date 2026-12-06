-- EVShare initial schema, part 9: admin audit log (BR-ADM-01).
-- Append-only: no updated_at, the application never updates or deletes rows, and the
-- production database user can be denied UPDATE/DELETE on this table (database-design.md §6).

CREATE TABLE admin_audit_logs (
    id            BIGINT        NOT NULL AUTO_INCREMENT,
    actor_user_id BIGINT        NULL COMMENT 'NULL = system job',
    action        VARCHAR(64)   NOT NULL COMMENT 'e.g. CHARGER_APPROVED, USER_SUSPENDED, SETTING_CHANGED',
    target_type   VARCHAR(64)   NOT NULL,
    target_id     BIGINT        NULL,
    reason        VARCHAR(1000) NULL,
    details       JSON          NULL COMMENT 'Before/after values; never secrets or payment data',
    request_id    VARCHAR(64)   NULL,
    ip_address    VARCHAR(45)   NULL,
    created_at    DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_admin_audit_logs PRIMARY KEY (id),
    CONSTRAINT fk_admin_audit_logs_actor FOREIGN KEY (actor_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT ck_admin_audit_logs_action CHECK (action REGEXP '^[A-Z][A-Z0-9_]*$'),
    INDEX ix_admin_audit_logs_target (target_type, target_id, created_at),
    INDEX ix_admin_audit_logs_actor (actor_user_id, created_at),
    INDEX ix_admin_audit_logs_action (action, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
