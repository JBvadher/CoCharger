# EVShare – Database Design

| | |
|---|---|
| Document status | v1.1 – initial schema validated, cross-table integrity migration and development seed data (Phase 3, 2026-12-06); updated for V19 financial transactions (2027-01-01) |
| Source of truth | Flyway migrations in `backend/src/main/resources/db/migration/` (`V1`–`V19`), plus the development-only seed in `backend/src/main/resources/db/dev-seed/`. This document explains them; if the two ever disagree, the SQL wins and this file must be corrected. |
| Related | [architecture.md §4](architecture.md#4-database-architecture) (platform decisions), [business-rules.md](business-rules.md) (rules referenced as `BR-*`), [ER diagram (SVG)](database-er-diagram.svg) |

This document supersedes the *planned* table list in architecture.md §4.2 and §4.3 (see §9 for the differences).

## 1. Scope

The initial schema (V1–V11) creates **33 tables**; V12 adds 5 authentication tables (§5.10), 38 in total; V13 adds one column (`user_profiles.city`); V14 adds the vehicle management columns; V15 extends the host tables for host onboarding; V16 extends the charger tables for listing management; V17 adds per-listing booking rules, a temporary closure and typed blocks for availability management; V18 revises the booking statuses; V19 adds 5 financial tables (§5.11), 43 in total. They cover the whole MVP domain: identity, host onboarding, charger listings, availability, pricing, bookings with payment holds, payments, refunds, host earnings and payouts, commission, reviews, messaging, notifications, audit and settings. Entities, repositories and services are added module by module (the auth and account entities exist since Prompt 7), and Hibernate (`ddl-auto: validate`) checks them against these tables.

Some purely technical tables belong to the phase that first needs them and are deliberately **not** in this schema (§10).

## 2. Conventions

| Topic | Convention |
|---|---|
| Engine / charset | InnoDB, `utf8mb4`, collation `utf8mb4_0900_ai_ci` declared on every table (case-insensitive comparisons, so `uk_users_email` is case-insensitive as BR-ACC-01 needs). |
| Primary keys | `id BIGINT AUTO_INCREMENT`, named `pk_<table>`. Pure link tables (`user_roles`, `vehicle_connectors`, `charger_amenities`) use a composite PK; `user_profiles` shares the user's PK (1:1); `connector_types` uses its natural `code`. |
| Names | `snake_case`, plural tables. Constraints: `pk_`, `fk_<table>_<target>`, `uk_`, `ck_`, indexes `ix_`. |
| Time | Every instant is `DATETIME(6)` holding **UTC** (Java `Instant`). The JDBC URL forces the session time zone to UTC (`connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true`) and Docker MySQL runs with `--default-time-zone=+00:00`, so `CURRENT_TIMESTAMP(6)` defaults are UTC too. No `TIMESTAMP` type (2038 limit, implicit zone conversion). Local wall-clock times exist only in `availability_rules` (minutes from local midnight + charger `time_zone`); whole-day blocks also keep their local dates in `charger_blocked_periods.start_date`/`end_date` (`DATE`, V17) so they can follow a time zone change. |
| Audit columns | `created_at` (default `CURRENT_TIMESTAMP(6)`) and `updated_at` (`ON UPDATE CURRENT_TIMESTAMP(6)`) on every table, **except** the append-only tables `booking_status_history`, `admin_audit_logs`, `ledger_transactions`, `ledger_entries` and `reconciliation_runs`, which have only `created_at` because their rows are never changed. |
| Money | `DECIMAL(12,2)` for every amount (`*_amount`, `hourly_rate`, `minimum_price`), `DECIMAL(5,2)` for percentages, `CHAR(3)` ISO 4217 currency next to every amount. Java `BigDecimal`, HALF_UP rounding (BR-PAY-01). No `FLOAT`/`DOUBLE` anywhere (checked by a test). |
| Coordinates | `DECIMAL(9,6)` latitude/longitude. |
| Enumerations | `VARCHAR` codes guarded by `CHECK (... IN (...))` rather than MySQL `ENUM`, so new values are an additive `ALTER ... CHECK` and Hibernate maps them with `@Enumerated(STRING)`. Extensible lists that admins may grow are lookup tables (`roles`, `connector_types`, `amenities`). |
| Optimistic locking | `version BIGINT` on mutable aggregates: `users`, `host_profiles`, `chargers`, `commission_rules`, `system_settings`, `bookings`, `payments`, `refunds`, `host_earnings`. |
| JSON | Only for free-form, never-queried payloads: `notifications.payload` (must be a JSON object) and `admin_audit_logs.details`. |
| Migrations | Additive only. No `DROP`, `TRUNCATE`, destructive `ALTER` or data deletes. An applied migration is never edited; changes go into a new `V<n>__*.sql`. |

### 2.1 Partial unique constraints

MySQL has no `UNIQUE ... WHERE`. Where a rule says "only one *current/live* row", a `STORED` generated column is `1` for rows that count and `NULL` otherwise; a unique key over it ignores the `NULL` rows:

| Table | Generated column | Unique key | Rule |
|---|---|---|---|
| `vehicles` | `default_marker = IF(is_default AND deleted_at IS NULL, 1, NULL)` | `(user_id, default_marker)` | One live default vehicle per user |
| `vehicles` (V14) | `registration_marker = IF(deleted_at IS NULL, registration_number, NULL)` | `(user_id, registration_marker)` | A registration number once among a user's live vehicles |
| `charger_images` | `cover_marker = IF(is_cover, 1, NULL)` | `(charger_id, cover_marker)` | One cover photo per charger |
| `charger_pricing` | `current_marker = IF(effective_to IS NULL, 1, NULL)` | `(charger_id, current_marker)` | One current price per charger |
| `commission_rules` | `scope_key` + `current_marker` | `(scope_key, current_marker)` | One current rule per scope (global / host / charger) |

The application never writes these columns; JPA entities simply do not map them.

### 2.2 Composite foreign keys

`bookings` has `UNIQUE (id, charger_id)`. `reviews` and `conversations` reference `bookings (id, charger_id)`, so the database guarantees that their `charger_id` is the booking's charger (a review cannot be attached to another listing).

## 3. Migration files

| File | Tables |
|---|---|
| `V1__users_profiles_addresses_vehicles.sql` | `roles`, `users`, `user_roles`, `user_profiles`, `addresses`, `connector_types`, `vehicles`, `vehicle_connectors` |
| `V2__host_profiles_and_verification.sql` | `host_profiles`, `host_verifications` |
| `V3__charger_listings.sql` | `amenities`, `chargers`, `charger_connectors`, `charger_images`, `charger_amenities`, `charger_pricing`, `availability_rules`, `charger_blocked_periods` |
| `V4__commission_rules_and_system_settings.sql` | `commission_rules`, `system_settings` |
| `V5__bookings.sql` | `bookings`, `booking_holds`, `booking_status_history`, `booking_price_items` |
| `V6__payments_and_refunds.sql` | `payments`, `refunds` |
| `V7__host_earnings_and_payouts.sql` | `host_payouts`, `host_earnings` |
| `V8__reviews_messaging_notifications.sql` | `reviews`, `conversations`, `messages`, `notifications` |
| `V9__admin_audit_logs.sql` | `admin_audit_logs` |
| `V10__seed_reference_data.sql` | Reference rows only: 3 roles, 8 connector types, 10 amenities, the 12% global commission rule, 21 platform settings |
| `V11__cross_table_integrity.sql` | Fixes from the validation review (§12): booking vehicle must belong to the driver, booking length 30 min–24 h, payments/refunds/earnings in the booking's currency, payment-sourced earnings belong to the payment's booking, hold expiry after creation |
| `V12__auth_sessions_and_tokens.sql` | `auth_sessions`, `refresh_tokens`, `email_verification_tokens`, `password_reset_tokens`, `terms_acceptances` (authentication, §5.10) |
| `V13__user_profile_city.sql` | `user_profiles.city VARCHAR(100) NULL` (FR-PROF-01 profile city); no new keys or constraints |
| `V14__vehicle_management.sql` | `vehicles.variant`, `ac_charging_kw`, `dc_charging_kw` (`DECIMAL(6,2)`, checks `> 0`), `image_key`, generated `registration_marker` + `uk_vehicles_registration (user_id, registration_marker)` (a registration number is unique among one user's live vehicles) |
| `V16__charger_listing_management.sql` | Charger listing management (§5.3): `chargers.status` values become `DRAFT`, `SUBMITTED`, `UNDER_REVIEW`, `APPROVED`, `REJECTED`, `PUBLISHED`, `PAUSED`, `SUSPENDED`, `ARCHIVED` (data mapped `PENDING_APPROVAL` → `SUBMITTED`, `APPROVED` + published → `PUBLISHED`, `APPROVED` unpublished → `PAUSED`, `DELETED` → `ARCHIVED`); `deleted_at` renamed `archived_at`; `address_id`, `charger_type`, `power_kw`, `parking_type`, public coordinates become nullable for drafts; new `property_type`, `manufacturer`, `model`, `connector_count`, `parking_details`, `suspension_reason`; checks `ck_chargers_published` (published ⇔ `PUBLISHED`), `ck_chargers_archived`, `ck_chargers_suspended`, `ck_chargers_property_type`, `ck_chargers_connector_count`, `ck_chargers_complete` (listing fields required except in `DRAFT`/`ARCHIVED`), `ck_chargers_coordinates_paired` |
| `V17__charger_availability_management.sql` | Availability management (§5.3): `chargers.min_booking_minutes`, `max_booking_minutes`, `advance_booking_days`, `min_notice_minutes` (NULL = platform setting), `closed_from`, `closed_until` (NULL = until reopened), `closure_reason`; `charger_blocked_periods.block_type` (`BLOCKED`/`HOLIDAY`, default `BLOCKED`), `start_date`, `end_date`; checks `ck_chargers_min_booking`, `ck_chargers_max_booking`, `ck_chargers_booking_range`, `ck_chargers_advance_days`, `ck_chargers_min_notice`, `ck_chargers_closure`, `ck_charger_blocked_periods_type`, `ck_charger_blocked_periods_dates` |
| `V18__booking_engine.sql` | Booking engine (§5.5): `bookings.status` becomes `PENDING_PAYMENT`, `CONFIRMED`, `CANCELLED`, `IN_PROGRESS`, `COMPLETED`, `EXPIRED`, `REFUND_PENDING`, `REFUNDED`, `DISPUTED`; new `cancelled_by_role` (`DRIVER`/`HOST`/`ADMIN`); data mapped `CANCELLED_BY_x` → `CANCELLED` + role, `NO_SHOW` → `COMPLETED` (no `checked_in_at`), also in `booking_status_history.to_status`; checks `ck_bookings_status`, `ck_bookings_cancelled` replaced, `ck_bookings_cancelled_by` added |
| `V19__financial_transactions.sql` | Payments (§5.6, §5.11): `payments.captured_amount`, `captured_currency`, `last_checked_at`, `reconciled_at`, check `ck_payments_captured` (existing `SUCCEEDED` rows filled from `amount`); `refunds.retry_of_refund_id`; new `payment_webhook_events`, `ledger_transactions`, `ledger_entries`, `reconciliation_runs`, `reconciliation_issues` |
| `V15__host_onboarding.sql` | Host onboarding (§5.2): `host_profiles.status` values become `DRAFT`, `SUBMITTED`, `UNDER_REVIEW`, `VERIFIED`, `REJECTED`, `SUSPENDED` (data mapped `ONBOARDING` → `DRAFT`, `ACTIVE` → `VERIFIED`); new host columns `host_type`, `legal_name`, `gstin`, `address_id`, `agreement_version`, `submitted_at`, `reviewed_at`, `reviewed_by_user_id`, `rejection_reason`; `host_verifications.document_type`, `document_last4`, `document_content_type` and type `BUSINESS_REGISTRATION`; `terms_acceptances` type `HOST_AGREEMENT`; `uk_addresses_id_user` for the host-address composite FK |
| `db/dev-seed/R__dev_seed_data.sql` | **Development only** (dev profile): sample accounts, hosts, vehicles and chargers (§13) |

V19 adds 5 tables, 9 foreign keys, 10 check constraints and 19 indexes (43 tables, 81 foreign keys, 136 check constraints, 173 indexes). V18 adds one check constraint and one column (38 tables, 72 foreign keys, 126 check constraints, 154 indexes); the data mapping was verified by applying V1–V17, inserting one booking per old status, then V18. V17 adds 8 check constraints and no tables, keys or indexes (38 tables, 72 foreign keys, 125 check constraints, 154 indexes). V16 replaces three charger checks and adds five more (now 38 tables, 72 foreign keys, 117 check constraints, 154 indexes on MySQL 8.4; existing rows mapped as above, verified by applying V1–V15 plus the previous seed with a paused and a deleted listing, then V16). V15 adds 2 foreign keys, 1 unique key, 1 index and replaces/extends check constraints (now 38 tables, 72 foreign keys, 112 check constraints, 154 indexes on MySQL 8.4). V14 added one unique key and two check constraints (38 / 70 / 102). Totals after V12 (unchanged by V13): 38 tables, 70 foreign keys, 100 check constraints, 149 indexes (including PK/unique), as reported by `information_schema` on MySQL 8.4.13 (after V11: 33 / 65 / 91 / 132).

Requested-name mapping: *charger listings* → `chargers` (name kept from the architecture and the booking lock SQL), *charger images* → `charger_images`, *availability rules* → `availability_rules`, *blocked dates* → `charger_blocked_periods` (UTC ranges, not whole dates), *booking price breakdown* → `booking_price_items`, *system settings* → `system_settings`.

## 4. Entity-relationship diagram

A rendered copy is in [database-er-diagram.svg](database-er-diagram.svg). Columns shown are keys and the attributes that matter for relationships and rules; the SQL files list every column.

```mermaid
erDiagram
    roles ||--o{ user_roles : "granted as"
    users ||--o{ user_roles : has
    users ||--|| user_profiles : "has profile"
    users ||--o{ addresses : owns
    users ||--o{ vehicles : owns
    vehicles ||--|{ vehicle_connectors : supports
    connector_types ||--o{ vehicle_connectors : "type of"
    users ||--o| host_profiles : "becomes host"
    host_profiles ||--o{ host_verifications : "verified by"
    host_profiles ||--o{ chargers : lists
    addresses ||--o{ chargers : "located at"
    chargers ||--|{ charger_connectors : offers
    connector_types ||--o{ charger_connectors : "type of"
    chargers ||--o{ charger_images : shows
    chargers ||--o{ charger_amenities : has
    amenities ||--o{ charger_amenities : "listed in"
    chargers ||--|{ charger_pricing : "priced by"
    chargers ||--|{ availability_rules : "open during"
    chargers ||--o{ charger_blocked_periods : "blocked in"
    host_profiles ||--o{ commission_rules : "host override"
    chargers ||--o{ commission_rules : "charger override"
    chargers ||--o{ bookings : "booked as"
    users ||--o{ bookings : "books (driver)"
    vehicles ||--o{ bookings : "used in"
    charger_pricing ||--o{ bookings : "price snapshot"
    commission_rules ||--o{ bookings : "commission snapshot"
    bookings ||--o| booking_holds : "held by"
    bookings ||--|{ booking_status_history : logs
    bookings ||--|{ booking_price_items : "priced as"
    bookings ||--o{ payments : "paid by"
    payments ||--o{ refunds : "refunded by"
    host_profiles ||--o{ host_earnings : earns
    bookings ||--o{ host_earnings : generates
    payments ||--o| host_earnings : "credits"
    refunds ||--o| host_earnings : "debits"
    host_payouts ||--o{ host_earnings : settles
    host_profiles ||--o{ host_payouts : receives
    bookings ||--o| reviews : "reviewed in"
    chargers ||--o{ reviews : "rated by"
    chargers ||--o{ conversations : "discussed in"
    bookings ||--o| conversations : "discussed in"
    users ||--o{ conversations : participates
    conversations ||--o{ messages : contains
    users ||--o{ messages : sends
    users ||--o{ notifications : receives
    users ||--o{ admin_audit_logs : "acts in"
    users ||--o{ system_settings : "last updated"

    users {
        bigint id PK
        varchar email UK
        varchar status
        datetime email_verified_at
        datetime deleted_at
    }
    roles {
        bigint id PK
        varchar code UK
    }
    user_roles {
        bigint user_id PK,FK
        bigint role_id PK,FK
    }
    user_profiles {
        bigint user_id PK,FK
        varchar full_name
        varchar phone_e164
    }
    addresses {
        bigint id PK
        bigint user_id FK
        varchar address_type
        decimal latitude "exact, private"
        decimal longitude
        datetime deleted_at
    }
    connector_types {
        varchar code PK
        varchar current_type
    }
    vehicles {
        bigint id PK
        bigint user_id FK
        boolean is_default
        datetime deleted_at
    }
    vehicle_connectors {
        bigint vehicle_id PK,FK
        varchar connector_type PK,FK
    }
    host_profiles {
        bigint id PK
        bigint user_id FK,UK
        varchar host_type
        varchar status
        bigint address_id FK
        varbinary payout_account_number_enc
    }
    host_verifications {
        bigint id PK
        bigint host_profile_id FK
        varchar verification_type
        varchar status
        varchar document_type
        varchar document_last4
    }
    chargers {
        bigint id PK
        bigint host_profile_id FK
        bigint address_id FK
        varchar status
        boolean published
        decimal public_latitude "obfuscated"
        decimal public_longitude
        datetime deleted_at
    }
    charger_connectors {
        bigint id PK
        bigint charger_id FK
        varchar connector_type FK
    }
    charger_images {
        bigint id PK
        bigint charger_id FK
        varchar storage_key UK
        boolean is_cover
    }
    amenities {
        bigint id PK
        varchar code UK
    }
    charger_amenities {
        bigint charger_id PK,FK
        bigint amenity_id PK,FK
    }
    charger_pricing {
        bigint id PK
        bigint charger_id FK
        decimal hourly_rate
        decimal minimum_price
        datetime effective_to "NULL = current"
    }
    availability_rules {
        bigint id PK
        bigint charger_id FK
        tinyint day_of_week
        smallint start_minute
        smallint end_minute
    }
    charger_blocked_periods {
        bigint id PK
        bigint charger_id FK
        varchar block_type
        datetime start_at
        datetime end_at
        date start_date
        date end_date
    }
    commission_rules {
        bigint id PK
        varchar scope
        bigint host_profile_id FK
        bigint charger_id FK
        decimal rate_percent
    }
    system_settings {
        bigint id PK
        varchar setting_key UK
        varchar setting_value
    }
    bookings {
        bigint id PK
        char reference UK
        bigint charger_id FK
        bigint driver_user_id FK
        bigint vehicle_id FK
        bigint charger_pricing_id FK
        bigint commission_rule_id FK
        datetime start_at
        datetime end_at
        varchar status
        decimal total_amount
        varchar idempotency_key
    }
    booking_holds {
        bigint id PK
        bigint booking_id FK,UK
        datetime expires_at
        datetime released_at
    }
    booking_status_history {
        bigint id PK
        bigint booking_id FK
        varchar from_status
        varchar to_status
    }
    booking_price_items {
        bigint id PK
        bigint booking_id FK
        varchar item_type
        decimal amount
    }
    payments {
        bigint id PK
        bigint booking_id FK
        varchar provider_order_id UK
        varchar provider_payment_id UK
        decimal amount
        varchar status
    }
    refunds {
        bigint id PK
        bigint payment_id FK
        decimal amount
        varchar status
        varchar idempotency_key UK
    }
    host_earnings {
        bigint id PK
        bigint host_profile_id FK
        bigint booking_id FK
        bigint payment_id FK,UK
        bigint refund_id FK,UK
        bigint payout_id FK
        decimal gross_amount
        decimal commission_amount
        decimal net_amount
        varchar status
    }
    host_payouts {
        bigint id PK
        bigint host_profile_id FK
        decimal amount
        varchar external_reference
    }
    reviews {
        bigint id PK
        bigint booking_id FK,UK
        bigint charger_id FK
        tinyint rating
        varchar status
    }
    conversations {
        bigint id PK
        bigint charger_id FK
        bigint booking_id FK,UK
        bigint driver_user_id FK
        bigint host_user_id FK
    }
    messages {
        bigint id PK
        bigint conversation_id FK
        bigint sender_user_id FK
        datetime deleted_at
    }
    notifications {
        bigint id PK
        bigint user_id FK
        varchar channel
        varchar status
        varchar dedupe_key UK
    }
    admin_audit_logs {
        bigint id PK
        bigint actor_user_id FK
        varchar action
        varchar target_type
        bigint target_id
    }
```

## 5. Tables

### 5.1 Identity and accounts (V1)

| Table | Purpose | Key constraints and indexes |
|---|---|---|
| `roles` | Role lookup: `DRIVER`, `HOST`, `ADMIN` (seeded). | `uk_roles_code` |
| `users` | Login identity: lowercase email, BCrypt hash, status (`PENDING_VERIFICATION`, `ACTIVE`, `SUSPENDED`, `DELETED`), verification time, `token_version`, lockout counters. | `uk_users_email` (case-insensitive); `ck_users_deleted`: status `DELETED` ⇔ `deleted_at` set |
| `user_roles` | Roles held by a user. DRIVER on registration, HOST on onboarding, ADMIN only by an admin or bootstrap (BR-ACC-04). `granted_by_user_id` records who granted it. | PK `(user_id, role_id)`, `ix_user_roles_role` |
| `user_profiles` | 1:1 personal details: full name, E.164 phone (+ verification time), avatar key, locale, city (V13). Separated from `users` so authentication reads stay small and personal data is isolated for anonymisation. | PK = `user_id`; `ck_user_profiles_phone` (E.164 format) |
| `addresses` | Postal addresses owned by a user: `HOME`, `BILLING` or `CHARGER_SITE`. Holds the **exact** coordinates (private, BR-PRIV-01). Several chargers may share one address (BR-CHG-09). | `ix_addresses_user`; coordinate range check |
| `connector_types` | Plug standards (BR-CHG-03): `TYPE_1`, `TYPE_2`, `CCS1`, `CCS2`, `CHADEMO`, `GB_T`, `NACS`, `DOMESTIC_SOCKET`. | PK `code` |
| `vehicles` | A driver's EVs: make (API `manufacturer`), model, variant (V14), nickname, year, battery kWh, AC/DC charging kW (V14), private registration number, image key (V14); soft-deleted so old bookings keep their reference. | One live default per user (§2.1); registration unique per user among live vehicles (V14); year, battery and charging power checks |
| `vehicle_connectors` | Connector types a vehicle accepts (≥ 1, enforced by the service). | PK `(vehicle_id, connector_type)`; FK to `connector_types` |

### 5.2 Hosts (V2)

| Table | Purpose | Key constraints and indexes |
|---|---|---|
| `host_profiles` | Host of a user (one per user) and its onboarding state (V15): `host_type` (`INDIVIDUAL`, `BUSINESS`), display name, bio, business `legal_name` and optional `gstin` (BUSINESS only), `address_id` (one of the host's own addresses), status (`DRAFT` → `SUBMITTED` → `UNDER_REVIEW` → `VERIFIED` / `REJECTED`; `VERIFIED` ⇄ `SUSPENDED`), Host Agreement version and time, submission and review times, reviewer, rejection reason; `activated_at` = first verification. Payout account: the number is stored only as AES-256-GCM ciphertext (`VARBINARY`, bound to the row) plus `last4` for display (NFR-08). | `uk_host_profiles_user`; `fk_host_profiles_address (address_id, user_id)` → `addresses (id, user_id)`; submitted/review/verified states need the agreement; `VERIFIED` needs `activated_at`; `REJECTED` needs a reason; business fields only for BUSINESS; GSTIN pattern (case-sensitive `REGEXP_LIKE … 'c'`); ciphertext needs `last4`; `SUSPENDED` ⇔ `suspended_at`; queue index `(status, submitted_at)` |
| `host_verifications` | One row per verification check (`PHONE`, `IDENTITY`, `ADDRESS_PROOF`, `BUSINESS_REGISTRATION`, `BANK_ACCOUNT`) with review outcome. Documents keep only `document_type` and `document_last4`; the file is AES-256-GCM encrypted in `STORAGE_DIR` under `document_storage_key` (with `document_content_type`) and deleted after the admin decision (both columns then NULL). MVP: manual admin review; provider KYC later (FE-05) fills `provider` / `provider_reference`. | `uk_host_verifications_provider_ref`; rejection needs a reason; key ⇔ content type; content type PDF/JPEG/PNG; last 4 = 4 upper-case letters/digits; review queue index `(status, submitted_at)` |

### 5.3 Charger listings (V3)

| Table | Purpose | Key constraints and indexes |
|---|---|---|
| `amenities` | Fixed amenity list (seeded, 10 rows); retired by `active = FALSE`, never deleted. | `uk_amenities_code` |
| `chargers` | The listing (V16): host, site address (a private CHARGER_SITE row per listing), name (`title`), description, `property_type`, specs (AC/DC, kW, manufacturer, model, `connector_count`, tethered cable), parking type and public `parking_details`, private access instructions, house rules, IANA `time_zone` (default `Asia/Kolkata`; availability is interpreted in it), per-listing booking rules and temporary closure (V17, NULL = platform default / open), **public obfuscated coordinates** (200–500 m random offset, fixed until the exact location changes), workflow `DRAFT` → `SUBMITTED` → `UNDER_REVIEW` → `APPROVED`/`REJECTED`; `APPROVED` → `PUBLISHED` ⇄ `PAUSED`; `SUSPENDED`; `ARCHIVED`; `published` mirrors `PUBLISHED`; reviewer, rejection/suspension reasons, cached rating. | `ck_chargers_published`: published ⇔ `PUBLISHED` (BR-CHG-02/07); `ARCHIVED` ⇔ `archived_at`; rejection and suspension need a reason; `ck_chargers_complete`: listing fields required except for `DRAFT`/`ARCHIVED`; `ix_chargers_discovery (status, published, public_latitude, public_longitude)` for map search; `ix_chargers_review_queue` for the admin approval queue |
| `charger_connectors` | Connectors offered, optional per-connector max kW. | `uk_charger_connectors (charger_id, connector_type)`; `ix_charger_connectors_type` for the connector filter |
| `charger_images` | Photos: storage key (re-encoded JPEG, EXIF stripped), size, order, cover flag. | `uk_charger_images_storage_key`; one cover per charger |
| `charger_amenities` | Amenities of a charger. | PK `(charger_id, amenity_id)`; reverse index for the amenity filter |
| `charger_pricing` | **Price history.** Hourly rate, optional minimum price, currency, effective period. A price change closes the current row and inserts a new one, so bookings keep the price they were made with (BR-CHG-06, BR-BOOK-08). | One current row per charger (§2.1); `hourly_rate > 0`, `minimum_price >= 0` |
| `availability_rules` | Weekly windows in the charger's local time zone: ISO day of week (1 = Monday) and `start_minute`/`end_minute` from local midnight (0–1440, multiples of 30, so 24:00 is representable – `LocalTime` cannot hold it). | `uk_availability_rules_start`; range/step checks. Non-overlap of windows on one day is validated by the service (MySQL cannot express it). |
| `charger_blocked_periods` | Host-blocked ranges as UTC instants (end exclusive), typed `BLOCKED` or `HOLIDAY` (V17). Whole-day blocks also store their local `start_date`/`end_date` (inclusive) and are re-derived when the listing's time zone changes. | `end_at > start_at`; type check; dates both or neither, `end_date >= start_date`; `ix_charger_blocked_periods_range (charger_id, start_at, end_at)`. No overlap with bookings (BR-AVL-05) is checked by the service under the charger row lock |

### 5.4 Commission and settings (V4)

| Table | Purpose | Key constraints and indexes |
|---|---|---|
| `commission_rules` | Commission rate history with scope `GLOBAL`, `HOST` or `CHARGER` (most specific current rule wins; only GLOBAL is used in the MVP). Seeded: GLOBAL 12.00% from 2026-01-01. Rows are not edited once a booking references them: a change closes the rule and inserts a new one. | Scope/foreign-key consistency check; rate 0–100; one current rule per scope (§2.1) |
| `system_settings` | Admin-editable typed key/value settings (FR-ADM-08), seeded with the decided defaults (hold 10 min, 30-min slots, 30 min–12 h duration, 30-min lead time, 30-day horizon, refund 24 h/2 h/50%, 7-day earnings hold, review windows, lockout, host charger limit, search radius). Commission is **not** a setting: it lives in `commission_rules`. The platform currency stays an environment variable (`PLATFORM_CURRENCY`). | `uk_system_settings_key`; key format and value type checks |

### 5.5 Bookings (V5)

| Table | Purpose | Key constraints and indexes |
|---|---|---|
| `bookings` | Time-based reservation of a charger by a driver: reference `EVS-XXXXXX`, vehicle and connector used (with label/plate snapshot), UTC `start_at`/`end_at` (end exclusive), status (BR-BOOK-01), `total_amount` + currency calculated by the backend, references to the immutable price and commission rows used, cancellation-policy snapshot (thresholds and percentage, BR-CANC-01), client `idempotency_key`, check-in/completion/cancellation details. | `uk_bookings_reference` (format check excludes 0/O/1/I); `uk_bookings_idempotency (driver_user_id, idempotency_key)`; times on :00/:30 and `end_at > start_at`; `CANCELLED` needs `cancelled_at`, active and expired bookings must not have it, `cancelled_at` ⇔ `cancelled_by_role` (V18); `ix_bookings_overlap (charger_id, status, start_at, end_at)`; job indexes `(status, start_at)`, `(status, end_at)`; driver history `(driver_user_id, start_at)` |
| `booking_holds` | The unpaid **payment hold** of a `PENDING_PAYMENT` booking (10 min, BR-BOOK-06): `expires_at`, and `released_at` + `release_reason` (`CONFIRMED`, `EXPIRED`, `CANCELLED`). | One hold per booking; release time ⇔ reason; `ix_booking_holds_expiry (released_at, expires_at)` for the expiry job |
| `booking_status_history` | Append-only log of every transition with actor type (`DRIVER`, `HOST`, `ADMIN`, `SYSTEM`), user and reason (BR-BOOK-10). | `from_status <> to_status`; `(booking_id, created_at)` |
| `booking_price_items` | Driver-facing breakdown lines: `TIME_CHARGE` (hours × rate) and optional `MINIMUM_PRICE_ADJUSTMENT`. Their sum equals `bookings.total_amount` (BR-PAY-02). New line types (fees, taxes, discounts) are an additive check change. | `uk_booking_price_items_type (booking_id, item_type)`; non-negative amounts |

**Overlap check** used under the charger row lock (architecture §7.3), adapted to the holds table:

```sql
SELECT COUNT(*) FROM bookings b
 WHERE b.charger_id = :chargerId
   AND b.start_at < :newEnd AND b.end_at > :newStart
   AND ( b.status IN ('CONFIRMED', 'IN_PROGRESS', 'DISPUTED')
         OR (b.status = 'PENDING_PAYMENT'
             AND EXISTS (SELECT 1 FROM booking_holds h
                          WHERE h.booking_id = b.id AND h.released_at IS NULL AND h.expires_at > :now)) );
```

The database cannot express "no overlapping ranges", so overlap prevention remains the transactional lock described in architecture §7.3 / BR-BOOK-05; `ix_bookings_overlap` makes the check an index range scan (verified with `EXPLAIN` in the test).

### 5.6 Payments and refunds (V6)

| Table | Purpose | Key constraints and indexes |
|---|---|---|
| `payments` | One row per provider order/payment attempt for a booking: provider (`RAZORPAY`, `FAKE` in dev/test), order and payment ids, amount, currency, status (`CREATED`, `SUCCEEDED`, `FAILED`, `FLAGGED` for amount mismatch), method, and **how success was verified** (`CLIENT_SIGNATURE`, `WEBHOOK`, `API_FETCH`). | `uk_payments_order`, `uk_payments_payment` (per provider), `uk_payments_idempotency`; `SUCCEEDED`/`FLAGGED` require provider payment id + verification time + source (BR-PAY-05); `amount > 0`; reconciliation index `(status, created_at)` |
| `refunds` | Refunds against a payment: amount, policy percentage, reason code, status (`PENDING`, `PROCESSING`, `SUCCEEDED`, `FAILED`), provider refund id, idempotency key sent to the provider (BR-REF-03), requester. | `uk_refunds_idempotency`; `uk_refunds_provider_ref (payment_id, provider_refund_id)`; `amount > 0`; final states need `processed_at`. The cap "refunds ≤ amount paid" (BR-REF-02) spans rows and is enforced by the refund service under a lock. |

### 5.7 Host earnings and payouts (V7)

| Table | Purpose | Key constraints and indexes |
|---|---|---|
| `host_earnings` | Earnings ledger. A `BOOKING_PAYMENT` entry must point to a verified payment, a `REFUND_ADJUSTMENT` entry (negative) to a refund, so earnings can only come from financial transactions (BR-EARN-02). Stores gross, commission rate, commission and net. Status `PENDING`, `AVAILABLE`, `ON_HOLD` (open issue), `PAID_OUT`, `REVERSED`. | `net_amount = gross_amount - commission_amount` (check); one entry per payment and per refund (unique); entry type ⇔ source and sign; `PAID_OUT` ⇔ `payout_id`; `(host_profile_id, status, available_at)` |
| `host_payouts` | Manual payouts recorded by an admin (MVP): amount, method (`BANK_TRANSFER`, `UPI`), external transfer reference, paid time, recorder. | `uk_host_payouts_reference (host_profile_id, external_reference)`; `amount > 0` |

`host_earnings.booking_id` and `host_profile_id` are derivable through the payment/refund, but are stored for the host dashboard queries; the earnings service sets them from the booking and its charger in the same transaction.

### 5.8 Reviews, messaging, notifications (V8)

| Table | Purpose | Key constraints and indexes |
|---|---|---|
| `reviews` | One review per completed booking (BR-REV-01): rating 1–5, comment, status `VISIBLE`/`HIDDEN` (admin moderation keeps the row), edit time. | `uk_reviews_booking`; composite FK to `bookings (id, charger_id)`; `HIDDEN` ⇔ `hidden_at`; `(charger_id, status, created_at)` for listing pages |
| `conversations` | Two-party thread between a driver and a host about a charger, optionally tied to a booking (one per booking). Per-party read markers. | `uk_conversations_booking`; composite FK to `bookings (id, charger_id)`; parties differ; inbox indexes per party |
| `messages` | Plain-text messages; soft deletion (`deleted_at`, body blanked). | `(conversation_id, created_at)` |
| `notifications` | Transactional outbox and in-app list (architecture §10): channel `EMAIL`/`IN_APP`, template, JSON payload (ids and minimal data only, BR-PRIV-06), retry state, `read_at`, optional `dedupe_key`. | `uk_notifications_dedupe`; payload must be a JSON object; `(status, next_attempt_at)` for the sender job; `(user_id, channel, read_at, created_at)` for the bell list |

Messaging is not in the MVP feature list (business-requirements.md); the tables exist because they were requested for the initial schema, and the module is built when the feature is scheduled.

### 5.9 Admin audit (V9)

| Table | Purpose | Key constraints and indexes |
|---|---|---|
| `admin_audit_logs` | Append-only record of admin and security-relevant actions (BR-ADM-01): actor (NULL = system), action code, target type/id, reason, JSON before/after details (never secrets or payment data), request id, IP. | Action format check; indexes by target, actor and action, each with time |

### 5.10 Authentication (V12)

All tokens are 256-bit random values; only their SHA-256 hex digest is stored (`token_hash`, `VARCHAR(64)` ASCII binary, unique, `CHECK` lower-case hex). The raw value exists only in the browser cookie or the emailed link. Rows reference `users` with `ON DELETE CASCADE` (non-financial, removable with the account) except `terms_acceptances` (`RESTRICT`, legal record).

| Table | Purpose | Key constraints and indexes |
|---|---|---|
| `auth_sessions` | One row per login (a refresh-token family): user, last use, IP, user agent, `revoked_at` + `revoke_reason` (`LOGOUT`, `LOGOUT_ALL`, `REUSE_DETECTED`, `PASSWORD_CHANGED`, `PASSWORD_RESET`, `ACCOUNT_DEACTIVATED`). Access tokens carry the session id (`sid`), so revoking a session also rejects its access tokens on the next request. | `ck_auth_sessions_revoked` (time ⇔ reason), `ix_auth_sessions_user (user_id, revoked_at)`, `ix_auth_sessions_cleanup` |
| `refresh_tokens` | Rotating refresh tokens of a session; `used_at` is set when exchanged. A used token presented again revokes the session (theft detection). Expiry 14 days from issue. | `uk_refresh_tokens_hash`, `ix_refresh_tokens_session`, `ix_refresh_tokens_expires`, `expires_at > created_at` |
| `email_verification_tokens` | Single-use verification links (24 h), with the email address they were sent to (a later email change invalidates them). | `uk_…_hash`, `ix_…_user (user_id, created_at)` for the 5-per-hour limit, `ix_…_expires` |
| `password_reset_tokens` | Single-use reset links (30 min), requesting IP. Issuing a new one invalidates older ones. | `uk_…_hash`, `ix_…_user (user_id, created_at)`, `ix_…_expires` |
| `terms_acceptances` | Append-only evidence of accepting a version of the Terms of Service / Privacy Policy at registration (FR-AUTH-01), with time and IP. | `uk_terms_acceptances_doc (user_id, document_type, document_version)`, type check |

Login lockout uses the existing `users.failed_login_count` / `login_locked_until` columns and the `auth.max_failed_logins` / `auth.lockout_minutes` settings (V10). Expired tokens and ended sessions are deleted daily by `AuthTokenCleanupJob` (7 days after expiry; sessions 21 days after their end).

### 5.11 Financial transactions (V19)

| Table | Purpose | Key constraints and indexes |
|---|---|---|
| `payment_webhook_events` | Every signed provider event once: type, provider ids, SHA-256 of the body (never the body), status (`RECEIVED`, `PROCESSED`, `IGNORED`, `FAILED`), number of deliveries. | `uk_payment_webhook_events_event (provider, event_id)` (BR-PAY-06) |
| `ledger_transactions` | Append-only journal: `PAYMENT_CAPTURED`, `REFUND_COMPLETED`, `HOST_PAYOUT`. | One transaction per payment, refund and payout (unique); type ⇔ source check |
| `ledger_entries` | Debit and credit lines of a transaction in `PROVIDER_CLEARING`, `HOST_PAYABLE`, `PLATFORM_COMMISSION`, `DRIVER_REFUNDABLE`, `PLATFORM_BANK`. | One line per account and transaction; `amount > 0`; host only and always on `HOST_PAYABLE`. Debits = credits spans rows: checked before writing and by reconciliation |
| `reconciliation_runs` | One row per finished run with its counts. | – |
| `reconciliation_issues` | Differences a person must look at: `AMOUNT_MISMATCH`, `DUPLICATE_CAPTURE`, `UNKNOWN_REFUND`, `PROVIDER_MISMATCH`, `REFUND_FAILED`, `LEDGER_MISMATCH`, `BOOKING_NOT_PAID`. | One open issue per type and subject (`open_marker`); `RESOLVED` needs time, admin and note |

`payments.status = FAILED` means the last attempt failed; the order can still be paid. `refunds.retry_of_refund_id` points to the `FAILED` refund that an admin retried.

## 6. Referential integrity and deletion

| Policy | Where |
|---|---|
| **No hard deletes of business data.** Users, vehicles, addresses and messages are soft-deleted (`deleted_at`, plus status `DELETED` for users, enforced by checks); chargers are archived (status `ARCHIVED` + `archived_at`, V16). Reviews are hidden, amenities and connector types deactivated. | All business tables |
| **Financial and historical rows are never deleted or cascaded:** every FK on `bookings`, `booking_*`, `payments`, `refunds`, `host_earnings`, `host_payouts`, `reviews`, `charger_pricing`, `commission_rules` and `admin_audit_logs` is `ON DELETE RESTRICT` (checked by a test). | Ledger and history |
| `ON DELETE CASCADE` only for pure composition children that have no meaning without the parent and are not referenced elsewhere: `user_roles`, `user_profiles`, `vehicle_connectors`, `charger_connectors`, `charger_images`, `charger_amenities`, `availability_rules`, `charger_blocked_periods`. Because parents are soft-deleted, these cascades fire only in tests or manual maintenance. | Child tables |
| User deletion (NFR-09) = anonymisation: status `DELETED`, `deleted_at`, email replaced with a unique placeholder, password hash and profile personal fields cleared, addresses and vehicles soft-deleted. Bookings, payments and reviews keep pointing at the row. | `users`, `user_profiles` |
| Immutable rows by convention: `charger_pricing` and `commission_rules` once referenced, `booking_status_history`, `admin_audit_logs`, `PAID_OUT` earnings. In production the application user can additionally be denied `UPDATE, DELETE` on `admin_audit_logs` and `booking_status_history`. No triggers are used (they would need extra privileges with binary logging and hide logic from the code). | – |

**Enforced in the database:** keys, uniqueness (including the partial uniques in §2.1), allowed status/enum values, status ⇔ timestamp consistency, money signs, earnings arithmetic, slot alignment, time ranges and booking length (30 min–24 h), booking vehicle owned by the driver, one currency per booking across payments/refunds/earnings, formats (booking reference, phone, currency, country).
**Enforced in services (cannot be expressed in MySQL without triggers):** booking overlap (lock + query), non-overlapping weekly windows, refund cap per payment, price items summing to the total, discoverability (BR-CHG-07 spans users, host profiles and chargers), state-machine transition order.

## 7. Seed data (V10)

Only lookup values and the decided defaults, never users or business data. The first admin is created by `ADMIN_BOOTSTRAP_EMAIL` in the auth phase.

| Data | Values |
|---|---|
| `roles` | DRIVER, HOST, ADMIN |
| `connector_types` | TYPE_1, TYPE_2, CCS1, CCS2, CHADEMO, GB_T, NACS, DOMESTIC_SOCKET |
| `amenities` | COVERED_PARKING, WELL_LIT, CCTV, SECURITY_GUARD, RESTROOM, WIFI, SEATING_AREA, DRINKING_WATER, FOOD_NEARBY, WHEELCHAIR_ACCESSIBLE |
| `commission_rules` | GLOBAL 12.00% effective 2026-01-01 |
| `system_settings` | `booking.hold_minutes` 10, `booking.slot_minutes` 30, `booking.min_duration_minutes` 30, `booking.max_duration_minutes` 720, `booking.min_lead_minutes` 30, `booking.horizon_days` 30, `booking.max_pending_per_driver` 3, `booking.max_overlapping_confirmed` 2, `cancellation.full_refund_min_hours` 24, `cancellation.partial_refund_min_hours` 2, `cancellation.partial_refund_percent` 50.00, `session.checkin_open_minutes` 15, `session.auto_complete_minutes` 60, `earnings.hold_days` 7, `review.window_days` 14, `review.edit_hours` 48, `host.max_chargers` 20, `auth.max_failed_logins` 5, `auth.lockout_minutes` 15, `search.default_radius_km` 10, `search.max_radius_km` 50 |

## 8. Operations

- **Applying:** migrations run automatically when the backend starts (`spring.flyway.enabled=true`). They need only the normal application privileges on the `evshare` schema (no `SUPER`, no triggers or stored routines); verified by running them as the non-root `evshare` user.
- **Time zone:** keep the JDBC URL flags from `.env.example`. If a MySQL client other than the app inserts rows, set `SET time_zone = '+00:00'` first.
- **Changing the schema:** add `V11__<description>.sql`. Never edit or delete an applied migration (Flyway validates checksums at startup). Prefer additive changes; a column that is no longer used stays until a planned, documented clean-up release.
- **Backups:** nightly `mysqldump --single-transaction` (architecture §15.2) covers everything; the schema holds no files (images live in `STORAGE_DIR`).

## 9. Differences from the planned design in architecture.md §4

| Architecture plan | Implemented | Reason |
|---|---|---|
| `bookings.hold_expires_at` | Separate `booking_holds` table | Requested table; keeps hold lifecycle (release reason/time) out of the booking row. Overlap query updated (§5.5) and architecture §7.3 note added. |
| `payment_transactions` (type PAYMENT/REFUND) | `payments` + `refunds` | Requested tables; refunds always reference the payment they reverse, so the cap and provider idempotency are per payment. |
| `earning_entries`, `payouts` | `host_earnings`, `host_payouts`; uniqueness per payment / per refund instead of `(booking_id, entry_type)` | Supports several refund adjustments per booking (BR-EARN-05). |
| Price and rate columns on `chargers`; price/commission snapshot columns on `bookings` | `charger_pricing` and `commission_rules` history tables referenced by bookings, plus `booking_price_items` | Requested tables; immutable referenced rows are the snapshot. The cancellation policy is still snapshotted in booking columns because settings are mutable. |
| `charger_photos`, `availability_windows`, `availability_blocks`, `platform_settings`, `audit_logs` | `charger_images`, `availability_rules`, `charger_blocked_periods`, `system_settings`, `admin_audit_logs` | Names from the schema request. |
| Address fields and exact coordinates on `chargers` | `addresses` table referenced by `chargers` | Requested table; isolates private location data. |
| Roles as computed authorities only | `roles` + `user_roles` tables | Requested; DRIVER/HOST/ADMIN rows are still checked together with account and host status at runtime. |
| – | Added `user_profiles`, `host_verifications`, `connector_types`, `amenities`, `conversations`, `messages` | Requested tables / normalisation of lookups. |

## 10. Tables deferred to later phases

These belong to a module's own migration when it is implemented, so they can be designed together with the code that uses them (the authentication tables were added in V12, §5.10):

| Table | Phase |
|---|---|
| `issues` (booking problem reports) | Session completion / support |
| `review_reports` | Reviews moderation |

## 11. Validation

`backend/src/test/java/com/evshare/database/SchemaMigrationIT.java` applies all migrations to MySQL 8.4 in Testcontainers and checks (32 tests): migrations V1–V19 succeed in order and no repeatable (dev seed) migration ran; exactly the 43 tables exist (33 before V12, 38 before V19), all InnoDB/`utf8mb4_0900_ai_ci`; timestamps are `DATETIME(6)` and present per §2; no floating-point columns and all amounts `DECIMAL(12,2)`; no cascading deletes on financial tables; the overlap query can use `ix_bookings_overlap`; seed data; a complete booking → hold → price items → payment → earnings → refund adjustment → payout → review → conversation → notification → audit graph is accepted; and that the database rejects case-insensitive duplicate emails, inconsistent soft deletes, a second default vehicle, unknown connectors, publishing unapproved chargers, a second current price or commission rule, off-grid availability, malformed or ambiguous booking references, off-grid or reversed booking times, duplicate idempotency keys, cancelled bookings without a timestamp, reviews for another charger or rating 6 or a second review, unverified successful payments, non-positive amounts, unknown providers, unbalanced or unsourced earnings, `PAID_OUT` without payout, hold release without reason, duplicate holds, hard deletes of referenced chargers/users, malformed phones and non-object JSON payloads, and (V11) a booking with another user's vehicle, bookings over 24 h, payments/refunds in a different currency, an earning linked to another booking's payment and a hold that expires before it was created, and (V14) non-positive charging power and a duplicate registration number among one user's live vehicles, and (V15) unknown host statuses, submission without agreement, rejection without reason, business fields on individual hosts, lower-case GSTIN, ciphertext without last 4, a host address owned by another user, 5-character document suffixes and file keys without an allowed content type, and (V16) published flags on non-PUBLISHED listings, old status values, incomplete non-draft listings, archiving without a timestamp, suspension without a reason, unknown property types and zero connectors, and (V17) off-grid or out-of-range booking rules, a closure reason without a closure, a closure ending before it starts, unknown block types and half-set or reversed block dates, and (V18) old booking statuses and a cancellation without or with an unknown `cancelled_by_role`, and (V19) ledger rows without a matching source, without a host on `HOST_PAYABLE` or with a non-positive amount.

`DevSeedDataIT.java` (7 tests) starts the application with the `dev` profile on a clean MySQL 8.4 and checks that the seed runs last as a repeatable migration, the documented passwords match the stored BCrypt hashes, roles per account, vehicles with connectors, the four chargers' workflow states, that exactly the two approved chargers are discoverable with price, availability and connectors, and that executing the seed script again changes no row count.

The migrations were also applied by the running application (`java -jar`) to a standalone MySQL 8.4.7 server as the non-root `evshare` user (second start: "Schema is up to date"), and the ten SQL files were applied in order to MySQL 8.0.46 with the `mysql` client to confirm 8.0 compatibility (33 tables, 21 settings, no errors).

## 12. Validation review (2026-12-06)

All migrations were re-read and checked against `information_schema` on a migrated MySQL 8.4.7 database.

| Area | Result |
|---|---|
| Migrations | 11 versioned files, contiguous versions `V1`–`V11`, each additive (only `CREATE TABLE`, `ALTER TABLE ... ADD`, `INSERT`). Applied migrations are not edited: the fixes below went into the new `V11`. |
| Ordering | Flyway sorts versions numerically (V10 and V11 run after V9). Every table is created after the tables it references (V1 users → V2 hosts → V3 chargers → V4 commission/settings → V5 bookings → V6 payments → V7 earnings → V8 engagement → V9 audit → V10 reference rows → V11 constraints). The dev seed is a repeatable migration, which Flyway always runs after all versioned ones. Verified by the expected-order assertion in `SchemaMigrationIT`. |
| Foreign keys | Every `*_id` column has a foreign key except deliberate ones: provider ids (`provider_order_id`, `provider_payment_id`, `provider_refund_id`), `admin_audit_logs.target_id` (polymorphic with `target_type`) and `request_id`. Delete rules: RESTRICT everywhere except the composition children listed in §6. **Gaps fixed in V11:** a booking could reference a vehicle of another user; payments, refunds and earnings could carry a currency different from their booking; a payment-sourced earning could point to a different booking than its payment. |
| Indexes | Every foreign key has a supporting index (InnoDB requires it). No index is a left prefix of another non-unique index (checked by query). Query paths covered: discovery, connector and amenity filters, overlap check, job scans (hold expiry, status/start, status/end, outbox, reconciliation), owner lists, admin queues. |
| Unique constraints | Natural keys (email, role/amenity/setting codes, booking reference, storage keys), idempotency keys (booking per driver, payment, refund), provider ids (per provider / per payment), one-per-parent rules (host profile per user, hold/review/conversation per booking, earning per payment and per refund) and the partial uniques in §2.1. |
| Money precision | All 12 amount columns are `DECIMAL(12,2)` (max 9,999,999,999.99); percentages `DECIMAL(5,2)` with 0–100 checks; quantity `DECIMAL(10,2)`; no `FLOAT`/`DOUBLE`. Sign checks: amounts > 0 on bookings, payments, refunds, payouts; earnings positive for payments, negative for refund adjustments, `net = gross − commission`. |
| Timestamps | All instants `DATETIME(6)` (UTC by connection settings); no `TIMESTAMP`/`DATE`/`TIME` columns; `created_at`/`updated_at` are `NOT NULL` with defaults on all tables, append-only logs have `created_at` only. **Added in V11:** a hold must expire after it is created. |
| Booking constraints | Reference format; 30-minute alignment; `end_at > start_at`; **length 30 min–24 h (V11)**; status set; cancellation timestamp consistency; completion timestamp; policy snapshot ranges; per-driver idempotency; price and commission snapshots by FK; **vehicle owned by the driver (V11)**; one hold, one review, one conversation per booking. Overlap prevention stays transactional (architecture §7.3). |

## 13. Development seed data

`backend/src/main/resources/db/dev-seed/R__dev_seed_data.sql` is a Flyway **repeatable** migration on the extra location `classpath:db/dev-seed`, which only `application-dev.yml` adds. `application-prod.yml` pins `spring.flyway.locations` to `classpath:db/migration`, and the `test` profile uses the default (schema only), so the seed can never reach production or the schema tests. Every statement inserts only rows that are missing (looked up by email, title, registration and so on), so re-running it is harmless and never overwrites data changed through the app. Flyway re-runs it automatically when the file changes. To start a dev database without it, set `SPRING_FLYWAY_LOCATIONS=classpath:db/migration`; to reset, drop and recreate the dev database.

**Temporary development credentials.** These are fictional, for local development only, and must never be used in any deployed environment. Emails use the reserved `.test` domain, so no mail can be delivered to them.

| Account | Email | Password | Roles |
|---|---|---|---|
| Administrator | `admin@evshare.test` | `EvShareDev-Admin-2026!` | ADMIN, DRIVER |
| Driver 1 (Asha) | `driver1@evshare.test` | `EvShareDev-Driver-2026!` | DRIVER |
| Driver 2 (Rohan) | `driver2@evshare.test` | `EvShareDev-Driver-2026!` | DRIVER |
| Host 1 (Priya) | `host1@evshare.test` | `EvShareDev-Host-2026!` | DRIVER, HOST |
| Host 2 (Vikram) | `host2@evshare.test` | `EvShareDev-Host-2026!` | DRIVER, HOST |

Passwords are stored as BCrypt (cost 10, `$2a$` format) hashes. The auth phase must verify with a BCrypt encoder (for example `BCryptPasswordEncoder`, or `DelegatingPasswordEncoder` with BCrypt as the default for un-prefixed hashes). All accounts are `ACTIVE` with verified email and phone (fictional `+9190000000xx` numbers).

| Data | Content |
|---|---|
| Host profiles | Both hosts `VERIFIED` (`ACTIVE` before V15), Host Agreement version `2026-12-01` recorded, approved `PHONE` verification. Payout holder/bank/last 4 only; no account number (needs the encryption key), so their onboarding shows the payout step incomplete. |
| Addresses | 3 fictional charger sites: Indiranagar (Bengaluru), Koregaon Park (Pune), Whitefield (Bengaluru) |
| Chargers | `DEV Indiranagar driveway Type 2 (7.4 kW)` – host 1, AC, `PUBLISHED`, ₹80/h · `DEV Indiranagar 3.3 kW socket` – host 1, same address, `SUBMITTED`, ₹50/h · `DEV Koregaon Park DC fast charger (30 kW)` – host 2, DC, `PUBLISHED`, ₹350/h with ₹200 minimum · `DEV Whitefield garage Type 2 (11 kW)` – host 2, `DRAFT`, ₹100/h |
| Connectors | TYPE_2 (7.4 kW); DOMESTIC_SOCKET (3.3 kW); CCS2 (30 kW) + CHADEMO (25 kW); TYPE_2 (11 kW) |
| Amenities | 8 links (well lit, CCTV, covered parking, security guard, restroom, food nearby) |
| Availability | 26 weekly rules (Asia/Kolkata): Indiranagar Type 2 Mon–Fri 18:00–24:00 and Sat–Sun 08:00–22:00; socket daily 09:00–18:00; Koregaon Park daily 06:00–23:00; Whitefield Mon–Fri 08:00–20:00 |
| Vehicles | Driver 1: Tata Nexon EV (CCS2, Type 2, default). Driver 2: Tata Tiago EV (CCS2, Type 2, domestic socket, default) and Hyundai Kona Electric (CCS2, Type 2). Host 1: MG Comet EV (Type 2), showing a host who also drives. |

No bookings, payments or reviews are seeded: they must be created through the application flows once those modules exist, so that prices and payment verification follow the real rules.

**Clean-database verification (2026-12-06):** on an empty MySQL 8.4.7 database the packaged app with the `dev` profile applied 12 migrations (V1–V11 + seed), and a second start reported "Schema is up to date". With the `prod` profile on another empty database it applied 11 migrations and created no users and no repeatable-migration row. V11 and the seed (run twice) also applied cleanly on MySQL 8.0.46.
