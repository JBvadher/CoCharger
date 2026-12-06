-- EVShare schema validation fixes (Phase 3 review, docs/database-design.md §12).
-- Additive only: new unique keys, composite foreign keys and check constraints.
-- They make the database reject rows whose related records disagree.

-- A booking's vehicle must belong to the booking driver (BR-BOOK-04).
ALTER TABLE vehicles
    ADD CONSTRAINT uk_vehicles_id_user UNIQUE (id, user_id);
ALTER TABLE bookings
    ADD CONSTRAINT fk_bookings_vehicle_owner FOREIGN KEY (vehicle_id, driver_user_id)
        REFERENCES vehicles (id, user_id) ON DELETE RESTRICT;

-- Booking length: 30 min to 24 h as a hard database bound. The configurable
-- business limit (booking.max_duration_minutes, default 12 h) is checked by the service.
ALTER TABLE bookings
    ADD CONSTRAINT ck_bookings_duration CHECK (TIMESTAMPDIFF(MINUTE, start_at, end_at) BETWEEN 30 AND 1440);

-- Money on payments, refunds and earnings must be in the booking's currency.
ALTER TABLE bookings
    ADD CONSTRAINT uk_bookings_id_currency UNIQUE (id, currency);
ALTER TABLE payments
    ADD CONSTRAINT uk_payments_id_currency UNIQUE (id, currency),
    ADD CONSTRAINT uk_payments_id_booking UNIQUE (id, booking_id),
    ADD CONSTRAINT fk_payments_booking_currency FOREIGN KEY (booking_id, currency)
        REFERENCES bookings (id, currency) ON DELETE RESTRICT;
ALTER TABLE refunds
    ADD CONSTRAINT fk_refunds_payment_currency FOREIGN KEY (payment_id, currency)
        REFERENCES payments (id, currency) ON DELETE RESTRICT;
ALTER TABLE host_earnings
    ADD CONSTRAINT fk_host_earnings_booking_currency FOREIGN KEY (booking_id, currency)
        REFERENCES bookings (id, currency) ON DELETE RESTRICT,
    -- A payment-sourced earning must belong to the payment's booking (BR-EARN-02).
    ADD CONSTRAINT fk_host_earnings_payment_booking FOREIGN KEY (payment_id, booking_id)
        REFERENCES payments (id, booking_id) ON DELETE RESTRICT;

-- Hold expiry must come after the hold was created.
ALTER TABLE booking_holds
    ADD CONSTRAINT ck_booking_holds_expiry CHECK (expires_at > created_at);
