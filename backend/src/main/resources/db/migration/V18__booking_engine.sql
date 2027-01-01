-- Booking engine (Prompt 14): the booking status list becomes PENDING_PAYMENT, CONFIRMED,
-- CANCELLED, IN_PROGRESS, COMPLETED, EXPIRED, REFUND_PENDING, REFUNDED, DISPUTED.
-- Who cancelled moves from the status to cancelled_by_role. A no-show is a COMPLETED booking
-- without checked_in_at.

ALTER TABLE bookings
    DROP CHECK ck_bookings_status,
    DROP CHECK ck_bookings_cancelled,
    ADD COLUMN cancelled_by_role VARCHAR(16) NULL COMMENT 'DRIVER, HOST or ADMIN' AFTER cancelled_by_user_id;

UPDATE bookings
   SET cancelled_by_role = SUBSTRING(status, CHAR_LENGTH('CANCELLED_BY_') + 1), status = 'CANCELLED'
 WHERE status IN ('CANCELLED_BY_DRIVER', 'CANCELLED_BY_HOST', 'CANCELLED_BY_ADMIN');
UPDATE bookings
   SET completed_at = COALESCE(completed_at, end_at), status = 'COMPLETED'
 WHERE status = 'NO_SHOW';

UPDATE booking_status_history SET to_status = 'CANCELLED' WHERE to_status LIKE 'CANCELLED\_BY\_%';
UPDATE booking_status_history SET to_status = 'COMPLETED' WHERE to_status = 'NO_SHOW';

ALTER TABLE bookings
    ADD CONSTRAINT ck_bookings_status CHECK (status IN ('PENDING_PAYMENT', 'CONFIRMED', 'CANCELLED', 'IN_PROGRESS',
                                                        'COMPLETED', 'EXPIRED', 'REFUND_PENDING', 'REFUNDED', 'DISPUTED')),
    ADD CONSTRAINT ck_bookings_cancelled_by CHECK (
        (cancelled_at IS NULL) = (cancelled_by_role IS NULL)
        AND (cancelled_by_role IS NULL OR cancelled_by_role IN ('DRIVER', 'HOST', 'ADMIN'))),
    -- REFUND_PENDING / REFUNDED may also follow EXPIRED (a late payment), without a cancellation.
    ADD CONSTRAINT ck_bookings_cancelled CHECK (
        (status <> 'CANCELLED' OR cancelled_at IS NOT NULL)
        AND (status NOT IN ('PENDING_PAYMENT', 'CONFIRMED', 'IN_PROGRESS', 'COMPLETED', 'EXPIRED')
             OR cancelled_at IS NULL));
