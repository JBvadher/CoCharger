-- EVShare initial schema, part 8: reviews, conversations, messages and notifications.

-- One review per completed booking (BR-REV-01). The composite foreign key guarantees
-- that charger_id is the booking's charger.
CREATE TABLE reviews (
    id                 BIGINT        NOT NULL AUTO_INCREMENT,
    booking_id         BIGINT        NOT NULL,
    charger_id         BIGINT        NOT NULL,
    rating             TINYINT       NOT NULL,
    comment            VARCHAR(1000) NULL,
    status             VARCHAR(16)   NOT NULL DEFAULT 'VISIBLE' COMMENT 'Soft moderation: HIDDEN rows stay for audit',
    hidden_by_user_id  BIGINT        NULL,
    hidden_at          DATETIME(6)   NULL,
    hidden_reason      VARCHAR(500)  NULL,
    edited_at          DATETIME(6)   NULL,
    created_at         DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_reviews PRIMARY KEY (id),
    CONSTRAINT uk_reviews_booking UNIQUE (booking_id),
    CONSTRAINT fk_reviews_booking FOREIGN KEY (booking_id, charger_id) REFERENCES bookings (id, charger_id) ON DELETE RESTRICT,
    CONSTRAINT fk_reviews_charger FOREIGN KEY (charger_id) REFERENCES chargers (id) ON DELETE RESTRICT,
    CONSTRAINT fk_reviews_hidden_by FOREIGN KEY (hidden_by_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT ck_reviews_rating CHECK (rating BETWEEN 1 AND 5),
    CONSTRAINT ck_reviews_status CHECK (status IN ('VISIBLE', 'HIDDEN')),
    CONSTRAINT ck_reviews_hidden CHECK ((status = 'HIDDEN') = (hidden_at IS NOT NULL)),
    INDEX ix_reviews_charger (charger_id, status, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Two-party thread between a driver and a host about a charger, optionally tied to a booking.
CREATE TABLE conversations (
    id                   BIGINT      NOT NULL AUTO_INCREMENT,
    charger_id           BIGINT      NOT NULL,
    booking_id           BIGINT      NULL COMMENT 'NULL = pre-booking enquiry',
    driver_user_id       BIGINT      NOT NULL,
    host_user_id         BIGINT      NOT NULL,
    status               VARCHAR(16) NOT NULL DEFAULT 'OPEN',
    last_message_at      DATETIME(6) NULL,
    driver_last_read_at  DATETIME(6) NULL,
    host_last_read_at    DATETIME(6) NULL,
    created_at           DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at           DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_conversations PRIMARY KEY (id),
    CONSTRAINT uk_conversations_booking UNIQUE (booking_id),
    CONSTRAINT fk_conversations_charger FOREIGN KEY (charger_id) REFERENCES chargers (id) ON DELETE RESTRICT,
    CONSTRAINT fk_conversations_booking FOREIGN KEY (booking_id, charger_id) REFERENCES bookings (id, charger_id) ON DELETE RESTRICT,
    CONSTRAINT fk_conversations_driver FOREIGN KEY (driver_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_conversations_host FOREIGN KEY (host_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT ck_conversations_parties CHECK (driver_user_id <> host_user_id),
    CONSTRAINT ck_conversations_status CHECK (status IN ('OPEN', 'CLOSED', 'BLOCKED')),
    INDEX ix_conversations_driver (driver_user_id, last_message_at),
    INDEX ix_conversations_host (host_user_id, last_message_at),
    INDEX ix_conversations_charger_driver (charger_id, driver_user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE messages (
    id              BIGINT        NOT NULL AUTO_INCREMENT,
    conversation_id BIGINT        NOT NULL,
    sender_user_id  BIGINT        NOT NULL,
    body            VARCHAR(2000) NOT NULL COMMENT 'Plain text; replaced by empty string on soft deletion',
    edited_at       DATETIME(6)   NULL,
    deleted_at      DATETIME(6)   NULL COMMENT 'Soft deletion',
    created_at      DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at      DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_messages PRIMARY KEY (id),
    CONSTRAINT fk_messages_conversation FOREIGN KEY (conversation_id) REFERENCES conversations (id) ON DELETE RESTRICT,
    CONSTRAINT fk_messages_sender FOREIGN KEY (sender_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    INDEX ix_messages_conversation (conversation_id, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Transactional outbox for e-mail and in-app list (docs/architecture.md §10).
CREATE TABLE notifications (
    id              BIGINT        NOT NULL AUTO_INCREMENT,
    user_id         BIGINT        NOT NULL,
    channel         VARCHAR(16)   NOT NULL,
    template_code   VARCHAR(64)   NOT NULL,
    payload         JSON          NOT NULL COMMENT 'Ids and minimal display data only (no addresses, BR-PRIV-06)',
    dedupe_key      VARCHAR(128)  NULL     COMMENT 'Prevents the same event being queued twice',
    status          VARCHAR(16)   NOT NULL DEFAULT 'PENDING',
    attempts        INT           NOT NULL DEFAULT 0,
    next_attempt_at DATETIME(6)   NULL,
    sent_at         DATETIME(6)   NULL,
    read_at         DATETIME(6)   NULL,
    last_error      VARCHAR(500)  NULL,
    created_at      DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at      DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_notifications PRIMARY KEY (id),
    CONSTRAINT uk_notifications_dedupe UNIQUE (dedupe_key),
    CONSTRAINT fk_notifications_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT ck_notifications_channel CHECK (channel IN ('EMAIL', 'IN_APP')),
    CONSTRAINT ck_notifications_status CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    CONSTRAINT ck_notifications_attempts CHECK (attempts >= 0),
    CONSTRAINT ck_notifications_payload CHECK (JSON_TYPE(payload) = 'OBJECT'),
    INDEX ix_notifications_outbox (status, next_attempt_at),
    INDEX ix_notifications_user (user_id, channel, read_at, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
