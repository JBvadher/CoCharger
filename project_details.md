# EVShare – Project Details

EVShare is a peer-to-peer EV charger sharing and booking marketplace connecting **EV Drivers**, **Charger Hosts** and **Admins** (reference model: https://co-charger.com/).

> **Current state (2026-12-06):** Phase 0 (business analysis), Phase 1 (architecture), Phase 2 (project scaffolding), Phase 3 (initial database schema) and the backend foundation (Prompt 6: profiles, MySQL/JPA/Flyway settings, validation, error handling, logging, CORS, health probes, OpenAPI) **authentication and authorization (Prompt 7, backend only)** and **user and profile management (Prompt 8, backend only)** and **EV vehicle management (Prompt 9, backend only)** and **host onboarding (Prompt 10, backend only)** and **charger listing management (Prompt 11, backend only)** done. A runnable frontend and backend skeleton exists and Flyway creates the full MySQL schema. Business modules implemented: `auth`, `user` (accounts, profile), `address`, `vehicle`, `connector` (reference list and compatibility), `host` (become a host, onboarding, verification documents, admin review API), `charger` (host listing management, photos, admin listing moderation API) and `storage` / `common/crypto` (file storage, private encrypted files); the frontend has no login or profile pages yet. Sections marked *Planned* describe the agreed target. Nothing here should be read as implemented until the "Implemented functionality" section says so.

## 1. Requirements documents

| Document | Content |
|---|---|
| [docs/business-requirements.md](docs/business-requirements.md) | Business model, roles, MVP vs future scope, functional requirements (`FR-*`) with acceptance criteria, non-functional requirements (`NFR-*`), open questions |
| [docs/user-journeys.md](docs/user-journeys.md) | Journeys J01–J21 for Visitor, Driver, Host and Admin; booking and charger lifecycles |
| [docs/business-rules.md](docs/business-rules.md) | Business rules (`BR-*`), status machines, calculations, error codes, edge cases E01–E35 |
| [docs/architecture.md](docs/architecture.md) | Technical architecture: system, frontend, backend modules, database, auth, authorization, booking concurrency, payment, images, notifications, maps, environments, decisions AD-01..AD-10 (with Mermaid diagrams) |
| [docs/api-conventions.md](docs/api-conventions.md) | REST conventions: versioning, URL design, status codes, error body, money/time formats, pagination, idempotency, rate limits, webhooks |
| [docs/database-design.md](docs/database-design.md) | Implemented MySQL schema: conventions, tables, constraints, indexes, deletion policy, seed data, ER diagram ([SVG](docs/database-er-diagram.svg)) |

## 2. Architecture (Planned – see docs/architecture.md)

- **Style:** modular monolith. One Spring Boot JAR, one React SPA, one MySQL database. No microservices, brokers, caches or search engines.
- **Frontend:** React 19 + TypeScript + Vite 8, `react-router`, Leaflet, plain CSS (tokens + CSS Modules), typed `fetch` client, Vitest + React Testing Library. Host and Admin areas lazy-loaded.
- **Backend:** Java 21, Spring Boot 4.1.x (Maven Wrapper). Package-by-module under `com.evshare`: `common`, `security`, `auth`, `user`, `host`, `charger`, `search`, `booking`, `payment`, `earnings`, `review`, `notification`, `storage`, `geo`, `admin`. Each module: controller → service → package-private repository.
- **Database:** MySQL 8 InnoDB, utf8mb4, `READ COMMITTED`, UTC `DATETIME(6)`, money `DECIMAL(12,2)`, Flyway migrations, Hibernate `validate`.
- **Authentication (implemented, §8):** BCrypt cost 12; 15-min HS256 JWT access token (in memory in SPA) + rotating opaque refresh token in `HttpOnly; Secure; SameSite=Strict` cookie, one `auth_sessions` row per login; `token_version` and session revocation take effect on the next request.
- **Authorization:** authorities `ROLE_DRIVER` / `ROLE_HOST` / `ROLE_ADMIN` from `user_roles`, loaded per request (one account can hold several); URL rules (implemented) + service capability checks + owner-scoped queries (404 on foreign resources); separate DTOs for private fields.
- **Booking concurrency:** `SELECT … FOR UPDATE` on the charger row (after the driver row) inside a `READ COMMITTED` transaction, overlap re-check, insert; unexpired holds counted in the overlap query; `Idempotency-Key` unique per driver.
- **Payment:** `PaymentGateway` interface, Razorpay adapter (decided, AD-08), `fake` gateway for dev/test; confirmation only by verified signature/server-side fetch or signed webhook; idempotent `webhook_events`; reconciliation job.
- **Images:** local `STORAGE_DIR` behind `FileStorage`; decoded, resized and re-encoded to JPEG (EXIF stripped); served via the API.
- **Notifications:** transactional outbox table + scheduled SMTP sender (Thymeleaf templates); same table for in-app list.
- **Maps:** Leaflet with configurable OSM-compatible tiles; geocoding only through the backend to a configurable Nominatim-compatible API; bounding box + Haversine search on obfuscated public coordinates.
- **API:** REST JSON under `/api/v1`, error body `{code, message, fieldErrors[], requestId, timestamp}`, money as `{amount: "160.00", currency}` (docs/api-conventions.md).
- **Configuration:** environment variables; `.env` imported by Spring Boot (`spring.config.import`) and Vite; production `EnvironmentFile` for systemd.
- **Production:** single Ubuntu VM: Nginx (TLS, static SPA, `/api` proxy) + systemd service + MySQL + upload directory + nightly backups.

## 3. Folder structure

Current (the repository root is the `evshare/` monorepo):

```
CoCharger/
├── backend/                         # Spring Boot 4.1.3, Java 21, Maven Wrapper
│   ├── mvnw, mvnw.cmd, .mvn/wrapper/maven-wrapper.properties   # Maven 3.9.16, SHA-256 pinned
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/evshare/
│       │   ├── EvShareApplication.java
│       │   ├── common/api/PageResponse.java            # standard paged response body
│       │   ├── common/config/ClockConfig.java          # UTC Clock bean
│       │   ├── common/config/AppProperties.java        # validated app.* settings (fail fast)
│       │   ├── common/config/OpenApiConfig.java        # OpenAPI document metadata
│       │   ├── common/error/                           # ErrorCode, ApiException, ErrorResponse,
│       │   │                                           #   ErrorResponseFactory, GlobalExceptionHandler
│       │   ├── common/web/RequestIdFilter.java         # X-Request-Id header + MDC + access log line
│       │   ├── common/web/CorsConfig.java              # CORS allow-list from CORS_ALLOWED_ORIGINS
│       │   ├── common/config/SchedulingConfig.java     # @Scheduled jobs (off in the test profile)
│       │   ├── common/audit/AuditLogService.java       # admin_audit_logs writer
│       │   ├── security/                               # SecurityConfig (URL rules, JWT resource server,
│       │   │                                           #   BCrypt), CurrentUser, SecurityErrorHandlers,
│       │   │                                           #   AccessTokenAuthenticator, ApiAuthenticationException
│       │   ├── user/                                   # User, Role, UserRole, UserProfile entities,
│       │   │                                           #   UserAccountService (accounts, roles, status),
│       │   │                                           #   ProfileService, UserDirectoryService,
│       │   │                                           #   UserController (/users), ProfileController (/profile)
│       │   ├── address/                                # Address entity, AddressService, AddressController
│       │   ├── vehicle/                                # Vehicle entity (+ vehicle_connectors), VehicleService,
│       │   │                                           #   VehicleController (/vehicles)
│       │   ├── connector/                              # ConnectorType (read-only), ConnectorTypeService,
│       │   │                                           #   ConnectorCompatibility, /public/connector-types
│       │   ├── host/                                   # HostProfile, HostVerification entities,
│       │   │                                           #   HostCapabilityService (become a host),
│       │   │                                           #   HostOnboardingService (/host/onboarding),
│       │   │                                           #   HostReviewService (/admin/hosts), HostViews
│       │   │                                           #   (progress), VerificationDocuments (encrypted files)
│       │   ├── charger/                                # Charger, ChargerImage, ChargerPricing, Amenity entities,
│       │   │                                           #   ChargerListingService (/host/chargers),
│       │   │                                           #   ChargerReviewService (/admin/chargers), ChargerViews,
│       │   │                                           #   ChargerPhotos (re-encode, strip metadata), PublicLocation,
│       │   │                                           #   AmenityController (/public/amenities)
│       │   ├── storage/                                # FileStorage + LocalFileStorage (STORAGE_DIR, java.nio),
│       │   │                                           #   StoredFiles (delete on rollback / after commit)
│       │   ├── common/crypto/                          # DataCipher (AES-256-GCM, DATA_ENCRYPTION_KEY)
│       │   └── auth/                                   # controllers, DTOs, AuthService, AuthSessionService,
│       │                                               #   EmailVerification/PasswordReset/AccountStatus
│       │                                               #   services, JWT config, refresh cookie, Origin check,
│       │                                               #   rate limiter, admin bootstrap, token cleanup job
│       ├── main/resources/
│       │   ├── application.yml, application-dev.yml, application-test.yml, application-prod.yml
│       │   ├── db/migration/                           # Flyway V1–V16: schema, reference data, integrity fixes, auth tables, profile city, vehicle fields, host onboarding, charger listings
│       │   └── db/dev-seed/                            # R__dev_seed_data.sql (dev profile only)
│       └── test/java/com/evshare/                      # unit, @WebMvcTest, Testcontainers IT
│                                                       #   (EvShareApplicationIT, ProdProfileIT, auth/AuthFlowIT,
│                                                       #    user/UserProfileIT, vehicle/VehicleIT, host/HostOnboardingIT, charger/ChargerListingIT,
│                                                       #    database/SchemaMigrationIT, DevSeedDataIT)
├── frontend/                        # React 19 + TypeScript (strict) + Vite 8
│   ├── package.json, package-lock.json, .npmrc         # exact versions, engine-strict
│   ├── vite.config.ts                                  # envDir = repo root, /api proxy, Vitest
│   ├── index.html, tsconfig*.json
│   └── src/
│       ├── main.tsx
│       ├── app/ (App, routes, HomePage, NotFoundPage)
│       ├── api/ (client.ts, errors.ts)
│       ├── styles/ (tokens.css, global.css)
│       └── test/setup.ts
├── database/                        # compose.yaml (optional MySQL 8.4), create-database.sql, README
├── scripts/                         # check-prerequisites.mjs (cross-platform Node), README
├── docs/                            # requirements, rules, journeys, architecture, API conventions,
│                                    #   database-design.md + database-er-diagram.svg/.png
├── .env.example                     # single env file for backend and frontend
├── .gitignore
├── PROJECT_STATUS.md
├── project_details.md
└── README.md
```

Planned additions: business modules under `backend/src/main/java/com/evshare/<module>/` and `frontend/src/features/<feature>/` (docs/architecture.md §2.2, §3.1); Ubuntu deployment scripts under `scripts/deploy/` (isolated from application code; replaces the `deploy/` folder named in architecture §15.2).

### Configuration

- One `.env` at the repository root (copied from `.env.example`). The backend imports it via `spring.config.import: optional:file:../.env[.properties]` (and `./.env` when started from the root); the frontend reads it via Vite `envDir: '..'`. Only `VITE_*` values reach browser code.
- Profiles (`SPRING_PROFILES_ACTIVE`, a real environment variable; default `dev`):

  | Profile | Flyway locations | OpenAPI / Swagger UI | Logs | Other |
  |---|---|---|---|---|
  | `dev` | `db/migration` + `db/dev-seed` | on (`OPENAPI_ENABLED` can turn off) | plain text, `com.evshare` DEBUG | DB defaults for local MySQL |
  | `test` | `db/migration` | on | root WARN | datasource from Testcontainers |
  | `prod` | `db/migration` only | off (`OPENAPI_ENABLED=true` to turn on) | JSON lines (`LOG_FORMAT`, default `logstash`) | `DB_URL`/`DB_USERNAME`/`DB_PASSWORD` required (no defaults); `server.forward-headers-strategy: native` for Nginx |
- `AppProperties` (`app.*`) is a validated `@ConfigurationProperties` record: base URL, ISO 4217 currency, IANA default time zone, CORS origins (exact `scheme://host[:port]`, no wildcard). Invalid values stop startup.
- `AuthProperties` (`app.auth.*`): `JWT_SECRET` (base64, ≥ 32 bytes; required in prod, dev/test generate a random key per run when empty), `ACCESS_TOKEN_TTL_MINUTES` (15), `REFRESH_TOKEN_TTL_DAYS` (14), `AUTH_COOKIE_SECURE` (true; dev default false for plain-HTTP localhost; always true in prod), `AUTH_RATE_LIMIT_PER_MINUTE` (10), `AUTH_LOG_TOKEN_LINKS` (dev only, default true there; forced false in prod), `ADMIN_BOOTSTRAP_EMAIL`, `TERMS_VERSION` / `PRIVACY_VERSION`; fixed: verification links 24 h, reset links 30 min, max 5 emails per hour per account. Login lockout values come from `system_settings` (`auth.max_failed_logins` 5, `auth.lockout_minutes` 15). `SCHEDULING_ENABLED` (default true; false in the test profile).
- `EncryptionProperties` (`app.encryption.*`): `DATA_ENCRYPTION_KEY` (base64 of exactly 32 bytes, AES-256-GCM for payout account numbers and verification documents; required in prod, dev/test use a random key per run when empty, so set it in `.env` to keep dev data readable after restarts). `StorageProperties` (`app.storage.dir`): `STORAGE_DIR` (default `./data/uploads`, relative to the backend working directory; git-ignored). `HostProperties` (`app.host.*`): `HOST_AGREEMENT_VERSION` (default `2026-12-01`), max document size 5 MB (multipart limit 5 MB / request 6 MB).
- Datasource: Hikari pool `evshare-db` (`DB_POOL_MAX_SIZE` 10, `DB_POOL_MIN_IDLE` 2, `DB_CONNECTION_TIMEOUT_MS` 10000, max lifetime 30 min), `READ_COMMITTED`. JPA: Hibernate `ddl-auto: validate`, `open-in-view: false`, `show-sql: false`, JDBC time zone UTC, batch size 50 with ordered inserts/updates. Flyway: `validate-on-migrate`, `clean-disabled`, no baseline, no out-of-order. The app does not start without a reachable, migrated MySQL.
- JSON: Jackson 3, UTC, `NON_NULL` inclusion (optional fields omitted).
- Server: graceful shutdown; Spring's error page/stack traces/messages never exposed (the API error body is used instead).
- Actuator: only `health`, under `/api/v1`: `/health`, `/health/liveness` (`livenessState`), `/health/readiness` (`readinessState` + `db`, 503 when MySQL is down). Details and components are never shown.
- CORS: `CORS_ALLOWED_ORIGINS` (comma-separated). Empty (default) registers nothing, so browsers block cross-origin calls; the SPA is same-origin. Listed origins get methods GET/POST/PUT/PATCH/DELETE/OPTIONS, headers `Authorization`, `Content-Type`, `Idempotency-Key`, `X-Request-Id`, credentials, exposed `X-Request-Id`/`Location`/`Retry-After`, max age `CORS_MAX_AGE_SECONDS` (3600). Applied by Spring Security so preflights are answered before authentication.
- Logging: every line has the request id (`[%X{requestId}]` in text logs, `requestId` field in JSON logs). One access line per request: method, path without query string, status, duration (health checks at DEBUG). Levels: `LOG_LEVEL_ROOT`, `LOG_LEVEL_APP`.
- OpenAPI: springdoc 3.2.0; document `/api/v1/openapi.json`, Swagger UI `/api/v1/docs` (redirects to `/api/v1/swagger-ui/index.html`); paths `/api/**`, actuator hidden.

## 4. Database schema (implemented)

The MySQL schema is implemented as Flyway migrations `V1`–`V16` in `backend/src/main/resources/db/migration/` and documented in **[docs/database-design.md](docs/database-design.md)** (conventions, every table, constraints, indexes, deletion policy, seed data, ER diagram: [Mermaid](docs/database-design.md#4-entity-relationship-diagram), [SVG](docs/database-er-diagram.svg), [PNG](docs/database-er-diagram.png)). JPA entities exist only for the auth tables, the account tables `users`, `roles`, `user_roles`, `user_profiles`, the `addresses` table, `vehicles` + `vehicle_connectors`, `connector_types` (read-only), `host_profiles`, `host_verifications`, `chargers` (+ `charger_connectors`, `charger_amenities`), `charger_images`, `charger_pricing` and `amenities` (read-only); each module maps its tables when it is implemented (Hibernate `validate`).

| Group (migration) | Tables |
|---|---|
| Identity (V1) | `roles`, `users`, `user_roles`, `user_profiles`, `addresses`, `connector_types`, `vehicles`, `vehicle_connectors` |
| Hosts (V2) | `host_profiles` (payout account number AES-GCM ciphertext + last 4), `host_verifications` |
| Chargers (V3) | `amenities`, `chargers` (listing, approval status, `published`, public obfuscated coordinates), `charger_connectors`, `charger_images`, `charger_amenities`, `charger_pricing` (price history), `availability_rules` (weekly, local minutes), `charger_blocked_periods` (UTC) |
| Commission and settings (V4) | `commission_rules` (GLOBAL/HOST/CHARGER history, seeded 12%), `system_settings` (typed key/value, 21 seeded defaults) |
| Bookings (V5) | `bookings` (reference, UTC range, status, total, price/commission/cancellation snapshots, idempotency key), `booking_holds` (10-min payment hold), `booking_status_history` (append-only), `booking_price_items` |
| Payments (V6) | `payments` (provider order/payment ids, verification source), `refunds` (idempotency key, reason, status) |
| Earnings (V7) | `host_payouts` (manual), `host_earnings` (ledger rows sourced from a payment or a refund; `net = gross - commission` enforced) |
| Engagement (V8) | `reviews` (one per booking), `conversations`, `messages`, `notifications` (outbox + in-app) |
| Admin (V9) | `admin_audit_logs` (append-only) |
| Seed (V10) | roles, 8 connector types, 10 amenities, global 12% commission rule, platform settings |
| Authentication (V12) | `auth_sessions` (one per login, revocation reason), `refresh_tokens` (SHA-256 hashes, rotation `used_at`), `email_verification_tokens`, `password_reset_tokens`, `terms_acceptances` |
| Profile city (V13) | `user_profiles.city` `VARCHAR(100) NULL` (FR-PROF-01); additive, no data change |
| Vehicle fields (V14) | `vehicles.variant`, `ac_charging_kw`, `dc_charging_kw` (`DECIMAL(6,2)`, > 0), `image_key`; generated `registration_marker` with `uk_vehicles_registration (user_id, registration_marker)`: a registration number is unique among one user's live vehicles. Additive, existing rows keep NULLs |
| Host onboarding (V15) | `host_profiles.status` becomes `DRAFT`/`SUBMITTED`/`UNDER_REVIEW`/`VERIFIED`/`REJECTED`/`SUSPENDED` (existing `ONBOARDING` → `DRAFT`, `ACTIVE` → `VERIFIED`); new `host_type` (INDIVIDUAL/BUSINESS), `legal_name`, `gstin`, `address_id` (composite FK to the host's own address via new `uk_addresses_id_user`), `agreement_version`, `submitted_at`, `reviewed_at`, `reviewed_by_user_id`, `rejection_reason`; `host_verifications.document_type`, `document_last4`, `document_content_type`, type `BUSINESS_REGISTRATION`; `terms_acceptances` type `HOST_AGREEMENT`. No column or table removed |
| Charger listings (V16) | `chargers.status` becomes `DRAFT`/`SUBMITTED`/`UNDER_REVIEW`/`APPROVED`/`REJECTED`/`PUBLISHED`/`PAUSED`/`SUSPENDED`/`ARCHIVED` (existing `PENDING_APPROVAL` → `SUBMITTED`, `APPROVED` + published → `PUBLISHED`, `APPROVED` unpublished → `PAUSED`, `DELETED` → `ARCHIVED`); `deleted_at` renamed `archived_at`; `published` must equal `status = PUBLISHED`; listing fields nullable for drafts, required by `ck_chargers_complete` in every other status except `ARCHIVED`; new `property_type`, `manufacturer`, `model`, `connector_count` (1–20), `parking_details`, `suspension_reason`. No table or data removed |
| Integrity (V11) | composite FKs: booking vehicle owned by the driver, payments/refunds/earnings in the booking currency, payment earnings tied to the payment's booking; booking length 30 min–24 h; hold expiry after creation |
| Dev seed (`db/dev-seed`, dev profile only) | 1 admin, 2 drivers, 2 hosts (temporary passwords in docs/database-design.md §13 and database/README.md), 4 vehicles, 4 chargers (2 `PUBLISHED`, 1 `SUBMITTED`, 1 `DRAFT`) with connectors, amenities, prices and 26 availability rules |

Key properties: 38 InnoDB `utf8mb4_0900_ai_ci` tables, 72 foreign keys, 117 CHECK constraints, 154 indexes (after V16); UTC `DATETIME(6)`; money `DECIMAL(12,2)`, percentages `DECIMAL(5,2)`; `created_at`/`updated_at` everywhere except the three append-only tables (`booking_status_history`, `admin_audit_logs`, `terms_acceptances`); soft deletion for users, chargers, vehicles, addresses, messages (reviews hidden); financial rows never cascade-deleted; partial unique rules (one default vehicle, one current price, one current commission rule per scope, one cover image) via generated columns; booking overlap prevention stays the charger-row lock (architecture §7.3) with the overlap query reading `booking_holds`.

Deferred to their own phases: `payment_webhook_events` (payments), `issues`, `review_reports`.

## 5. API endpoints

| Method & path | Auth | Response | Notes |
|---|---|---|---|
| `GET /api/v1/health` | public | `200 {"groups":["liveness","readiness"],"status":"UP"}` | Actuator health |
| `GET /api/v1/health/liveness` | public | `200 {"status":"UP"}` | Process is alive |
| `GET /api/v1/health/readiness` | public | `200 {"status":"UP"}` / `503 {"status":"DOWN"}` | Includes MySQL check |
| `GET /api/v1/openapi.json` | public when enabled | OpenAPI 3.1 JSON | dev/test only by default |
| `GET /api/v1/docs` | public when enabled | `302` → Swagger UI | dev/test only by default |
| `POST /api/v1/auth/register` | public | `201` account `{id, email, status, emailVerified, roles}` | Body `{fullName, email, password, acceptTerms}`; DRIVER role; `PENDING_VERIFICATION`; verification email; `409 EMAIL_ALREADY_REGISTERED` |
| `POST /api/v1/auth/login` | public (Origin checked) | `200 {accessToken, tokenType, expiresIn, user}` + `Set-Cookie evs_refresh` | `401 INVALID_CREDENTIALS` (generic), `423 LOGIN_LOCKED` (5 failures → 15 min), `403 ACCOUNT_SUSPENDED` |
| `POST /api/v1/auth/refresh` | refresh cookie (Origin checked) | `200` same as login, cookie rotated | Reused/expired/revoked → `401` and cookie cleared; reuse revokes the whole session |
| `POST /api/v1/auth/logout` | refresh cookie (Origin checked) | `204`, cookie cleared | Revokes the session; idempotent |
| `POST /api/v1/auth/logout-all` | bearer | `204`, cookie cleared | Revokes every session and access token of the user |
| `POST /api/v1/auth/verify-email` | public | `204` | Body `{token}`; `400 INVALID_OR_EXPIRED_TOKEN` |
| `POST /api/v1/auth/verify-email/resend` | public | `202` | Body `{email}`; same response for unknown emails |
| `POST /api/v1/auth/password-reset/request` | public | `202` | Body `{email}`; same response for unknown emails |
| `POST /api/v1/auth/password-reset/confirm` | public | `204` | Body `{token, newPassword}`; ends all sessions, clears login lock |
| `GET /api/v1/me` | bearer | `200` account `{id, email, status, emailVerified, roles}` | Lightweight account check used by the auth flow; full account at `GET /users/me` |
| `POST /api/v1/me/password` | bearer | `200 {accessToken, …}` | Body `{currentPassword, newPassword}`; other sessions logged out. Same implementation as `POST /users/me/password` |
| `POST /api/v1/admin/users/{userId}/deactivate` (also `/api/v1/users/{userId}/deactivate`) | `ROLE_ADMIN` | `200` account (`SUSPENDED`) | Body `{reason}`; revokes all sessions; audited `USER_SUSPENDED`; not on own account (`422`), not the last active admin (`409`) |
| `POST /api/v1/admin/users/{userId}/activate` (also `/api/v1/users/{userId}/activate`) | `ROLE_ADMIN` | `200` account | Body `{reason}`; back to `ACTIVE` (or `PENDING_VERIFICATION` if never verified); audited `USER_REACTIVATED` |
| `GET /api/v1/users` | `ROLE_ADMIN` | `200 PageResponse<{id, email, fullName, status, emailVerified, roles, createdAt}>` | Query `q` (email or name fragment, wildcards literal), `status`, `role`, `page` (≥0), `size` (1–100, default 20); newest first |
| `GET /api/v1/users/me` | bearer | `200 {id, email, status, emailVerified, roles, createdAt, lastLoginAt, profile}` | Never contains password hash, token version, login counters, refresh or verification tokens |
| `GET /api/v1/users/me/roles` | bearer | `200 {userId, roles}` | e.g. `["DRIVER","HOST"]` |
| `GET /api/v1/users/{userId}`, `GET /api/v1/users/{userId}/roles` | owner or `ROLE_ADMIN` | as above | Other users: `403 FORBIDDEN`; unknown id (admin): `404` |
| `POST /api/v1/users/me/password` | bearer | `200 {accessToken, …}`, `Cache-Control: no-store` | Body `{currentPassword, newPassword}`; wrong current password `400` field `currentPassword`/`INCORRECT`; other sessions logged out |
| `GET /api/v1/users/me/host-capability` | bearer | `200 {userId, hostProfileId, status, hostType, displayName, bio, verifiedAt, roles}` | `404` when not a host; payout details never returned |
| `POST /api/v1/users/me/host-capability` ("become a host") | bearer | `200` same | Body `{displayName (≤60), bio? (≤1000), hostType? (INDIVIDUAL default, BUSINESS), acceptHostTerms? (true records the current Host Agreement)}`; needs ACTIVE + verified email (`403 EMAIL_NOT_VERIFIED`) and a mobile number (`422 PHONE_REQUIRED`); creates `host_profiles` in `DRAFT` on the same account, adds HOST, keeps DRIVER; repeat calls change nothing; suspended host `409 HOST_CAPABILITY_SUSPENDED` |
| `GET /api/v1/host/onboarding` | `ROLE_HOST` | `200 {hostProfileId, userId, status, hostType, displayName, bio, business{legalName, gstin, address}, payout{accountHolderName, bankName, accountNumberMasked "XXXXXX1234", ifsc}, agreement{currentVersion, acceptedVersion, acceptedAt, upToDate}, verifications[{id, type, status, documentType, last4, documentOnFile, submittedAt, reviewedAt, rejectionReason}], progress{steps[{step, complete}], completedSteps, totalSteps, percent, nextStep, canSubmit}, submittedAt, reviewedAt, rejectionReason, verifiedAt, suspendedAt, suspensionReason, createdAt, updatedAt}` | Steps: HOST_PROFILE, BUSINESS_DETAILS, IDENTITY_DOCUMENT, BUSINESS_DOCUMENT (BUSINESS only), PAYOUT_DETAILS, HOST_AGREEMENT, SUBMISSION, VERIFICATION. Never contains the account number, full document numbers, storage keys or files |
| `PUT /api/v1/host/onboarding/profile` | `ROLE_HOST` | `200` onboarding | Body `{hostType, displayName (≤60), bio? (≤1000)}`; switching to INDIVIDUAL clears business fields; VERIFIED hosts may change name/bio only (type change `409 HOST_ONBOARDING_LOCKED`) |
| `PUT /api/v1/host/onboarding/business-details` | `ROLE_HOST` | `200` onboarding | Body `{addressId (one of my HOME/BILLING addresses, else 400 addressId/NOT_FOUND), legalName? (required for BUSINESS, ≤150), gstin? (BUSINESS only, 15 chars, upper-cased, INVALID_GSTIN)}`; INDIVIDUAL with business fields → `NOT_ALLOWED` |
| `POST /api/v1/host/onboarding/documents` | `ROLE_HOST` | `200` onboarding | `multipart/form-data`: `documentType` (AADHAAR, PAN, PASSPORT, DRIVING_LICENCE, VOTER_ID → IDENTITY; GST_CERTIFICATE, CERTIFICATE_OF_INCORPORATION, UDYAM_CERTIFICATE, SHOP_ESTABLISHMENT_LICENCE, PARTNERSHIP_DEED → BUSINESS_REGISTRATION, business hosts only), `documentLast4` (exactly 4 letters/digits, `INVALID_LAST4`), `file` (PDF/JPEG/PNG detected from content, `INVALID_DOCUMENT_FILE`; ≤ 5 MB, `413 PAYLOAD_TOO_LARGE`). Replaces the pending document of the same check (old file deleted after commit) |
| `PUT /api/v1/host/onboarding/payout` | `ROLE_HOST` | `200` onboarding | Body `{accountHolderName, bankName (≤100), accountNumber (9–18 digits, spaces ignored, INVALID_ACCOUNT_NUMBER), ifsc (AAAA0XXXXXX, INVALID_IFSC)}`; number stored AES-256-GCM encrypted, response shows last 4 only; VERIFIED hosts `409 HOST_ONBOARDING_LOCKED` |
| `POST /api/v1/host/onboarding/agreement` | `ROLE_HOST` | `200` onboarding | Body `{version (must equal current, AGREEMENT_VERSION_OUTDATED), accept: true}`; recorded on the host and in `terms_acceptances` (`HOST_AGREEMENT`, IP) |
| `POST /api/v1/host/onboarding/submit` | `ROLE_HOST` | `200` onboarding (`SUBMITTED`) | From DRAFT/REJECTED only (`409 HOST_STATUS_CONFLICT`); missing steps `422 HOST_ONBOARDING_INCOMPLETE` with `details.missingSteps`; adds a pending BANK_ACCOUNT check |
| `GET /api/v1/admin/hosts` | `ROLE_ADMIN` | `200 PageResponse<{hostProfileId, userId, email, fullName, hostType, displayName, legalName, status, submittedAt, reviewedAt}>` | `status` (repeatable; default SUBMITTED + UNDER_REVIEW), `page`, `size` 1–100; oldest submission first |
| `GET /api/v1/admin/hosts/{hostProfileId}` | `ROLE_ADMIN` | `200 {account{userId, email, fullName, phone, phoneVerified}, onboarding}` | `404` unknown |
| `GET /api/v1/admin/hosts/{hostProfileId}/verifications/{verificationId}/document` | `ROLE_ADMIN` | `200` file (`Content-Disposition: attachment`, `Cache-Control: no-store`, `nosniff`) | Decrypted on the fly; audited `HOST_DOCUMENT_VIEWED`; `404` once deleted after the decision |
| `POST /api/v1/admin/hosts/{hostProfileId}/start-review` | `ROLE_ADMIN` | `200` detail | SUBMITTED → UNDER_REVIEW; audited `HOST_REVIEW_STARTED` |
| `POST /api/v1/admin/hosts/{hostProfileId}/approve` | `ROLE_ADMIN` | `200` detail | UNDER_REVIEW → VERIFIED; pending checks APPROVED; document files deleted; audited `HOST_VERIFIED` |
| `POST /api/v1/admin/hosts/{hostProfileId}/reject` | `ROLE_ADMIN` | `200` detail | Body `{reason}`; SUBMITTED/UNDER_REVIEW → REJECTED; pending checks REJECTED; files deleted; reason shown to the host; audited `HOST_REJECTED` |
| `POST /api/v1/admin/hosts/{hostProfileId}/suspend`, `/reinstate` | `ROLE_ADMIN` | `200` detail | Body `{reason}`; VERIFIED ⇄ SUSPENDED (account keeps DRIVER); audited `HOST_SUSPENDED` / `HOST_REINSTATED`. All admin host actions: own application `422 SELF_ACTION_NOT_ALLOWED`, wrong state `409 HOST_STATUS_CONFLICT` |
| `GET /api/v1/users/{userId}/addresses` | owner or `ROLE_ADMIN` | `200 [address]` | Read-only view for admins |
| `GET /api/v1/profile` | bearer | `200 {userId, email, fullName, phone, phoneVerified, city, preferredLocale, photoKey, updatedAt}` | Always the caller's own profile (no id in the path) |
| `PUT /api/v1/profile` | bearer | `200` profile | Body `{fullName (required, ≤100), city? (≤100, blank clears), preferredLocale? (e.g. en-IN, omitted keeps)}`; email is read-only (ignored) |
| `PUT /api/v1/profile/phone` | bearer | `200` profile | Body `{phone}`; spaces/dots/hyphens/brackets ignored, `00` → `+`, must be E.164 (`400` field code `INVALID_PHONE`); a changed number becomes unverified |
| `PUT /api/v1/profile/photo` | bearer | `200` profile | Body `{photoKey}`; must be `avatars/{ownUserId}/{uuid}.jpg` (`400 INVALID_PHOTO_KEY`); upload pipeline comes later |
| `DELETE /api/v1/profile/photo` | bearer | `200` profile | Clears the reference |
| `GET /api/v1/addresses` | bearer | `200 [ {id, type, label, line1, line2, landmark, locality, city, stateRegion, postalCode, countryCode, latitude, longitude, createdAt, updatedAt} ]` | Caller's HOME and BILLING addresses, oldest first |
| `POST /api/v1/addresses` | bearer | `201` address + `Location` | Body as above without ids/times; `type` HOME or BILLING (CHARGER_SITE `400`, managed with chargers); `countryCode` default IN; IN needs a 6-digit PIN (`INVALID_PIN_CODE`); coordinates optional, together, ≤6 decimals; max 10 (`422 ADDRESS_LIMIT_REACHED`) |
| `GET/PUT/DELETE /api/v1/addresses/{addressId}` | bearer (owner) | `200` / `200` / `204` | Another user's (or deleted, or charger-site) address: `404 NOT_FOUND`; delete is soft (`deleted_at`) |
| `GET /api/v1/public/connector-types` | public | `200 [ {code, name, currentType} ]` | Active connector types in display order (TYPE_1, TYPE_2, CCS1, CCS2, CHADEMO, GB_T, NACS, DOMESTIC_SOCKET); `currentType` AC, DC or AC_DC |
| `GET /api/v1/vehicles` | bearer | `200 [ {id, manufacturer, model, variant, nickname, modelYear, registrationNumber, connectorTypes, compatibleConnectorTypes, batteryCapacityKwh, acChargingKw, dcChargingKw, imageKey, isDefault, createdAt, updatedAt} ]` | Caller's live vehicles, default first then oldest. `compatibleConnectorTypes` = charger connectors the vehicle can use (CCS2 also takes TYPE_2, CCS1 also TYPE_1) |
| `POST /api/v1/vehicles` | bearer | `201` vehicle + `Location` | Body: `manufacturer`, `model` (required, ≤60), `variant?`, `nickname?` (≤60), `modelYear?` (1990–2100), `registrationNumber?` (spaces/hyphens removed, upper-cased, 4–20 letters/digits, `INVALID_REGISTRATION`; unique among the caller's vehicles, `409 VEHICLE_ALREADY_REGISTERED`), `connectorTypes` (1–8 active codes, `INVALID_CONNECTOR_TYPE`), `batteryCapacityKwh` (required, 1–300), `acChargingKw` (required, 1–50; needs an AC-capable connector, `AC_NOT_SUPPORTED`), `dcChargingKw?` (1–500; needs a DC connector, `DC_NOT_SUPPORTED`), `imageKey?` (`vehicles/{ownUserId}/{uuid}.jpg`, `INVALID_IMAGE_KEY`). Max 10 (`422 VEHICLE_LIMIT_REACHED`, `details.maxVehicles`). The first vehicle becomes the default |
| `GET /api/v1/vehicles/{vehicleId}` | bearer (owner) | `200` vehicle | Another user's or deleted vehicle: `404 NOT_FOUND` |
| `PUT /api/v1/vehicles/{vehicleId}` | bearer (owner) | `200` vehicle | Full replacement with the same body as create; omitted optional fields are cleared; default flag unchanged |
| `POST /api/v1/vehicles/{vehicleId}/set-default` | bearer (owner) | `200` vehicle | Makes it the only default; idempotent |
| `DELETE /api/v1/vehicles/{vehicleId}` | bearer (owner) | `204` | Soft delete; `409 VEHICLE_IN_USE` while a `PENDING_PAYMENT`, `CONFIRMED` or `IN_PROGRESS` booking that has not ended uses it; deleting the default makes the oldest remaining vehicle the default |
| `GET /api/v1/public/amenities` | public | `200 [ {code, name} ]` | Active amenities in display order (COVERED_PARKING, WELL_LIT, CCTV, …) |
| `GET /api/v1/host/chargers` | `ROLE_HOST` | `200 PageResponse<{id, hostProfileId, name, status, city, locality, chargerType, connectorTypes, powerKw, currency, hourlyRate, photoCount, coverPhotoId, submittedAt, updatedAt}>` | My listings, newest first; `status` repeatable (default: all except ARCHIVED), `page`, `size` 1–100. Needs a host profile (`403 HOST_NOT_VERIFIED` without one) |
| `POST /api/v1/host/chargers` | `ROLE_HOST` | `201` listing + `Location` | Always created as `DRAFT` ("save as draft"); only `name` (5–100) required. Needs ACTIVE + verified email and a `VERIFIED` host (`403 HOST_NOT_VERIFIED`, suspended `409 HOST_CAPABILITY_SUSPENDED`); max listings per host from setting `host.max_chargers` (20), archived ones not counted (`422 CHARGER_LIMIT_REACHED`, `details.maxListings`). Body (all optional for drafts): `description` (≤2000), `propertyType` (HOUSE, APARTMENT, OFFICE, SHOP, RESTAURANT, HOTEL, PARKING_FACILITY, OTHER), address `addressLine1`, `addressLine2`, `landmark`, `locality` (public), `city`, `state`, `pinCode` (6-digit Indian PIN), `country` (IN only, default), `latitude`, `longitude` (≤6 decimals) — all-or-nothing (`ADDRESS_INCOMPLETE`); `chargerType` (AC/DC), `connectorTypes` (≤8 active codes; must carry the charger's current, `CONNECTOR_NOT_SUPPORTED`), `powerKw` (AC 0.1–43, DC 5–350, `INVALID_POWER`), `manufacturer`, `model` (≤80), `numberOfConnectors` (1–20, default 1, ≥ number of types, `TOO_FEW_CONNECTORS`), `tetheredCable`, `parkingType` (DRIVEWAY, GARAGE, STREET, CAR_PARK), `parkingDetails` (≤500), `accessInstructions` (private, ≤1000), `houseRules` (≤1000), `amenities` (codes, `INVALID_AMENITY`), `pricing {hourlyRate (1–100000, 2 decimals), minimumPrice?}` in INR |
| `GET /api/v1/host/chargers/{chargerId}` | `ROLE_HOST` (owner) | `200 {id, hostProfileId, hostDisplayName, status, name, description, propertyType, address{addressLine1, addressLine2, landmark, locality, city, state, pinCode, country, latitude, longitude}, publicLocation{latitude, longitude}, chargerType, connectorTypes, powerKw, manufacturer, model, numberOfConnectors, tetheredCable, parkingType, parkingDetails, accessInstructions, houseRules, amenities[{code, name}], pricing{currency, hourlyRate, minimumPrice, effectiveFrom}, photos[{id, contentType, width, height, sizeBytes, sortOrder, cover, createdAt}], missingFields, canSubmit, rejectionReason, suspensionReason, submittedAt, reviewedAt, archivedAt, createdAt, updatedAt}` | Another host's listing: `404`. `publicLocation` = exact point moved 200–500 m in a random direction, fixed until the coordinates change (BR-PRIV-02). Storage keys are never returned |
| `PUT /api/v1/host/chargers/{chargerId}` | `ROLE_HOST` (owner) | `200` listing | Full replacement, same body as create. Editable in DRAFT, REJECTED (incomplete allowed), APPROVED, PUBLISHED, PAUSED (must stay complete, `422 CHARGER_LISTING_INCOMPLETE`); a material change (address, coordinates, charger type, connectors, power) of APPROVED/PUBLISHED/PAUSED sends it back to `SUBMITTED` and hides it (BR-CHG-05); SUBMITTED, UNDER_REVIEW, SUSPENDED, ARCHIVED `409 CHARGER_LISTING_LOCKED`. Price: corrected in place for drafts; otherwise the current `charger_pricing` row is closed and a new one starts (BR-CHG-06) |
| `POST /api/v1/host/chargers/{chargerId}/submit` | `ROLE_HOST` (owner) | `200` listing (`SUBMITTED`) | From DRAFT/REJECTED (`409 CHARGER_STATUS_CONFLICT`); needs description, property type, address, charger type, connectors, power, parking type, price and ≥ 1 photo (`422 CHARGER_LISTING_INCOMPLETE`, `details.missingFields`) |
| `POST /api/v1/host/chargers/{chargerId}/resume` | `ROLE_HOST` (owner) | `200` listing (`PUBLISHED`) | Publishes an APPROVED listing or resumes a PAUSED one; VERIFIED host only |
| `POST /api/v1/host/chargers/{chargerId}/pause` | `ROLE_HOST` (owner) | `200` listing (`PAUSED`) | From PUBLISHED; also allowed for a suspended host |
| `POST /api/v1/host/chargers/{chargerId}/archive` | `ROLE_HOST` (owner) | `200` listing (`ARCHIVED`) | From any status; final; `409 CHARGER_HAS_ACTIVE_BOOKINGS` while a PENDING_PAYMENT/CONFIRMED/IN_PROGRESS booking has not ended |
| `POST /api/v1/host/chargers/{chargerId}/photos` | `ROLE_HOST` (owner) | `200` listing | `multipart/form-data` `file`: JPEG or PNG recognised by decoding (`INVALID_IMAGE_FILE`), ≥ 400 × 300 px (`IMAGE_TOO_SMALL`), ≤ 50 MP, ≤ 5 MB (`413`); re-encoded as JPEG (longer side ≤ 1920 px) without EXIF/GPS or other metadata; max 10 per listing (`422 CHARGER_PHOTO_LIMIT_REACHED`); the first photo is the cover. Same edit states as PUT |
| `GET /api/v1/host/chargers/{chargerId}/photos/{photoId}` | `ROLE_HOST` (owner) | `200 image/jpeg` (`no-store`, `nosniff`) | |
| `POST /api/v1/host/chargers/{chargerId}/photos/{photoId}/cover` | `ROLE_HOST` (owner) | `200` listing | Makes it the only cover photo |
| `DELETE /api/v1/host/chargers/{chargerId}/photos/{photoId}` | `ROLE_HOST` (owner) | `200` listing | File deleted after commit; next photo becomes cover; a submitted/approved listing keeps ≥ 1 photo (`422 CHARGER_PHOTO_REQUIRED`) |
| `GET /api/v1/admin/chargers` | `ROLE_ADMIN` | `200 PageResponse<summary>` | `status` repeatable (default SUBMITTED + UNDER_REVIEW), oldest submission first |
| `GET /api/v1/admin/chargers/{chargerId}`, `GET …/photos/{photoId}` | `ROLE_ADMIN` | `200` listing / image | `404` unknown |
| `PUT /api/v1/admin/chargers/{chargerId}` | `ROLE_ADMIN` | `200` listing | Same body and rules as the host edit; audited `CHARGER_UPDATED` |
| `POST /api/v1/admin/chargers/{chargerId}/start-review`, `/approve` | `ROLE_ADMIN` | `200` listing | SUBMITTED → UNDER_REVIEW → APPROVED (the host then publishes); audited `CHARGER_REVIEW_STARTED`, `CHARGER_APPROVED` |
| `POST /api/v1/admin/chargers/{chargerId}/reject` | `ROLE_ADMIN` | `200` listing | Body `{reason}`; SUBMITTED/UNDER_REVIEW → REJECTED (host edits and resubmits); audited `CHARGER_REJECTED` |
| `POST /api/v1/admin/chargers/{chargerId}/suspend`, `/reinstate` | `ROLE_ADMIN` | `200` listing | Body `{reason}`; APPROVED/PUBLISHED/PAUSED → SUSPENDED → APPROVED; audited `CHARGER_SUSPENDED`, `CHARGER_REINSTATED`. Admin decisions on own listing `422 SELF_ACTION_NOT_ALLOWED`, wrong state `409 CHARGER_STATUS_CONFLICT` |
| `POST /api/v1/admin/chargers/{chargerId}/archive` | `ROLE_ADMIN` | `200` listing | Body `{reason}`; same rule as the host archive; audited `CHARGER_ARCHIVED` |
| `/api/v1/admin/**` | `ROLE_ADMIN` | – | URL rule; `403 FORBIDDEN` otherwise |
| `/api/v1/host/**` | `ROLE_HOST` | – | URL rule; host onboarding and charger listings above |
| any other path | bearer | – | `401 UNAUTHENTICATED` / `TOKEN_EXPIRED` without a valid token |

Response conventions (docs/api-conventions.md): single resources are returned as plain DTOs (no envelope); lists use `PageResponse` `{items, page, size, totalItems, totalPages}`; errors use `ErrorResponse`.

Every response carries `X-Request-Id` (client value reused if it matches `[A-Za-z0-9-]{1,64}`, otherwise a 16-hex id). All errors use the body `{code, message, fieldErrors[], requestId, timestamp, details?}` (docs/api-conventions.md §5).

Implemented error codes (`ErrorCode`): `VALIDATION_FAILED` 400, `MALFORMED_REQUEST` 400, `INVALID_OR_EXPIRED_TOKEN` 400, `UNAUTHENTICATED` 401, `TOKEN_EXPIRED` 401, `INVALID_CREDENTIALS` 401, `FORBIDDEN` 403, `EMAIL_NOT_VERIFIED` 403, `ACCOUNT_SUSPENDED` 403, `ORIGIN_NOT_ALLOWED` 403, `NOT_FOUND` 404, `METHOD_NOT_ALLOWED` 405, `CONCURRENT_MODIFICATION` 409 (JPA optimistic lock), `EMAIL_ALREADY_REGISTERED` 409, `ACCOUNT_STATE_CONFLICT` 409, `UNSUPPORTED_MEDIA_TYPE` 415, `HOST_CAPABILITY_SUSPENDED` 409, `HOST_ONBOARDING_LOCKED` 409, `HOST_STATUS_CONFLICT` 409, `HOST_ONBOARDING_INCOMPLETE` 422 (`details.missingSteps`), `HOST_NOT_VERIFIED` 403, `CHARGER_LISTING_LOCKED` 409, `CHARGER_STATUS_CONFLICT` 409, `CHARGER_LISTING_INCOMPLETE` 422 (`details.missingFields`), `CHARGER_LIMIT_REACHED` 422 (`details.maxListings`), `CHARGER_PHOTO_LIMIT_REACHED` 422 (`details.maxPhotos`), `CHARGER_PHOTO_REQUIRED` 422, `CHARGER_HAS_ACTIVE_BOOKINGS` 409, `PAYLOAD_TOO_LARGE` 413, `PHONE_REQUIRED` 422, `ADDRESS_LIMIT_REACHED` 422 (`details.maxAddresses`), `VEHICLE_LIMIT_REACHED` 422 (`details.maxVehicles`), `VEHICLE_ALREADY_REGISTERED` 409, `VEHICLE_IN_USE` 409, `SELF_ACTION_NOT_ALLOWED` 422, `LOGIN_LOCKED` 423 (`details.retryAfterSeconds`), `RATE_LIMITED` 429 (`Retry-After`), `INTERNAL_ERROR` 500, `TRY_AGAIN` 503 (MySQL lock wait timeout / deadlock). Validation errors are reported for request bodies (`@Valid`), request parameters, path variables and headers (method validation), `@Validated` services (`ConstraintViolationException`), missing headers/parameters and wrong parameter types. Field-level codes from Bean Validation: `REQUIRED`, `INVALID_SIZE`, `INVALID_EMAIL`, `INVALID_FORMAT`, `OUT_OF_RANGE`, `INVALID`; from services: `PASSWORD_POLICY`, `INCORRECT` (current password), `INVALID_PHONE`, `INVALID_PHOTO_KEY`, `INVALID_PIN_CODE`, `NOT_ALLOWED` (address type), `INVALID_CONNECTOR_TYPE`, `AC_NOT_SUPPORTED`, `DC_NOT_SUPPORTED`, `INVALID_REGISTRATION`, `INVALID_IMAGE_KEY`, `INVALID_GSTIN`, `INVALID_LAST4`, `INVALID_DOCUMENT_FILE`, `INVALID_ACCOUNT_NUMBER`, `INVALID_IFSC`, `AGREEMENT_VERSION_OUTDATED`, `ADDRESS_INCOMPLETE`, `CONNECTOR_NOT_SUPPORTED`, `INVALID_POWER`, `TOO_FEW_CONNECTORS`, `INVALID_AMENITY`, `INVALID_IMAGE_FILE`, `IMAGE_TOO_SMALL`, `IMAGE_TOO_LARGE`. Missing multipart parts → `VALIDATION_FAILED`; unreadable multipart → `MALFORMED_REQUEST`.

Business endpoints: authentication, users, profile, addresses, host capability, vehicles and connector types above (Swagger UI groups them under the tags Authentication, Users, Profile, Addresses, Vehicles, Reference data, Host onboarding, Host: charger listings, Admin: accounts, Admin: host verification, Admin: charger listings). Conventions: docs/api-conventions.md (audience prefixes `/public`, `/host`, `/admin`, `/webhooks`; money as decimal strings). Booking error codes: docs/business-rules.md §5. Representative endpoint map: docs/api-conventions.md §3.3.

## 6. Key business rules (summary)

- Only `PUBLISHED` chargers of `VERIFIED` hosts with `ACTIVE` accounts may be discoverable (BR-CHG-07); no public listing, search or detail endpoint exists yet (discovery prompt), so no listing is publicly visible today.
- Listing workflow (V16): DRAFT → SUBMITTED → UNDER_REVIEW → APPROVED | REJECTED (edit and resubmit); APPROVED → PUBLISHED ⇄ PAUSED (host); APPROVED/PUBLISHED/PAUSED → SUSPENDED → APPROVED (admin); material edits of approved listings → SUBMITTED; any → ARCHIVED (final, not with active bookings). Only the owning host or an admin can change a listing (others `404`). Only VERIFIED hosts create, edit, submit or publish; drafts may be incomplete.
- Exact address visible only after booking confirmation (BR-PRIV-01). Personal data (profile, phone, addresses) is returned only to its owner and admins; another user's address id answers `404`.
- One account can be Driver and Host; DRIVER at registration, HOST by "become a host" on the same account (verified email + mobile number required), ADMIN never self-assigned (BR-ACC-04).
- Host onboarding: DRAFT → SUBMITTED → UNDER_REVIEW → VERIFIED | REJECTED (edit and resubmit) and VERIFIED ⇄ SUSPENDED (admin). Submission needs a host address (plus legal name for businesses), an identity document (plus a business registration document for businesses), payout details and the current Host Agreement. Details are locked while under review; verified hosts can change only name and bio online. Only VERIFIED hosts will be able to list chargers (BR-CHG-04, enforced by the charger module). Data minimisation: identity documents keep only type + last 4 characters, files are AES-256-GCM encrypted in `STORAGE_DIR` and deleted after the admin decision; the payout account number is encrypted and shown as the last 4 digits; no dates of birth or full ID numbers are collected. Passwords 8–72 characters / ≤ 72 bytes with a letter and a digit (BR-ACC-02); 5 failed logins lock login for 15 minutes (BR-ACC-06).
- A user can own up to 10 vehicles; only the owner can see or change them (another user's vehicle id answers `404`), the registration number is private to the owner (BR-PRIV-04), exactly one live vehicle is the default, and a vehicle used by an active booking cannot be deleted (FR-VEH-01..04).
- Connector compatibility (`ConnectorCompatibility`, for charger search FR-SRCH-08 and booking BR-BOOK-04): a vehicle can use a charger connector it lists; a CCS2 inlet also takes TYPE_2 and CCS1 also TYPE_1; DOMESTIC_SOCKET must be listed explicitly.
- Time-based booking, 30-minute steps, 30 min–12 h, overlaps prevented transactionally (BR-BOOK-05).
- Price = max(hourly rate × hours, minimum price), calculated by backend, BigDecimal / DECIMAL(12,2), HALF_UP (BR-PAY-01/02).
- Booking confirmed only by verified payment response or signed webhook (BR-PAY-05).
- Default commission 12% deducted from Host share (BR-EARN-01); Driver refund 100% / 50% / 0% at ≥24 h / ≥2 h / <2 h (BR-CANC-01).
- Host earnings derived only from verified transactions (BR-EARN-02).

## 7. Dependencies

**Backend** (`backend/pom.xml`; versions managed by the Spring Boot 4.1.3 parent BOM): `spring-boot-starter-webmvc`, `-validation`, `-security`, `-data-jpa` (Hibernate 7.4.15.Final), `-flyway` + `flyway-mysql` (Flyway 12.4.0), `-actuator`, `mysql-connector-j` 26.10.0 (runtime), `springdoc-openapi-starter-webmvc-ui` 3.2.0 (outside the BOM, pinned in `springdoc.version`), `spring-boot-starter-security-oauth2-resource-server` (Spring Security's Nimbus JWT encoder/decoder; no other JWT library). Test: `spring-boot-starter-test` (JUnit 5, Mockito, AssertJ), `-webmvc-test`, `-security-test`, `spring-boot-testcontainers`, `testcontainers-junit-jupiter` / `testcontainers-mysql` 2.0.5. Build: Maven 3.9.16 via Maven Wrapper 3.3.4, `maven-failsafe-plugin` for `*IT` tests. Remaining starters from architecture §17 (mail, thymeleaf, imageio-webp) are added in the phase that first uses them.

**Frontend** (`frontend/package.json`, exact versions, `package-lock.json` committed): `react` 19.3.1, `react-dom` 19.3.1, `react-router` 8.5.3. Dev: `vite` 8.4.1, `@vitejs/plugin-react` 6.3.1, `typescript` 7.0.2, `vitest` 5.1.2, `jsdom` 31.0.1, `@testing-library/react` 16.3.3, `@testing-library/dom` 10.4.2, `@testing-library/jest-dom` 8.0.0, `@testing-library/user-event` 14.6.14, `@types/react` 19.3.3, `@types/react-dom` 19.3.0, `@types/node` 22.20.7. `leaflet` is added with the search/map feature. ESLint is deferred (not yet added).

**Tooling:** Java 21, Node.js ≥ 22.12 (Vite 8), MySQL 8.0+ (8.4 used for Docker/tests).

## 8. Implemented functionality

- Business analysis and requirements documentation (Phase 0).
- Architecture and API conventions documentation (Phase 1).
- Initial database schema (Phase 3): Flyway migrations V1–V11 creating 33 tables with keys, constraints, indexes and reference data; validated on MySQL 8.4 (Testcontainers + standalone, clean databases) and 8.0. Development seed data for the `dev` profile. No Java entities or business logic yet.
- Backend foundation (Prompt 6): profiles dev/test/prod, MySQL pool, JPA and Flyway settings, validated `app.*` properties, method/parameter validation errors, optimistic/pessimistic lock error mapping, `PageResponse`, request-id access logging and JSON logs in prod, CORS allow-list from environment, liveness/readiness probes (readiness checks MySQL), OpenAPI + Swagger UI (dev only by default).
- Authentication and authorization (Prompt 7, backend): registration (DRIVER role, profile row, terms acceptance, verification email), email verification and resend, login with BCrypt cost 12 (seeded cost-10 hashes upgraded on login), generic credential errors, lockout from settings, 15-minute HS256 JWT access tokens, rotating refresh tokens in an `HttpOnly; Secure; SameSite=Strict; Path=/api/v1/auth` cookie with reuse detection, logout and logout-all with immediate revocation, password reset and change, `GET /me`, admin deactivation/activation with audit log, `ADMIN_BOOTSTRAP_EMAIL`, URL role rules plus `@PreAuthorize`, Origin check on cookie endpoints, per-IP rate limit on public auth endpoints, daily token cleanup, bearer scheme in OpenAPI. Emails are not sent yet: `LoggingAuthEmailSender` logs the link in dev (the notification module will send them).
- User and profile management (Prompt 8, backend): own account with roles and profile (`/users/me`), owner-or-admin reads of any account, admin user search, roles view, personal information (name, city, language), mobile number (E.164 normalisation, re-verification on change), profile photo reference limited to the caller's namespace, HOME/BILLING address CRUD with soft delete and a limit of 10, password change and admin activation/deactivation in the `/users` group (reusing the auth module's services), and host capability on a driver account (`host_profiles` ACTIVE + HOST role). Migration V13 adds `user_profiles.city`.
- EV vehicle management (Prompt 9, backend): `/api/v1/vehicles` add, list, view, replace, delete (soft) and set default, with manufacturer, model, variant, optional registration number, connector types, battery capacity, AC and DC charging power and an image reference in the caller's `vehicles/{userId}/` namespace; owner-only access (`404` for others), limit of 10, first vehicle default, default moves to the oldest remaining one on delete, deletion blocked by active bookings; writes lock the owner's user row so the limit, single default and unique registration hold under concurrency. Public connector type list `GET /api/v1/public/connector-types` and `ConnectorCompatibility` + `VehicleService.findCompatibleConnectorTypes(userId, vehicleId)` for the later charger search and booking modules. Migration V14 adds the vehicle columns.
- Host onboarding (Prompt 10, backend): "become a host" on an existing driver account starts onboarding in DRAFT (HOST role added, DRIVER kept, no second account); individual/business host type; host profile; business details and address (one of the user's own addresses); identity and business registration documents uploaded as PDF/JPEG/PNG (content-sniffed, 5 MB, AES-256-GCM encrypted in private file storage, only type + last 4 characters in the database); payout bank account (encrypted, masked); Host Agreement acceptance (versioned, recorded with IP); onboarding progress with steps and next step; submission with missing-step reporting; admin review API (queue, details, audited document download, start review, verify, reject with reason, suspend, reinstate) with row locking, audit log and document deletion after the decision. Migration V15. The Prompt 8 host-capability endpoint now starts in DRAFT instead of ACTIVE. No frontend pages yet (no frontend auth).
- Charger listing management (Prompt 11, backend): `/api/v1/host/chargers` create (draft), replace, view, list own, submit, publish/resume, pause, archive; photos (upload, view, cover, delete) re-encoded as JPEG without metadata in `STORAGE_DIR` with metadata rows in `charger_images`; private CHARGER_SITE address per listing with a fixed obfuscated public location; connector types checked against the charger's AC/DC type; amenities; hourly price with optional minimum and price history; listing limit per host from `system_settings`; admin moderation API `/api/v1/admin/chargers` (queue, details, photos, edit, start review, approve, reject, suspend, reinstate, archive, all audited); public `GET /public/amenities`. Migration V16. Row locks (host row, then listing row) serialise listing changes. Known limitations: no frontend pages, no availability (weekly windows) yet so submission does not require it, no public discovery/detail endpoints, photo EXIF orientation is not applied (rotated phone photos may appear sideways), suspending a host does not change listing statuses (discovery must filter by host status), no notifications on review decisions.
- Project scaffolding (Phase 2): runnable backend skeleton (health endpoint, standard error body, request ids, deny-by-default stateless security, Flyway/JPA wired to MySQL) and frontend skeleton (router, typed API client with error parsing, CSS tokens, home page showing backend health). No business modules.
