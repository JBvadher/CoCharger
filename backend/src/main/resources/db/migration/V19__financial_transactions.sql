-- Financial transactions (Prompt 20): provider webhooks, double-entry ledger, reconciliation.
-- No card, UPI or contact data is stored anywhere; webhook bodies are kept only as a SHA-256.

ALTER TABLE payments
    ADD COLUMN captured_amount   DECIMAL(12,2) NULL COMMENT 'What the provider really captured; differs from amount only when FLAGGED' AFTER currency,
    ADD COLUMN captured_currency CHAR(3)       NULL AFTER captured_amount,
    ADD COLUMN last_checked_at   DATETIME(6)   NULL COMMENT 'Last time an unpaid order was compared with the provider' AFTER failure_reason,
    ADD COLUMN reconciled_at     DATETIME(6)   NULL COMMENT 'Captured and refunded amounts agreed with the provider' AFTER last_checked_at;

UPDATE payments SET captured_amount = amount, captured_currency = currency WHERE status = 'SUCCEEDED';

ALTER TABLE payments
    ADD CONSTRAINT ck_payments_captured CHECK (
        (captured_amount IS NULL) = (captured_currency IS NULL)
        AND (captured_amount IS NULL OR captured_amount > 0)
        AND (status <> 'SUCCEEDED' OR captured_amount IS NULL
             OR (captured_amount = amount AND captured_currency = currency)));

-- An admin retries a FAILED refund with a new refund row; each row can be retried once.
ALTER TABLE refunds
    ADD COLUMN retry_of_refund_id BIGINT NULL COMMENT 'The FAILED refund this one replaces' AFTER reason_note,
    ADD CONSTRAINT uk_refunds_retry_of UNIQUE (retry_of_refund_id),
    ADD CONSTRAINT fk_refunds_retry_of FOREIGN KEY (retry_of_refund_id) REFERENCES refunds (id) ON DELETE RESTRICT;

-- Every signed webhook event once (BR-PAY-06).
CREATE TABLE payment_webhook_events (
    id                  BIGINT       NOT NULL AUTO_INCREMENT,
    provider            VARCHAR(32)  NOT NULL,
    event_id            VARCHAR(100) NOT NULL COMMENT 'Provider event id, or sha256:<body hash> without one',
    event_type          VARCHAR(64)  NOT NULL,
    payload_sha256      CHAR(64)     NOT NULL,
    provider_order_id   VARCHAR(64)  NULL,
    provider_payment_id VARCHAR(64)  NULL,
    provider_refund_id  VARCHAR(64)  NULL,
    status              VARCHAR(16)  NOT NULL DEFAULT 'RECEIVED',
    attempts            INT          NOT NULL DEFAULT 1 COMMENT 'Deliveries, including duplicates',
    error               VARCHAR(500) NULL,
    processed_at        DATETIME(6)  NULL,
    created_at          DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at          DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_payment_webhook_events PRIMARY KEY (id),
    CONSTRAINT uk_payment_webhook_events_event UNIQUE (provider, event_id),
    CONSTRAINT ck_payment_webhook_events_status CHECK (status IN ('RECEIVED', 'PROCESSED', 'IGNORED', 'FAILED')),
    INDEX ix_payment_webhook_events_order (provider_order_id),
    INDEX ix_payment_webhook_events_status (status, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Double-entry ledger. Append-only: rows are never changed; a correction is a new transaction.
-- Each payment, refund and payout is booked exactly once (unique keys).
CREATE TABLE ledger_transactions (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    transaction_type VARCHAR(24)  NOT NULL,
    booking_id       BIGINT       NULL,
    payment_id       BIGINT       NULL,
    refund_id        BIGINT       NULL,
    payout_id        BIGINT       NULL,
    currency         CHAR(3)      NOT NULL,
    occurred_at      DATETIME(6)  NOT NULL,
    created_at       DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_ledger_transactions PRIMARY KEY (id),
    CONSTRAINT uk_ledger_transactions_payment UNIQUE (payment_id),
    CONSTRAINT uk_ledger_transactions_refund UNIQUE (refund_id),
    CONSTRAINT uk_ledger_transactions_payout UNIQUE (payout_id),
    CONSTRAINT fk_ledger_transactions_booking FOREIGN KEY (booking_id) REFERENCES bookings (id) ON DELETE RESTRICT,
    CONSTRAINT fk_ledger_transactions_payment FOREIGN KEY (payment_id) REFERENCES payments (id) ON DELETE RESTRICT,
    CONSTRAINT fk_ledger_transactions_refund FOREIGN KEY (refund_id) REFERENCES refunds (id) ON DELETE RESTRICT,
    CONSTRAINT fk_ledger_transactions_payout FOREIGN KEY (payout_id) REFERENCES host_payouts (id) ON DELETE RESTRICT,
    CONSTRAINT ck_ledger_transactions_source CHECK (
        (transaction_type = 'PAYMENT_CAPTURED' AND booking_id IS NOT NULL AND payment_id IS NOT NULL AND refund_id IS NULL AND payout_id IS NULL)
     OR (transaction_type = 'REFUND_COMPLETED' AND booking_id IS NOT NULL AND refund_id IS NOT NULL AND payment_id IS NULL AND payout_id IS NULL)
     OR (transaction_type = 'HOST_PAYOUT' AND payout_id IS NOT NULL AND booking_id IS NULL AND payment_id IS NULL AND refund_id IS NULL)),
    CONSTRAINT ck_ledger_transactions_currency CHECK (currency REGEXP '^[A-Z]{3}$'),
    INDEX ix_ledger_transactions_booking (booking_id),
    INDEX ix_ledger_transactions_time (occurred_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE ledger_entries (
    id              BIGINT        NOT NULL AUTO_INCREMENT,
    transaction_id  BIGINT        NOT NULL,
    account         VARCHAR(24)   NOT NULL,
    host_profile_id BIGINT        NULL COMMENT 'Only for HOST_PAYABLE',
    direction       VARCHAR(6)    NOT NULL,
    amount          DECIMAL(12,2) NOT NULL,
    created_at      DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_ledger_entries PRIMARY KEY (id),
    CONSTRAINT uk_ledger_entries_account UNIQUE (transaction_id, account),
    CONSTRAINT fk_ledger_entries_transaction FOREIGN KEY (transaction_id) REFERENCES ledger_transactions (id) ON DELETE RESTRICT,
    CONSTRAINT fk_ledger_entries_host FOREIGN KEY (host_profile_id) REFERENCES host_profiles (id) ON DELETE RESTRICT,
    CONSTRAINT ck_ledger_entries_account CHECK (account IN ('PROVIDER_CLEARING', 'HOST_PAYABLE', 'PLATFORM_COMMISSION',
                                                            'DRIVER_REFUNDABLE', 'PLATFORM_BANK')),
    CONSTRAINT ck_ledger_entries_host CHECK ((account = 'HOST_PAYABLE') = (host_profile_id IS NOT NULL)),
    CONSTRAINT ck_ledger_entries_direction CHECK (direction IN ('DEBIT', 'CREDIT')),
    CONSTRAINT ck_ledger_entries_amount CHECK (amount > 0),
    INDEX ix_ledger_entries_host (host_profile_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- One row per finished reconciliation run.
CREATE TABLE reconciliation_runs (
    id                BIGINT      NOT NULL AUTO_INCREMENT,
    started_at        DATETIME(6) NOT NULL,
    started_by_user_id BIGINT     NULL COMMENT 'NULL = scheduled job',
    orders_checked    INT         NOT NULL,
    refunds_checked   INT         NOT NULL,
    payments_compared INT         NOT NULL,
    provider_errors   INT         NOT NULL,
    open_issues       INT         NOT NULL,
    created_at        DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT 'End of the run',
    CONSTRAINT pk_reconciliation_runs PRIMARY KEY (id),
    CONSTRAINT fk_reconciliation_runs_user FOREIGN KEY (started_by_user_id) REFERENCES users (id) ON DELETE RESTRICT
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Differences that a person must look at. At most one open issue per key.
CREATE TABLE reconciliation_issues (
    id                  BIGINT        NOT NULL AUTO_INCREMENT,
    issue_type          VARCHAR(32)   NOT NULL,
    subject             VARCHAR(100)  NOT NULL COMMENT 'What it is about, e.g. payment:12',
    detail              VARCHAR(500)  NOT NULL,
    status              VARCHAR(16)   NOT NULL DEFAULT 'OPEN',
    last_seen_at        DATETIME(6)   NOT NULL,
    resolved_at         DATETIME(6)   NULL,
    resolved_by_user_id BIGINT        NULL,
    resolution_note     VARCHAR(1000) NULL,
    open_marker         TINYINT GENERATED ALWAYS AS (IF(status = 'OPEN', 1, NULL)) STORED,
    created_at          DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at          DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_reconciliation_issues PRIMARY KEY (id),
    CONSTRAINT uk_reconciliation_issues_open UNIQUE (issue_type, subject, open_marker),
    CONSTRAINT fk_reconciliation_issues_user FOREIGN KEY (resolved_by_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT ck_reconciliation_issues_status CHECK (status IN ('OPEN', 'RESOLVED')),
    CONSTRAINT ck_reconciliation_issues_resolved CHECK (
        (status = 'RESOLVED') = (resolved_at IS NOT NULL AND resolved_by_user_id IS NOT NULL AND resolution_note IS NOT NULL))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
