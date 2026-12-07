-- V17: charger availability management (Prompt 12).
-- Weekly windows stay in availability_rules (V3). This migration adds per-listing booking rules,
-- a temporary closure and typed (blocked date / holiday) blocks. Additive only.

-- Per-listing booking rules. NULL means "use the platform setting" (system_settings booking.*),
-- so a later platform change applies to listings that never overrode it. Services clamp stored
-- values to the current platform limits when they read them.
ALTER TABLE chargers
    ADD COLUMN min_booking_minutes  INT          NULL COMMENT 'NULL = booking.min_duration_minutes',
    ADD COLUMN max_booking_minutes  INT          NULL COMMENT 'NULL = booking.max_duration_minutes',
    ADD COLUMN advance_booking_days INT          NULL COMMENT 'NULL = booking.horizon_days',
    ADD COLUMN min_notice_minutes   INT          NULL COMMENT 'NULL = booking.min_lead_minutes',
    ADD COLUMN closed_from          DATETIME(6)  NULL COMMENT 'Temporary closure start, UTC',
    ADD COLUMN closed_until         DATETIME(6)  NULL COMMENT 'Temporary closure end, UTC; NULL = until reopened',
    ADD COLUMN closure_reason       VARCHAR(255) NULL,
    ADD CONSTRAINT ck_chargers_min_booking CHECK (min_booking_minutes IS NULL
        OR (min_booking_minutes BETWEEN 30 AND 1440 AND min_booking_minutes % 30 = 0)),
    ADD CONSTRAINT ck_chargers_max_booking CHECK (max_booking_minutes IS NULL
        OR (max_booking_minutes BETWEEN 30 AND 1440 AND max_booking_minutes % 30 = 0)),
    ADD CONSTRAINT ck_chargers_booking_range CHECK (min_booking_minutes IS NULL OR max_booking_minutes IS NULL
        OR min_booking_minutes <= max_booking_minutes),
    ADD CONSTRAINT ck_chargers_advance_days CHECK (advance_booking_days IS NULL
        OR advance_booking_days BETWEEN 1 AND 365),
    ADD CONSTRAINT ck_chargers_min_notice CHECK (min_notice_minutes IS NULL
        OR (min_notice_minutes BETWEEN 0 AND 20160 AND min_notice_minutes % 30 = 0)),
    ADD CONSTRAINT ck_chargers_closure CHECK (
        (closed_from IS NULL AND closed_until IS NULL AND closure_reason IS NULL)
        OR (closed_from IS NOT NULL AND (closed_until IS NULL OR closed_until > closed_from)));

-- Blocks: BLOCKED (host-blocked dates or times) or HOLIDAY. Whole-day blocks also keep their
-- local dates so they can be re-derived when the listing's time zone changes.
ALTER TABLE charger_blocked_periods
    ADD COLUMN block_type VARCHAR(16) NOT NULL DEFAULT 'BLOCKED' AFTER charger_id,
    ADD COLUMN start_date DATE        NULL COMMENT 'Whole-day block: first local date' AFTER end_at,
    ADD COLUMN end_date   DATE        NULL COMMENT 'Whole-day block: last local date (inclusive)' AFTER start_date,
    ADD CONSTRAINT ck_charger_blocked_periods_type CHECK (block_type IN ('BLOCKED', 'HOLIDAY')),
    ADD CONSTRAINT ck_charger_blocked_periods_dates CHECK (
        (start_date IS NULL AND end_date IS NULL)
        OR (start_date IS NOT NULL AND end_date IS NOT NULL AND end_date >= start_date));
