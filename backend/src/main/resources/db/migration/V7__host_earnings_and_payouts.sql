-- EVShare initial schema, part 7: host payouts and host earnings ledger.
-- Earnings are created only from verified payments and adjusted only from verified
-- refunds (BR-EARN-02); totals are always computed from these rows (BR-EARN-06).

CREATE TABLE host_payouts (
    id                  BIGINT        NOT NULL AUTO_INCREMENT,
    host_profile_id     BIGINT        NOT NULL,
    amount              DECIMAL(12,2) NOT NULL COMMENT 'Sum of the settled host_earnings.net_amount',
    currency            CHAR(3)       NOT NULL,
    method              VARCHAR(16)   NOT NULL DEFAULT 'BANK_TRANSFER',
    external_reference  VARCHAR(100)  NOT NULL COMMENT 'Bank / UPI transfer reference (manual payouts, MVP)',
    paid_at             DATETIME(6)   NOT NULL,
    recorded_by_user_id BIGINT        NOT NULL,
    notes               VARCHAR(1000) NULL,
    created_at          DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at          DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_host_payouts PRIMARY KEY (id),
    CONSTRAINT uk_host_payouts_reference UNIQUE (host_profile_id, external_reference),
    CONSTRAINT fk_host_payouts_host FOREIGN KEY (host_profile_id) REFERENCES host_profiles (id) ON DELETE RESTRICT,
    CONSTRAINT fk_host_payouts_recorded_by FOREIGN KEY (recorded_by_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT ck_host_payouts_amount CHECK (amount > 0),
    CONSTRAINT ck_host_payouts_currency CHECK (currency REGEXP '^[A-Z]{3}$'),
    CONSTRAINT ck_host_payouts_method CHECK (method IN ('BANK_TRANSFER', 'UPI')),
    INDEX ix_host_payouts_host (host_profile_id, paid_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE host_earnings (
    id                BIGINT        NOT NULL AUTO_INCREMENT,
    host_profile_id   BIGINT        NOT NULL,
    booking_id        BIGINT        NOT NULL,
    entry_type        VARCHAR(24)   NOT NULL,
    payment_id        BIGINT        NULL COMMENT 'Source of a BOOKING_PAYMENT entry',
    refund_id         BIGINT        NULL COMMENT 'Source of a REFUND_ADJUSTMENT entry',
    currency          CHAR(3)       NOT NULL,
    gross_amount      DECIMAL(12,2) NOT NULL COMMENT 'Positive for payments, negative for refund adjustments',
    commission_rate   DECIMAL(5,2)  NOT NULL COMMENT 'From the booking commission rule',
    commission_amount DECIMAL(12,2) NOT NULL,
    net_amount        DECIMAL(12,2) NOT NULL COMMENT 'gross - commission (BR-EARN-01)',
    status            VARCHAR(16)   NOT NULL DEFAULT 'PENDING',
    available_at      DATETIME(6)   NULL COMMENT 'Completion + hold period (BR-EARN-03)',
    payout_id         BIGINT        NULL,
    version           BIGINT        NOT NULL DEFAULT 0,
    created_at        DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at        DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_host_earnings PRIMARY KEY (id),
    CONSTRAINT uk_host_earnings_payment UNIQUE (payment_id),
    CONSTRAINT uk_host_earnings_refund UNIQUE (refund_id),
    CONSTRAINT fk_host_earnings_host FOREIGN KEY (host_profile_id) REFERENCES host_profiles (id) ON DELETE RESTRICT,
    CONSTRAINT fk_host_earnings_booking FOREIGN KEY (booking_id) REFERENCES bookings (id) ON DELETE RESTRICT,
    CONSTRAINT fk_host_earnings_payment FOREIGN KEY (payment_id) REFERENCES payments (id) ON DELETE RESTRICT,
    CONSTRAINT fk_host_earnings_refund FOREIGN KEY (refund_id) REFERENCES refunds (id) ON DELETE RESTRICT,
    CONSTRAINT fk_host_earnings_payout FOREIGN KEY (payout_id) REFERENCES host_payouts (id) ON DELETE RESTRICT,
    CONSTRAINT ck_host_earnings_type CHECK (
        (entry_type = 'BOOKING_PAYMENT'   AND payment_id IS NOT NULL AND refund_id IS NULL AND gross_amount > 0)
     OR (entry_type = 'REFUND_ADJUSTMENT' AND refund_id IS NOT NULL AND payment_id IS NULL AND gross_amount < 0)),
    CONSTRAINT ck_host_earnings_math CHECK (net_amount = gross_amount - commission_amount),
    CONSTRAINT ck_host_earnings_rate CHECK (commission_rate BETWEEN 0 AND 100),
    CONSTRAINT ck_host_earnings_currency CHECK (currency REGEXP '^[A-Z]{3}$'),
    CONSTRAINT ck_host_earnings_status CHECK (status IN ('PENDING', 'AVAILABLE', 'ON_HOLD', 'PAID_OUT', 'REVERSED')),
    CONSTRAINT ck_host_earnings_paid_out CHECK ((status = 'PAID_OUT') = (payout_id IS NOT NULL)),
    INDEX ix_host_earnings_host (host_profile_id, status, available_at),
    INDEX ix_host_earnings_booking (booking_id),
    INDEX ix_host_earnings_payout (payout_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
