-- User and profile management (Prompt 8): FR-PROF-01 lists "city" among the profile fields,
-- which V1 did not have. Additive only: one nullable column, no data change.

ALTER TABLE user_profiles
    ADD COLUMN city VARCHAR(100) NULL COMMENT 'Home city shown on the profile (FR-PROF-01)' AFTER phone_verified_at;
