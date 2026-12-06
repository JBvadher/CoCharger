-- Host onboarding (Prompt 10). Extends host_profiles and host_verifications; no table or
-- column is removed and no data is lost.
--
-- host_profiles.status becomes the onboarding / verification state:
--   DRAFT → SUBMITTED → UNDER_REVIEW → VERIFIED | REJECTED;  REJECTED → (edit) → SUBMITTED;
--   VERIFIED → SUSPENDED → VERIFIED.
-- Existing rows are mapped losslessly: ONBOARDING → DRAFT, ACTIVE → VERIFIED (hosts enabled
-- before this migration, e.g. the dev seed, were already allowed to host), SUSPENDED unchanged.
--
-- Data minimisation (docs/database-design.md §5.3): identity documents keep only the
-- document type and the last 4 characters of its number; the uploaded file is encrypted on
-- disk and deleted after the review decision. No full ID numbers, dates of birth or document
-- images are kept in the database. The payout account number stays AES-256-GCM encrypted
-- (payout_account_number_enc, V2) and is shown as its last 4 digits only.

-- Pattern checks use REGEXP_LIKE(..., 'c') because the column collation is case-insensitive.

-- ---------------------------------------------------------------- host_profiles
ALTER TABLE host_profiles DROP CHECK ck_host_profiles_status;
ALTER TABLE host_profiles DROP CHECK ck_host_profiles_active;

UPDATE host_profiles SET status = 'DRAFT' WHERE status = 'ONBOARDING';
UPDATE host_profiles SET status = 'VERIFIED' WHERE status = 'ACTIVE';

-- A host's business address must be one of the host's own addresses.
ALTER TABLE addresses ADD CONSTRAINT uk_addresses_id_user UNIQUE (id, user_id);

ALTER TABLE host_profiles
    ALTER COLUMN status SET DEFAULT 'DRAFT',
    ADD COLUMN host_type           VARCHAR(16)   NOT NULL DEFAULT 'INDIVIDUAL' AFTER user_id,
    ADD COLUMN legal_name          VARCHAR(150)  NULL COMMENT 'Registered business name (BUSINESS only)' AFTER bio,
    ADD COLUMN gstin               VARCHAR(15)   NULL COMMENT 'GST number, optional (BUSINESS only)' AFTER legal_name,
    ADD COLUMN address_id          BIGINT        NULL COMMENT 'Host business / residential address (private)' AFTER gstin,
    ADD COLUMN agreement_version   VARCHAR(32)   NULL COMMENT 'Host Agreement version accepted at terms_accepted_at' AFTER terms_accepted_at,
    ADD COLUMN submitted_at        DATETIME(6)   NULL AFTER agreement_version,
    ADD COLUMN reviewed_at         DATETIME(6)   NULL AFTER submitted_at,
    ADD COLUMN reviewed_by_user_id BIGINT        NULL AFTER reviewed_at,
    ADD COLUMN rejection_reason    VARCHAR(1000) NULL AFTER reviewed_by_user_id;

UPDATE host_profiles SET agreement_version = '2026-12-01'
 WHERE terms_accepted_at IS NOT NULL AND agreement_version IS NULL;

ALTER TABLE host_profiles
    ADD CONSTRAINT fk_host_profiles_address FOREIGN KEY (address_id, user_id)
        REFERENCES addresses (id, user_id) ON DELETE RESTRICT,
    ADD CONSTRAINT fk_host_profiles_reviewer FOREIGN KEY (reviewed_by_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    ADD CONSTRAINT ck_host_profiles_status CHECK (
        status IN ('DRAFT', 'SUBMITTED', 'UNDER_REVIEW', 'VERIFIED', 'REJECTED', 'SUSPENDED')),
    ADD CONSTRAINT ck_host_profiles_type CHECK (host_type IN ('INDIVIDUAL', 'BUSINESS')),
    ADD CONSTRAINT ck_host_profiles_business CHECK (host_type = 'BUSINESS' OR (legal_name IS NULL AND gstin IS NULL)),
    ADD CONSTRAINT ck_host_profiles_gstin CHECK (gstin IS NULL OR REGEXP_LIKE(gstin, '^[0-9]{2}[A-Z0-9]{13}$', 'c')),
    ADD CONSTRAINT ck_host_profiles_agreement CHECK (
        status NOT IN ('SUBMITTED', 'UNDER_REVIEW', 'VERIFIED')
        OR (terms_accepted_at IS NOT NULL AND agreement_version IS NOT NULL)),
    ADD CONSTRAINT ck_host_profiles_submitted CHECK (
        status NOT IN ('SUBMITTED', 'UNDER_REVIEW', 'VERIFIED', 'REJECTED') OR submitted_at IS NOT NULL
        OR activated_at IS NOT NULL),
    ADD CONSTRAINT ck_host_profiles_verified CHECK (status <> 'VERIFIED' OR activated_at IS NOT NULL),
    ADD CONSTRAINT ck_host_profiles_rejected CHECK (status <> 'REJECTED' OR rejection_reason IS NOT NULL),
    ADD CONSTRAINT ck_host_profiles_payout CHECK (
        payout_account_number_enc IS NULL OR payout_account_last4 IS NOT NULL),
    ADD INDEX ix_host_profiles_review_queue (status, submitted_at);

-- ---------------------------------------------------------------- host_verifications
ALTER TABLE host_verifications DROP CHECK ck_host_verifications_type;

ALTER TABLE host_verifications
    ADD COLUMN document_type         VARCHAR(40) NULL COMMENT 'e.g. PAN, PASSPORT, GST_CERTIFICATE' AFTER status,
    ADD COLUMN document_last4        VARCHAR(4)  NULL COMMENT 'Last 4 characters of the document number only' AFTER document_type,
    ADD COLUMN document_content_type VARCHAR(32) NULL COMMENT 'Type of the encrypted file at document_storage_key' AFTER document_storage_key,
    ADD CONSTRAINT ck_host_verifications_type CHECK (
        verification_type IN ('PHONE', 'IDENTITY', 'ADDRESS_PROOF', 'BUSINESS_REGISTRATION', 'BANK_ACCOUNT')),
    ADD CONSTRAINT ck_host_verifications_last4 CHECK (document_last4 IS NULL OR REGEXP_LIKE(document_last4, '^[A-Z0-9]{4}$', 'c')),
    ADD CONSTRAINT ck_host_verifications_file CHECK (
        (document_storage_key IS NULL) = (document_content_type IS NULL)),
    ADD CONSTRAINT ck_host_verifications_content_type CHECK (
        document_content_type IS NULL OR document_content_type IN ('application/pdf', 'image/jpeg', 'image/png'));

-- ---------------------------------------------------------------- terms_acceptances
-- Host Agreement acceptances are recorded like Terms / Privacy acceptances (version + IP).
ALTER TABLE terms_acceptances DROP CHECK ck_terms_acceptances_type;
ALTER TABLE terms_acceptances ADD CONSTRAINT ck_terms_acceptances_type CHECK (
    document_type IN ('TERMS_OF_SERVICE', 'PRIVACY_POLICY', 'HOST_AGREEMENT'));
