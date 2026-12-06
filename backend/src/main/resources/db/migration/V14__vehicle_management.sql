-- Vehicle management (Prompt 9). Additive only: new nullable columns and constraints on
-- vehicles; existing rows (dev seed) stay valid and keep NULL in the new columns.
--   variant          trim / variant of the model, e.g. "Empowered+ LR"
--   ac_charging_kw   maximum AC charging power (on-board charger), kW
--   dc_charging_kw   maximum DC fast-charging power, kW; NULL for AC-only vehicles
--   image_key        storage key of the vehicle photo, vehicles/{userId}/{uuid}.jpg
--   registration_marker makes a registration number unique among one user's live vehicles

ALTER TABLE vehicles
    ADD COLUMN variant        VARCHAR(60)  NULL AFTER model,
    ADD COLUMN ac_charging_kw DECIMAL(6,2) NULL COMMENT 'Max AC charging power, kW' AFTER battery_kwh,
    ADD COLUMN dc_charging_kw DECIMAL(6,2) NULL COMMENT 'Max DC charging power, kW; NULL = AC only' AFTER ac_charging_kw,
    ADD COLUMN image_key      VARCHAR(255) NULL COMMENT 'vehicles/{userId}/{uuid}.jpg' AFTER registration_number,
    ADD COLUMN registration_marker VARCHAR(20)
        GENERATED ALWAYS AS (IF(deleted_at IS NULL, registration_number, NULL)) STORED,
    ADD CONSTRAINT uk_vehicles_registration UNIQUE (user_id, registration_marker),
    ADD CONSTRAINT ck_vehicles_ac_kw CHECK (ac_charging_kw IS NULL OR ac_charging_kw > 0),
    ADD CONSTRAINT ck_vehicles_dc_kw CHECK (dc_charging_kw IS NULL OR dc_charging_kw > 0);
