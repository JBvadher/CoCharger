-- Charger listing management (Prompt 11). Extends the V3 charger tables; no table is dropped
-- and existing rows are mapped losslessly.
--
-- chargers.status becomes the listing workflow:
--   DRAFT → SUBMITTED → UNDER_REVIEW → APPROVED | REJECTED;   REJECTED → (edit) → SUBMITTED
--   APPROVED → PUBLISHED (host publishes) ⇄ PAUSED (host pauses / resumes)
--   APPROVED | PUBLISHED | PAUSED → SUSPENDED (admin) → APPROVED (admin reinstates)
--   a material edit (address, coordinates, charger type, connectors, power) of an APPROVED,
--   PUBLISHED or PAUSED listing sends it back to SUBMITTED (BR-CHG-05)
--   any status → ARCHIVED (host or admin, final; only without upcoming bookings)
-- Only PUBLISHED listings can ever be publicly discoverable (BR-CHG-07); `published` is kept
-- in step with the status so existing indexes and queries keep working.
--
-- Old → new: PENDING_APPROVAL → SUBMITTED; APPROVED + published → PUBLISHED;
-- APPROVED + not published (paused by the host) → PAUSED; DELETED → ARCHIVED.
--
-- Drafts may be incomplete ("save as draft"), so the listing fields become nullable; a check
-- constraint requires them for every status except DRAFT and ARCHIVED.

ALTER TABLE chargers DROP CHECK ck_chargers_status;
ALTER TABLE chargers DROP CHECK ck_chargers_published;
ALTER TABLE chargers DROP CHECK ck_chargers_deleted;

UPDATE chargers SET status = 'SUBMITTED' WHERE status = 'PENDING_APPROVAL';
UPDATE chargers SET status = 'PUBLISHED' WHERE status = 'APPROVED' AND published = TRUE;
UPDATE chargers SET status = 'PAUSED' WHERE status = 'APPROVED' AND published = FALSE;
UPDATE chargers SET status = 'ARCHIVED' WHERE status = 'DELETED';

ALTER TABLE chargers RENAME COLUMN deleted_at TO archived_at;

ALTER TABLE chargers
    MODIFY COLUMN address_id       BIGINT       NULL COMMENT 'CHARGER_SITE address of the host user (private, BR-PRIV-01)',
    MODIFY COLUMN charger_type     VARCHAR(8)   NULL COMMENT 'AC or DC',
    MODIFY COLUMN power_kw         DECIMAL(5,1) NULL,
    MODIFY COLUMN parking_type     VARCHAR(32)  NULL,
    MODIFY COLUMN public_latitude  DECIMAL(9,6) NULL COMMENT 'Obfuscated 200-500 m, fixed per location',
    MODIFY COLUMN public_longitude DECIMAL(9,6) NULL,
    MODIFY COLUMN archived_at      DATETIME(6)  NULL COMMENT 'Set when the listing is archived (status ARCHIVED)',
    ADD COLUMN property_type     VARCHAR(32)  NULL AFTER description,
    ADD COLUMN manufacturer      VARCHAR(80)  NULL AFTER power_kw,
    ADD COLUMN model             VARCHAR(80)  NULL AFTER manufacturer,
    ADD COLUMN connector_count   INT          NOT NULL DEFAULT 1 COMMENT 'Physical connectors / plugs at the charger' AFTER model,
    ADD COLUMN parking_details   VARCHAR(500) NULL COMMENT 'Public parking notes (size, surface, height limit)' AFTER parking_type,
    ADD COLUMN suspension_reason VARCHAR(1000) NULL AFTER rejection_reason;

-- Existing (seeded) listings predate property types: they were all residential.
UPDATE chargers SET property_type = IF(parking_type = 'CAR_PARK', 'PARKING_FACILITY', 'HOUSE')
 WHERE property_type IS NULL AND parking_type IS NOT NULL;
UPDATE chargers c SET connector_count = GREATEST(1, (SELECT COUNT(*) FROM charger_connectors k WHERE k.charger_id = c.id));

ALTER TABLE chargers
    ADD CONSTRAINT ck_chargers_status CHECK (status IN (
        'DRAFT', 'SUBMITTED', 'UNDER_REVIEW', 'APPROVED', 'REJECTED', 'PUBLISHED', 'PAUSED', 'SUSPENDED', 'ARCHIVED')),
    ADD CONSTRAINT ck_chargers_published CHECK (published = (status = 'PUBLISHED')),
    ADD CONSTRAINT ck_chargers_archived CHECK ((status = 'ARCHIVED') = (archived_at IS NOT NULL)),
    ADD CONSTRAINT ck_chargers_suspended CHECK (status <> 'SUSPENDED' OR suspension_reason IS NOT NULL),
    ADD CONSTRAINT ck_chargers_property_type CHECK (property_type IS NULL OR property_type IN (
        'HOUSE', 'APARTMENT', 'OFFICE', 'SHOP', 'RESTAURANT', 'HOTEL', 'PARKING_FACILITY', 'OTHER')),
    ADD CONSTRAINT ck_chargers_connector_count CHECK (connector_count BETWEEN 1 AND 20),
    ADD CONSTRAINT ck_chargers_complete CHECK (status IN ('DRAFT', 'ARCHIVED') OR (
        address_id IS NOT NULL AND property_type IS NOT NULL AND charger_type IS NOT NULL
        AND power_kw IS NOT NULL AND parking_type IS NOT NULL
        AND public_latitude IS NOT NULL AND public_longitude IS NOT NULL)),
    ADD CONSTRAINT ck_chargers_coordinates_paired CHECK ((public_latitude IS NULL) = (public_longitude IS NULL));
