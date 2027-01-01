# EVShare – Project Status

_Last updated: 2027-01-01 (single `main` branch; last completed prompt: 19)_

## Current phase

**Payments, ledger, host earnings and payouts (Prompt 20, backend): complete in code, not yet run against the real Razorpay sandbox** (that needs test keys, see README "Razorpay sandbox"). Until `PAYMENT_PROVIDER=razorpay` is set with keys, the production default (`none`) refuses bookings. Driver pages (Prompt 19) and host pages (Prompt 18) exist; the payment page cannot open Razorpay Checkout yet.

## Completed prompts

### Prompt 1 – Business analysis and requirements definition (2026-12-06)

**Scope:** Study the reference business model (co-charger.com), define roles, user journeys, functional and non-functional requirements, MVP vs future scope, business rules and edge cases. No code.

**Files created**
- `docs/business-requirements.md` – product summary, reference model comparison, roles, MVP scope (17 areas), future enhancements FE-01..FE-18, functional requirements with acceptance criteria (AUTH, PROF, VEH, HOST, CHG, APPR, SRCH, DET, AVL, BOOK, PAY, CANC, REF, SESS, REV, EARN, ADM, NOTIF), NFR-01..NFR-25, open questions Q1–Q7.
- `docs/user-journeys.md` – journeys J01–J21 with alternative/error flows; booking and charger lifecycle diagrams.
- `docs/business-rules.md` – rules BR-ACC, BR-CHG, BR-PRIV, BR-AVL, BR-BOOK, BR-PAY, BR-CANC/REF, BR-SESS, BR-REV, BR-EARN, BR-ADM; booking error codes; edge cases E01–E35.
- `project_details.md` – created (planned architecture, conceptual entities, rule summary).
- `PROJECT_STATUS.md` – created.
- `README.md` – created (minimal; installation steps to be added with code).
- `.gitignore` – created.

**Dependencies added:** none. **APIs:** none. **Database changes:** none.

**Tests executed:** none applicable (documentation only). Manual check: cross-references between FR, BR and journey IDs, and worked money examples (₹80/h × 2 h = ₹160.00; 12% commission ₹19.20; Host net ₹140.80; 50% refund case Host net ₹70.40).

**Key decisions taken** (made final in Prompt 2)
1. Instant booking in MVP (no Host accept/decline).
2. Commission default 12%, deducted from Host share; Driver pays listed price only.
3. Driver cancellation refunds: 100% ≥ 24 h, 50% ≥ 2 h, 0% < 2 h; Host/Admin-initiated cancellations refund 100%.
4. Payment hold 10 min; booking lead time 30 min; horizon 30 days; durations 30 min–12 h.
5. Earnings available 7 days after completion; payouts recorded manually by Admin in MVP.
6. Default currency INR (configurable).

### Prompt 2 – Application architecture design (2026-12-06)

**Scope:** Design the technical architecture (modular monolith) for frontend, backend, database, authentication, authorization, booking, payment, image storage, notifications, maps; frontend–backend communication, API versioning, error conventions, environment configuration, dev/prod environments, booking concurrency strategy, Mermaid diagrams. No code.

**Files created**
- `docs/architecture.md` – sections 1–18: system overview, frontend structure, backend package-by-module layout and dependency rules, MySQL design (isolation, UTC, DECIMAL, Flyway, key constraints/indexes, ER diagram), JWT + refresh-cookie auth, three-layer authorization, booking flow / state machine / **concurrency strategy (charger-row `SELECT … FOR UPDATE`)**, provider-neutral payment design, image pipeline, outbox notifications, Leaflet + proxied geocoding, scheduled jobs, environment variables, dev/test/prod environments, testing approach, dependency list, decisions AD-01..AD-10. 10 Mermaid diagrams (all render with Mermaid 11).
- `docs/api-conventions.md` – versioning, URL design and audience prefixes, methods/status codes, error body, money/time/id formats, pagination, auth headers, idempotency, request ids, rate limits, response privacy, webhooks, health.

**Files modified**
- `project_details.md` – architecture summary, docs table, planned folders, entities (auth/outbox fields), API and dependency pointers.
- `PROJECT_STATUS.md` – this entry.
- `README.md` – documentation links and planned stack versions.
- `docs/business-requirements.md` – open questions Q1, Q2, Q4, Q5 marked decided.

**Dependencies added:** none (planned list in docs/architecture.md §17; versions pinned at scaffolding). **APIs:** none implemented (conventions only). **Database changes:** none (design only).

**Tests executed:** none applicable (documentation only). Manual checks: every requirement ID referenced exists in Phase 0 docs; all 10 Mermaid blocks rendered successfully with Mermaid 11 in headless Chromium (3 syntax errors found and fixed); no contradiction with business-rules.md (booking codes, BR-BOOK-05 lock strategy, BR-PRIV, BR-PAY-05..07).

**Decisions taken**
The user delegated product and technical decisions to Claude (2026-12-06), so all are final:
- AD-01..AD-10 in docs/architecture.md §18.
- Q2 payment provider: **Razorpay** (INR, UPI, signed webhooks) behind `PaymentGateway`.
- Q5 maps: **Leaflet** + configurable OSM-compatible tiles; geocoding via backend to a Nominatim-compatible API (public OSM/Nominatim in dev, commercial OSM-based service such as LocationIQ in production).
- Q1 launch market India, currency INR. Q4 taxes out of MVP, amounts tax-inclusive.
- Phase 0 defaults confirmed final: instant booking, 12% commission from Host share, refunds 100/50/0% at ≥24 h/≥2 h/<2 h, manual payouts, 30-min slots, 10-min hold.

### Prompt 3 – Project foundation / scaffolding (2026-12-06)

**Scope:** Monorepo structure (`frontend/`, `backend/`, `database/`, `scripts/`, `docs/`), React + TypeScript + Vite app, Spring Boot Maven project with Maven Wrapper, environment configuration, git ignore rules, pinned versions, start-up verification. No business modules. Git already initialised (skipped). Also delivered the infrastructure items from the previous "Next prompt": global error handler, request-id filter, `/api/v1/health`, typed API client with error parsing.

**Files created**
- `backend/`: `pom.xml`, `mvnw`, `mvnw.cmd`, `.mvn/wrapper/maven-wrapper.properties`, `.gitattributes`; `EvShareApplication`, `common/config/ClockConfig`, `common/error/{ErrorCode, ApiException, ErrorResponse, ErrorResponseFactory, GlobalExceptionHandler}`, `common/web/RequestIdFilter`, `security/SecurityConfig`; `application.yml`, `application-dev.yml`, `application-prod.yml`, `db/migration/.gitkeep`; tests `GlobalExceptionHandlerTest`, `RequestIdFilterTest`, `EvShareApplicationIT`.
- `frontend/`: `package.json`, `package-lock.json`, `.npmrc`, `vite.config.ts`, `tsconfig.json`, `tsconfig.app.json`, `tsconfig.node.json`, `index.html`; `src/main.tsx`, `src/vite-env.d.ts`, `src/app/{App, routes, HomePage, NotFoundPage}.tsx`, `src/api/{client, errors}.ts`, `src/styles/{tokens, global}.css`, `src/test/setup.ts`; tests `src/api/client.test.ts`, `src/app/HomePage.test.tsx`.
- `database/compose.yaml`, `database/create-database.sql`, `database/README.md`.
- `scripts/check-prerequisites.mjs`, `scripts/README.md`.
- `.env.example`.

**Files modified:** `.gitignore`, `README.md` (full setup/run/test/deploy instructions), `project_details.md` (folder structure, configuration, endpoints, error codes, dependencies, implemented functionality), `PROJECT_STATUS.md`.

**Dependencies added (pinned):** Spring Boot 4.1.3 parent (webmvc, validation, security, data-jpa, flyway + flyway-mysql, actuator, mysql-connector-j; test: starter-test, webmvc-test, security-test, testcontainers mysql/junit-jupiter); Maven 3.9.16 via Wrapper 3.3.4 (SHA-256 verified). Frontend: react/react-dom 19.3.1, react-router 8.5.3; dev: vite 8.4.1, @vitejs/plugin-react 6.3.1, typescript 7.0.2, vitest 5.1.2, jsdom 31.0.1, Testing Library (react 16.3.3, dom 10.4.2, jest-dom 8.0.0, user-event 14.6.14), @types/*. Full list in project_details.md §7.

**APIs:** `GET /api/v1/health` (public). All other paths return `401 UNAUTHENTICATED` in the standard error body. `X-Request-Id` on every response.

**Database changes:** none (Flyway configured, no migrations yet; Hibernate `validate`).

**Tests executed (actual results)**
- `backend ./mvnw verify`: 7 unit/slice tests passed (GlobalExceptionHandlerTest 5, RequestIdFilterTest 2) + 2 integration tests passed (EvShareApplicationIT against MySQL 8.4 in Testcontainers: health 200 `{"status":"UP"}` with `X-Request-Id`, protected path 401 `UNAUTHENTICATED`). BUILD SUCCESS. One fix during the run: Actuator probe groups appeared in the health body; disabled `management.endpoint.health.probes`.
- `frontend npm test`: 5 tests passed (client 3, HomePage 2). `npm run typecheck` and `npm run build` passed (JS 82 KB gzipped).
- Manual start-up check: MySQL 8.4 via `database/compose.yaml`; `./mvnw spring-boot:run` started in ~4 s with profile `dev` and Flyway connected; `npm run dev` served the app; `/api/v1/health` returned UP both directly and through the Vite proxy; headless Chromium showed "Backend: UP" on the home page.
- Verified on Linux only. Cross-platform measures: Maven Wrapper (`mvnw.cmd` for Windows), `.gitattributes` line endings, Node `path` APIs, no shell scripts needed for development.

**Decisions**
- Single `.env` at the repository root for backend and frontend (Vite `envDir`), instead of a separate `frontend/.env.example` as sketched in architecture §2.2.
- Production deployment scripts will go in `scripts/deploy/` (architecture §15.2 said `deploy/`).
- Spring profile defaults to `dev`; `SPRING_PROFILES_ACTIVE` must be a real environment variable (values imported from `.env` cannot activate profiles).
- Spring Boot 4.1.3 chosen (latest 4.1.x; 4.2.0 exists but architecture fixed 4.1). TypeScript 7.0.2 (current stable).
- Starters not yet needed (mail, thymeleaf, oauth2-resource-server, springdoc, imageio-webp), `leaflet` and ESLint are deferred to the phases that use them.

### Prompt 4 – Initial MySQL database schema (2026-12-06)

**Scope:** Normalized MySQL 8 / InnoDB schema for users, roles, user profiles, addresses, vehicles, host profiles, host verification, charger listings, connectors, images, amenities, pricing, availability rules, blocked dates, booking holds, bookings, booking status history, booking price breakdown, payments, refunds, host earnings, host payouts, commission rules, reviews, notifications, conversations, messages, admin audit logs and system settings, as Flyway migrations run by the backend. No Java business logic. No destructive migrations.

**Files created**
- `backend/src/main/resources/db/migration/`: `V1__users_profiles_addresses_vehicles.sql`, `V2__host_profiles_and_verification.sql`, `V3__charger_listings.sql`, `V4__commission_rules_and_system_settings.sql`, `V5__bookings.sql`, `V6__payments_and_refunds.sql`, `V7__host_earnings_and_payouts.sql`, `V8__reviews_messaging_notifications.sql`, `V9__admin_audit_logs.sql`, `V10__seed_reference_data.sql`.
- `backend/src/test/java/com/evshare/database/SchemaMigrationIT.java` – 23 Testcontainers tests of structure, seed data and constraints.
- `docs/database-design.md` – conventions, migration map, Mermaid ER diagram, per-table purpose/constraints/indexes, overlap query with holds, deletion and integrity policy, seed data, operations, differences from architecture §4, deferred tables, validation.
- `docs/database-er-diagram.svg`, `docs/database-er-diagram.png` – ER diagram rendered from the Mermaid source with Mermaid 11.

**Files modified**
- `docs/architecture.md` – §4.2 points to database-design.md as authoritative; §4.3, §7.1, §7.3, §13 use `booking_holds` instead of `bookings.hold_expires_at`.
- `project_details.md` – current state, docs table, folder structure, §4 now describes the implemented schema, implemented functionality.
- `database/README.md`, `README.md` – migration status and doc links.
- `PROJECT_STATUS.md` – this entry.
- Removed `backend/src/main/resources/db/migration/.gitkeep` (folder now has files).

**Dependencies added/changed:** none. **APIs created/changed:** none.

**Database changes**
- 33 tables, 60 foreign keys, 89 CHECK constraints, 126 indexes (incl. PK/unique). All InnoDB, `utf8mb4_0900_ai_ci`, UTC `DATETIME(6)`, money `DECIMAL(12,2)`, percentages `DECIMAL(5,2)`, `created_at`/`updated_at` (append-only logs: `created_at` only), `version` on mutable aggregates.
- Seed data only: roles DRIVER/HOST/ADMIN, 8 connector types, 10 amenities, GLOBAL commission 12.00%, 21 platform settings matching the decided defaults (10-min hold, 30-min slots, refunds 24 h/2 h/50%, 7-day earnings hold, …). No users or business data.
- Design decisions (all documented in database-design.md §9): payment hold in its own `booking_holds` table (overlap query updated); `payments` + `refunds` instead of one `payment_transactions` table; price and commission history tables referenced by bookings as immutable snapshots; exact address and coordinates in `addresses` (private), only obfuscated coordinates on `chargers`; partial unique rules via generated marker columns; composite FKs so reviews/conversations always match the booking's charger; no triggers (no extra MySQL privileges needed).
- Deferred to their phases: `refresh_tokens`, `email_verification_tokens`, `password_reset_tokens`, `terms_acceptances`, `payment_webhook_events`, `issues`, `review_reports`.

**Tests executed (actual results)**
- `backend ./mvnw verify`: BUILD SUCCESS. Unit tests 7/7 passed (GlobalExceptionHandlerTest 5, RequestIdFilterTest 2). Integration tests 25/25 passed against MySQL 8.4 in Testcontainers: `SchemaMigrationIT` 23 (10 migrations successful; table set, engine and collation; timestamp types and audit columns; no FLOAT/DOUBLE and all amounts DECIMAL(12,2); no cascade on financial tables; overlap query can use `ix_bookings_overlap`; seed data; full booking→payment→earnings→refund→payout→review→conversation→notification→audit graph accepted; 20+ invalid writes rejected) and `EvShareApplicationIT` 2 (Hibernate `validate` + health still pass with the schema).
- First run of the new IT failed to start because `webEnvironment = NONE` cannot build the existing `SecurityFilterChain`; switched to the default mock web environment. One assertion fixed (`flyway_schema_history.success` is read as Boolean).
- Manual: the packaged app (`java -jar target/evshare.jar`, dev profile) migrated a standalone MySQL 8.4.7 (UTC, READ-COMMITTED) as the non-root `evshare` user: "Successfully applied 10 migrations … now at version v10", health UP; second start "Schema is up to date. No migration necessary."
- Manual: the ten SQL files applied in order with the `mysql` client to MySQL 8.0.46 without errors (33 tables, 21 settings).
- Frontend not touched; not re-run.

**Known limitations**
- Rules that span rows cannot be enforced by MySQL constraints without triggers and are left to services: booking overlap (charger-row lock, architecture §7.3), non-overlapping weekly windows, refund total ≤ payment, price items summing to the booking total, discoverability across user/host/charger status.
- `charger_pricing` and `commission_rules` rows are immutable by convention (services must close and insert, never update a referenced row).
- Messaging tables exist but messaging is not an MVP feature yet.
- Verified on Linux only (Docker MySQL); the SQL uses no OS-specific features.

### Prompt 5 – Database validation and development seed data (2026-12-06)

**Scope:** Review all migrations (foreign keys, indexes, unique constraints, money precision, timestamps, booking constraints, ordering); add repeatable development seed data (1 admin, 2 drivers, 2 hosts, vehicles, chargers, connectors, amenities, availability) with documented temporary passwords; verify on clean databases; update docs; commit.

**Review findings** (details in docs/database-design.md §12): ordering, timestamps, money precision, index coverage and unique keys were correct. Five cross-table gaps were found and fixed in a **new additive migration** (applied migrations were not edited):
1. A booking could use another user's vehicle → composite FK `(vehicle_id, driver_user_id)` → `vehicles (id, user_id)`.
2. Booking length had no upper bound → `CHECK TIMESTAMPDIFF(MINUTE) BETWEEN 30 AND 1440` (business max 12 h stays a setting).
3. Payments, refunds and earnings could use a different currency than their booking → composite FKs on `(…, currency)`.
4. A payment-sourced earning could reference another booking's payment → composite FK `(payment_id, booking_id)` → `payments (id, booking_id)`.
5. A hold could expire before it was created → `CHECK (expires_at > created_at)`.

**Files created**
- `backend/src/main/resources/db/migration/V11__cross_table_integrity.sql`.
- `backend/src/main/resources/db/dev-seed/R__dev_seed_data.sql` – Flyway repeatable migration, insert-if-missing, dev profile only.
- `backend/src/test/java/com/evshare/database/DevSeedDataIT.java` – 6 tests with the `dev` profile.

**Files modified**
- `backend/src/main/resources/application-dev.yml` – Flyway locations `classpath:db/migration,classpath:db/dev-seed`.
- `backend/src/main/resources/application-prod.yml` – Flyway locations pinned to `classpath:db/migration`.
- `backend/src/test/java/com/evshare/database/SchemaMigrationIT.java` – expects V1–V11 in order and no repeatable migration; 4 new tests for V11; hold inserts use a future expiry.
- `docs/database-design.md` (v1.1: V11, totals, §12 validation review, §13 dev seed and credentials), `database/README.md` (dev seed + logins), `README.md`, `project_details.md`, `PROJECT_STATUS.md`.

**Dependencies:** none added. **APIs:** none.

**Database changes:** V11 adds 3 unique keys, 5 foreign keys, 2 check constraints (totals now 65 FKs, 91 checks, 132 indexes). Dev seed (dev profile only): 5 users, 5 profiles, 8 role grants, 2 host profiles, 2 host verifications, 3 addresses, 4 chargers, 5 connectors, 8 amenity links, 4 prices, 26 availability rules, 4 vehicles, 8 vehicle connectors.

**Temporary development passwords** (also in docs/database-design.md §13 and database/README.md; fictional `.test` accounts, never for deployed environments): `admin@evshare.test` / `EvShareDev-Admin-2026!`; `driver1|driver2@evshare.test` / `EvShareDev-Driver-2026!`; `host1|host2@evshare.test` / `EvShareDev-Host-2026!`.

**Tests executed (actual results)**
- `backend ./mvnw verify`: BUILD SUCCESS. Unit 7/7 passed. Integration 35/35 passed on MySQL 8.4 (Testcontainers, a fresh database per test class): `SchemaMigrationIT` 27, `DevSeedDataIT` 6, `EvShareApplicationIT` 2. During the work `DevSeedDataIT` failed once because the test expected 31 availability rules; the seed creates 26 (7+7+7+5), so the expectation was corrected.
- Clean databases, packaged app against standalone MySQL 8.4.7 as non-root user: `dev` profile on an empty database applied 12 migrations (V1–V11 + seed), health UP; second start "Schema is up to date"; `prod` profile on another empty database applied 11 migrations, 0 users, no repeatable-migration row.
- MySQL 8.0.46: V11 and the seed (twice) applied with the `mysql` client without errors (5 users, 26 rules).
- Frontend not touched; not re-run.

**Known limitations**
- The seed stores BCrypt hashes in `$2a$` format without a `{bcrypt}` prefix; the auth phase must configure its encoder accordingly.
- No seeded bookings, payments or reviews (created through app flows later). No charger images (no files in the repository).
- Business rules spanning rows remain service-level (see docs/database-design.md §6).

### Prompt 6 – Spring Boot backend foundation (2026-12-06)

**Scope:** Application profiles, MySQL connectivity, Spring Data JPA, Flyway, validation, centralized exception handling, standard API response/error convention, logging, CORS from environment variables, Actuator health endpoints, OpenAPI/Swagger, secure application properties. No authentication or business modules.

**Already in place from Prompts 3–5 (verified in source, kept):** MySQL datasource, JPA `validate`, Flyway V1–V11, validation starter, `GlobalExceptionHandler` + `ErrorResponse` + `ErrorCode`, `X-Request-Id`, health at `/api/v1/health`, prod profile without secret defaults. This prompt filled the gaps below.

**Implemented**
1. Profiles: new `application-test.yml` (used by all ITs, no seed data, API docs on, quiet logs); prod now trusts `X-Forwarded-*` (`forward-headers-strategy: native`), turns API docs off and logs JSON.
2. MySQL: named Hikari pool with `DB_POOL_MAX_SIZE`, `DB_POOL_MIN_IDLE`, `DB_CONNECTION_TIMEOUT_MS`, 30-min max lifetime.
3. JPA: `show-sql: false`, JDBC batch size 50, ordered inserts/updates (still `validate`, no open-in-view).
4. Flyway: explicit `validate-on-migrate`, `clean-disabled`, no baseline, no out-of-order.
5. Validation: method validation errors (`@RequestParam`/`@PathVariable`/`@RequestHeader` constraints), `ConstraintViolationException` from `@Validated` services, missing headers → `VALIDATION_FAILED` with field errors.
6. Exception handling: `OptimisticLockingFailureException` → `409 CONCURRENT_MODIFICATION`; `PessimisticLockingFailureException` (lock wait timeout, deadlock) → `503 TRY_AGAIN`; new codes added to `ErrorCode`.
7. Response convention: `PageResponse<T>` `{items, page, size, totalItems, totalPages}` (api-conventions §7); single resources stay unwrapped; Jackson `NON_NULL`; Spring's own error attributes fully hidden.
8. Logging: request id on every log line (`logging.pattern.correlation`), one access line per request (no query string), JSON (`logstash`) in prod, `LOG_LEVEL_ROOT`/`LOG_LEVEL_APP`/`LOG_FORMAT`.
9. CORS: `CORS_ALLOWED_ORIGINS` allow-list (exact origins, wildcard/paths rejected at startup), credentials, exposed `X-Request-Id`; empty by default (same-origin SPA).
10. Actuator: `/api/v1/health/liveness` and `/api/v1/health/readiness` (readiness includes MySQL; 503 when it is down).
11. OpenAPI: springdoc 3.2.0, `/api/v1/openapi.json` and Swagger UI `/api/v1/docs`; `OPENAPI_ENABLED`, on in dev/test, off in prod.
12. Secure properties: `AppProperties` validated `@ConfigurationProperties` record (fail fast on bad currency, time zone, CORS origin); prod has no credential defaults; `.env` stays git-ignored; no secrets in the repository.

**Files created**
- `backend/src/main/java/com/evshare/common/config/AppProperties.java`, `common/config/OpenApiConfig.java`, `common/web/CorsConfig.java`, `common/api/PageResponse.java`
- `backend/src/main/resources/application-test.yml`
- Tests: `common/config/AppPropertiesTest.java`, `common/web/CorsConfigTest.java`, `common/api/PageResponseTest.java`, `ProdProfileIT.java`

**Files modified**
- `backend/pom.xml` (springdoc), `EvShareApplication.java` (`@ConfigurationPropertiesScan`), `common/error/ErrorCode.java`, `common/error/GlobalExceptionHandler.java`, `common/web/RequestIdFilter.java`, `security/SecurityConfig.java`
- `application.yml`, `application-dev.yml`, `application-prod.yml`
- Tests: `EvShareApplicationIT.java`, `common/error/GlobalExceptionHandlerTest.java`, `common/web/RequestIdFilterTest.java`
- `.env.example`, `README.md`, `project_details.md`, `docs/api-conventions.md` (§2 Swagger UI path and toggle), `PROJECT_STATUS.md`

**Dependencies added:** `org.springdoc:springdoc-openapi-starter-webmvc-ui` 3.2.0 (built against Spring Boot 4.1.2; 3.2.1 targets Boot 4.2 so was not used). No frontend changes.

**APIs created/changed:** `GET /api/v1/health/liveness`, `GET /api/v1/health/readiness` (new, public); `GET /api/v1/health` body now also lists `groups` (`{"groups":["liveness","readiness"],"status":"UP"}`; the frontend reads only `status`); `GET /api/v1/openapi.json`, `GET /api/v1/docs` (dev/test only by default). New error codes `CONCURRENT_MODIFICATION` (409), `TRY_AGAIN` (503).

**Database changes:** none.

**Tests executed (actual results)**
- `backend ./mvnw verify` (Docker + MySQL 8.4 via Testcontainers): unit/slice 26/26 passed (GlobalExceptionHandlerTest 11, AppPropertiesTest 6, CorsConfigTest 4, RequestIdFilterTest 3, PageResponseTest 2). Integration 40/41 on the first run: SchemaMigrationIT 27, DevSeedDataIT 6, ProdProfileIT 2 passed; EvShareApplicationIT 5/6, because the health body now includes `groups`. The assertion was corrected and EvShareApplicationIT was re-run alone: 6/6 passed, BUILD SUCCESS. No main code changed after the full run.
- Manual, packaged JAR against a standalone MySQL 8.4 container, `.env` in the repository root: dev profile applied 12 migrations (V1–V11 + seed) and started in 6.8 s; `/health`, `/health/liveness`, `/health/readiness` 200; `/api/v1/docs` 302 → Swagger UI 200; `/api/v1/openapi.json` 200; CORS preflight from the configured origin 200 with `Access-Control-Allow-*` headers; `/api/v1/me` 401 standard body; log lines carry the request id. With MySQL paused, readiness returned `503 {"status":"DOWN"}` while liveness stayed 200; after unpausing readiness was 200 again.
- Manual, prod profile on an empty database: started, `/api/v1/openapi.json` 404, logs written as JSON lines with `requestId`.
- Frontend not touched; not re-run.

**Known limitations**
- Text-format log lines outside a request show empty brackets `[]` where the request id would be.
- Swagger UI has no authentication scheme yet (added with JWT in the auth phase).
- Verified on Linux only (Testcontainers + Docker MySQL); configuration uses no OS-specific paths.

### Prompt 7 – Authentication and authorization (2026-12-06)

**Scope:** Spring Security authentication and authorization: registration, login, logout, password hashing, JWT access tokens, secure refresh tokens with rotation, password reset and email verification architecture, role-based access control (ADMIN, DRIVER, HOST; one account can be DRIVER and HOST), account activation/deactivation, authentication error handling; DTOs, services, controllers, tests. Not in scope (not built): user profile, host, charger modules, frontend pages.

**Implemented**
1. **Migration V12** (additive): `auth_sessions` (one per login = refresh-token family, revocation reason), `refresh_tokens`, `email_verification_tokens`, `password_reset_tokens` (all SHA-256 hashes of 256-bit random tokens), `terms_acceptances`.
2. **Registration** `POST /auth/register`: email trimmed/lower-cased and unique (409), password policy BR-ACC-02, BCrypt cost 12, `PENDING_VERIFICATION`, `user_profiles` row (full name), DRIVER role, terms + privacy acceptance rows, verification email after commit.
3. **Email verification**: 24 h single-use link `{APP_BASE_URL}/verify-email#token=…`, `POST /auth/verify-email` activates the account, `/verify-email/resend` (same 202 for unknown emails, max 5 per hour). No mail sender exists yet: `AuthEmailSender` interface with `LoggingAuthEmailSender`, which logs the link only in dev (`AUTH_LOG_TOKEN_LINKS`).
4. **Login** `POST /auth/login`: generic `401 INVALID_CREDENTIALS` for unknown email, deleted account or wrong password (dummy BCrypt check against timing leaks); atomic failed-login counter, 5 failures → `423 LOGIN_LOCKED` for 15 minutes (`system_settings`); suspended → `403 ACCOUNT_SUSPENDED` (only with the right password); unverified users may log in (FR-AUTH-08); weaker stored hashes (dev seed cost 10) re-hashed at cost 12.
5. **Tokens**: HS256 JWT (Spring Security Nimbus encoder/decoder, `JWT_SECRET` ≥ 32 bytes, required in prod; random per run in dev/test), 15 minutes, claims `sub`, `sid`, `tv`, `iss`, no roles. Refresh token 14 days in cookie `evs_refresh` (`HttpOnly; Secure; SameSite=Strict; Path=/api/v1/auth`), rotated on every `POST /auth/refresh` under a row lock; a reused token revokes the whole session (`REUSE_DETECTED`); a failed refresh clears the cookie.
6. **Per-request check** (`DatabaseAccessTokenAuthenticator`): user exists, not suspended (403) or deleted, `token_version` matches, session not revoked; roles loaded from `user_roles` → `ROLE_DRIVER`/`ROLE_HOST`/`ROLE_ADMIN`; `CurrentUser` principal with `requireVerifiedEmail()` for later modules.
7. **Logout** (`/auth/logout`, cookie) revokes the session and its access tokens immediately; **logout-all** (bearer) revokes every session and bumps `token_version`. **Password reset** (`/password-reset/request` same 202 for all; `/confirm` 30-min single-use token) and **change** (`POST /me/password`, current password required) revoke other sessions / all access tokens.
8. **Authorization**: URL rules (`/auth/*` public endpoints, `/admin/**` ADMIN, `/host/**` HOST, everything else authenticated) plus `@EnableMethodSecurity` (`@PreAuthorize` on the admin controller). Admin `POST /admin/users/{id}/deactivate|activate` with reason, audit log rows, no self-deactivation, at least one active admin kept. `ADMIN_BOOTSTRAP_EMAIL` grants the first admin at startup.
9. **CSRF / browser security**: no cookie authenticates API calls (CSRF token disabled); cookie endpoints check `Origin`/`Referer` against `APP_BASE_URL` + `CORS_ALLOWED_ORIGINS` (`403 ORIGIN_NOT_ALLOWED`); bearer tokens ignored on public auth endpoints; `Cache-Control: no-store` on token responses; tokens in emailed links are in the URL fragment.
10. **Errors**: one entry point / access-denied handler with the standard body: `UNAUTHENTICATED`, `TOKEN_EXPIRED` (client refreshes), `ACCOUNT_SUSPENDED`, `FORBIDDEN`, plus `WWW-Authenticate: Bearer`. New codes listed in project_details.md §5. `ApiException.invalidField` for service-side field errors.
11. **Abuse limits and housekeeping**: in-memory per-IP limit (10/min) on login/register/verify/reset → `429 RATE_LIMITED` + `Retry-After`; daily `AuthTokenCleanupJob` (`@EnableScheduling`, off in tests).
12. OpenAPI: bearer security scheme; auth endpoints documented.

**Files created**
- `backend/src/main/resources/db/migration/V12__auth_sessions_and_tokens.sql`
- `backend/src/main/java/com/evshare/user/`: `User`, `UserStatus`, `RoleCode`, `Role`, `UserRole`, `UserProfile`, `UserRepository`, `RoleRepository`, `UserRoleRepository`, `UserProfileRepository`, `UserAccountService`
- `backend/src/main/java/com/evshare/auth/`: `AuthController`, `MeController`, `AdminAccountController`; DTOs `RegisterRequest`, `LoginRequest`, `EmailRequest`, `TokenRequest`, `PasswordResetConfirmRequest`, `ChangePasswordRequest`, `AccountStatusRequest`, `AccountResponse`, `AuthTokenResponse`; `AuthService`, `AuthSessionService`, `AccessTokenService`, `DatabaseAccessTokenAuthenticator`, `EmailVerificationService`, `PasswordResetService`, `AccountStatusService`, `AuthEmailSender`, `LoggingAuthEmailSender`, `AuthProperties`, `JwtConfig`, `AuthSettings`, `PasswordPolicy`, `SecureTokens`, `RefreshCookies`, `RequestOriginVerifier`, `AuthRateLimitFilter`, `AdminBootstrap`, `AuthTokenCleanupJob`, `AfterCommit`; entities `AuthSession`, `RefreshToken`, `EmailVerificationToken`, `PasswordResetToken`, `TermsAcceptance` and their repositories
- `backend/src/main/java/com/evshare/security/`: `CurrentUser`, `CurrentUserAuthentication`, `AccessTokenAuthenticator`, `ApiAuthenticationException`, `SecurityErrorHandlers`
- `backend/src/main/java/com/evshare/common/audit/AuditLogService.java`, `common/config/SchedulingConfig.java`
- Tests: `auth/AuthFlowIT`, `auth/AuthorizationWebMvcTest`, `auth/AuthServiceTest`, `auth/AccountStatusServiceTest`, `auth/AccessTokenServiceTest`, `auth/AdminBootstrapTest`, `auth/AuthRateLimitFilterTest`, `auth/PasswordPolicyTest`, `auth/RequestOriginVerifierTest`, `auth/SecureTokensTest`, `auth/AuthTestData`, `security/CurrentUserTest`, `security/WebSecurityTestConfig`, `security/SecurityErrorHandlersTestAccess`

**Files modified**
- `backend/pom.xml` (OAuth2 resource server starter), `security/SecurityConfig.java`, `common/error/ErrorCode.java` (12 codes), `common/error/ApiException.java` (field errors), `common/error/GlobalExceptionHandler.java`, `common/config/OpenApiConfig.java` (bearer scheme)
- `application.yml`, `application-dev.yml`, `application-test.yml`, `application-prod.yml` (`app.auth.*`, `app.scheduling.enabled`)
- Tests: `EvShareApplicationIT` (12 migrations), `ProdProfileIT` (test JWT key, prod auth settings), `database/SchemaMigrationIT` (V12 tables), `database/DevSeedDataIT` (seed accounts log in, hash upgrade), `common/error/GlobalExceptionHandlerTest` and `common/web/CorsConfigTest` (use `WebSecurityTestConfig`)
- Docs: `.env.example`, `README.md`, `project_details.md`, `docs/architecture.md` (§5.1, §5.3, §6.1), `docs/api-conventions.md` (§3.3, §4, §8), `docs/database-design.md` (§3, §5.10, §10, §11), `docs/business-rules.md` (BR-ACC-02), `database/README.md`, `PROJECT_STATUS.md`

**Dependencies added:** `org.springframework.boot:spring-boot-starter-security-oauth2-resource-server` (version from the Spring Boot 4.1.3 BOM; brings Spring Security OAuth2 resource server/JOSE and Nimbus JOSE+JWT). No frontend changes.

**APIs created:** `POST /api/v1/auth/register`, `/login`, `/refresh`, `/logout`, `/logout-all`, `/verify-email`, `/verify-email/resend`, `/password-reset/request`, `/password-reset/confirm`; `GET /api/v1/me`, `POST /api/v1/me/password`; `POST /api/v1/admin/users/{userId}/deactivate`, `/activate`. **Changed:** all other `/api/v1/**` paths now accept a bearer token; `/api/v1/admin/**` requires ADMIN, `/api/v1/host/**` requires HOST; `/api/v1/public/**` is open.

**Database changes:** V12 adds 5 tables, 5 foreign keys, 9 check constraints (totals 38 tables, 70 FKs, 100 checks, 149 indexes on MySQL 8.4.13). No existing table changed. Seeded password hashes are upgraded from cost 10 to 12 on first login (same passwords).

**Tests executed (actual results)**
- `backend ./mvnw verify` (Docker + MySQL 8.4 via Testcontainers): unit/slice **80/80 passed** (new: AuthorizationWebMvcTest 12, AuthServiceTest 7, AccountStatusServiceTest 5, AccessTokenServiceTest 4, AdminBootstrapTest 2, AuthRateLimitFilterTest 3, PasswordPolicyTest 10, RequestOriginVerifierTest 5, SecureTokensTest 3, CurrentUserTest 3; existing 26). Integration **57/57 passed**: AuthFlowIT 14 (register/verify/login, duplicates and policy, no account enumeration, generic login error, lockout, refresh rotation + reuse revocation + cookie attributes, logout, logout-all, foreign Origin, password reset, password change, DRIVER+HOST on one account with role rules, admin deactivation/activation with audit), SchemaMigrationIT 27, DevSeedDataIT 7, EvShareApplicationIT 6, ProdProfileIT 3. BUILD SUCCESS.
- Failures found and fixed during the work: existing `@WebMvcTest` slices picked up the token authenticator (fixed with `AccessTokenAuthenticator` interface + `WebSecurityTestConfig`); refresh reuse returned 500 because the inner transactional method marked the transaction rollback-only (fixed with `noRollbackFor`); Origin check did not normalise default ports; `ProdProfileIT` failed because prod now requires `JWT_SECRET` (test supplies one). After the last full run only unused import lines were removed from main code; `./mvnw test` was re-run and passed.
- The V1–V12 SQL files were also applied with the `mysql` client to a clean MySQL 8.4.13 to count objects.
- Frontend not touched; not re-run. Verified on Linux only.

**Known limitations**
- Emails are not sent: links are logged in dev only; production needs the notification module (outbox + SMTP) before users can verify or reset (`AuthEmailSender` is the integration point).
- The frontend has no auth UI yet; the SPA must run one refresh at a time (parallel refreshes with the same cookie count as reuse).
- Rate limiting is in memory (single instance); Nginx `limit_req` is still needed in production.
- Deactivating a user does not yet cancel bookings or hide listings (BR-ACC-07); added with those modules. HOST is granted only by data today (dev seed); host onboarding will grant it.
- Access tokens are signed with one symmetric key; rotating `JWT_SECRET` logs everyone out after at most 15 minutes (refresh tokens keep working, so users get new tokens silently).

### Prompt 8 – User and profile management (2026-12-06)

**Scope:** view own profile, update personal information, mobile number and profile photo reference, manage addresses, change password, account activation/deactivation, view roles, enable host capability on a driver account; API groups `/api/v1/users`, `/api/v1/profile`, `/api/v1/addresses`; own data only unless admin; DTO validation; no password hashes, refresh tokens or verification data in responses; unit and integration tests; Swagger and docs. Built on branch `claude/project-thread-mrupix` (Prompt 7).

**Implemented**
1. **Users** (`user/UserController`, `UserDirectoryService`): `GET /users/me` (account, roles, profile), `GET /users/me/roles`, `GET /users/{id}` and `/users/{id}/roles` for the owner or an admin (others `403 FORBIDDEN`), admin-only `GET /users` search (`q` on email or name with LIKE wildcards matched literally, `status`, `role`, paging 1–100, newest first, roles loaded in one query per page). `CurrentUser.requireSelfOrAdmin` is the shared owner-or-admin check.
2. **Profile** (`ProfileService`, `ProfileController`, always the caller's own profile): `GET/PUT /profile` (full name, city, preferred locale; email read-only), `PUT /profile/phone` (separators stripped, `00` → `+`, E.164 required, a changed number loses its verification), `PUT/DELETE /profile/photo` (key must be `avatars/{ownUserId}/{uuid}.jpg`, so a profile cannot point at another user's file or a private document).
3. **Addresses** (`address` module): `GET/POST /addresses`, `GET/PUT/DELETE /addresses/{id}`, admin/owner read `GET /users/{id}/addresses`. HOME and BILLING only (CHARGER_SITE belongs to charger listings), IN default with 6-digit PIN check, paired coordinates with ≤ 6 decimals, max 10 per user (`422 ADDRESS_LIMIT_REACHED`), soft delete; another user's address is `404` (ids cannot be probed).
4. **Password change and activation/deactivation reuse the auth module** (no duplicated logic): `POST /users/me/password` calls `AuthService.changePassword` (same as `/me/password`); `AdminAccountController` now also answers on `POST /users/{id}/deactivate|activate` (ADMIN via `@PreAuthorize`, audit log, last-admin and self rules unchanged).
5. **Host capability** (`host` module, capability fields of `host_profiles` only): `GET/POST /users/me/host-capability` requires ACTIVE + verified email (BR-ACC-05) and a mobile number (`422 PHONE_REQUIRED`, FR-PROF-02), creates `host_profiles` ACTIVE with host-terms time, grants HOST and keeps DRIVER; repeat calls change nothing; suspended host capability `409 HOST_CAPABILITY_SUSPENDED`; a race on `uk_host_profiles_user` returns `409 CONCURRENT_MODIFICATION`. Roles are read per request, so the current access token passes `/host/**` immediately.
6. **Privacy of responses:** DTOs expose only booleans for verification (`emailVerified`, `phoneVerified`); never password hash, token version, login counters, lock time, refresh/verification tokens or payout data (asserted in `UserProfileIT`). `UpdatePhoneRequest.toString()` is masked.
7. **Migration V13** adds `user_profiles.city` (FR-PROF-01 lists city; V1 had no column).
8. **Swagger:** tags Users, Profile, Addresses; all new endpoints documented with the bearer scheme (checked in `/api/v1/openapi.json`).

**Files created**
- `backend/src/main/resources/db/migration/V13__user_profile_city.sql`
- `backend/src/main/java/com/evshare/user/`: `UserController`, `ProfileController`, `ProfileService`, `UserDirectoryService`, `ProfileResponse`, `UserResponse`, `UserSummaryResponse`, `UserRolesResponse`, `UpdateProfileRequest`, `UpdatePhoneRequest`, `ProfilePhotoRequest`
- `backend/src/main/java/com/evshare/address/`: `Address`, `AddressType`, `AddressRepository`, `AddressService`, `AddressController`, `AddressRequest`, `AddressResponse`
- `backend/src/main/java/com/evshare/host/`: `HostProfile`, `HostStatus`, `HostProfileRepository`, `HostCapabilityService`, `HostCapabilityController`, `EnableHostRequest`, `HostCapabilityResponse`
- `backend/src/main/java/com/evshare/auth/AccountPasswordController.java`
- Tests: `user/ProfileServiceTest`, `user/UserDirectoryServiceTest`, `user/UserProfileWebMvcTest`, `user/UserProfileIT`, `address/AddressRequestTest`, `address/AddressServiceTest`, `address/AddressWebMvcTest`, `host/HostCapabilityServiceTest`

**Files modified**
- `user/UserProfile.java` (all profile columns, `changePhone`, `changeAvatar`, `updatePersonalInfo`, default locale), `user/User.java` (`getCreatedAt`), `user/UserRepository.java` (admin search), `user/UserRoleRepository.java` (roles of a page of users), `security/CurrentUser.java` (`requireSelfOrAdmin`), `auth/AdminAccountController.java` (second path), `common/error/ErrorCode.java` (`HOST_CAPABILITY_SUSPENDED`, `PHONE_REQUIRED`, `ADDRESS_LIMIT_REACHED`)
- Tests: `EvShareApplicationIT`, `database/SchemaMigrationIT` (13 migrations), `security/CurrentUserTest`
- Docs: `project_details.md`, `docs/api-conventions.md` (§3.1, §3.3), `docs/database-design.md` (V13), `database/README.md`, `PROJECT_STATUS.md`

**Dependencies added/changed:** none (backend or frontend).

**APIs created:** `GET /api/v1/users`, `GET /api/v1/users/me`, `GET /api/v1/users/me/roles`, `POST /api/v1/users/me/password`, `GET|POST /api/v1/users/me/host-capability`, `GET /api/v1/users/{userId}`, `GET /api/v1/users/{userId}/roles`, `GET /api/v1/users/{userId}/addresses`, `POST /api/v1/users/{userId}/deactivate`, `POST /api/v1/users/{userId}/activate`, `GET|PUT /api/v1/profile`, `PUT /api/v1/profile/phone`, `PUT|DELETE /api/v1/profile/photo`, `GET|POST /api/v1/addresses`, `GET|PUT|DELETE /api/v1/addresses/{addressId}`. **Changed:** none (existing `/me`, `/me/password` and `/admin/users/...` unchanged). New error codes: `HOST_CAPABILITY_SUSPENDED` 409, `PHONE_REQUIRED` 422, `ADDRESS_LIMIT_REACHED` 422; new field codes `INVALID_PHONE`, `INVALID_PHOTO_KEY`, `INVALID_PIN_CODE`, `NOT_ALLOWED`.

**Database changes:** V13 adds nullable `user_profiles.city VARCHAR(100)`. No new tables, keys or constraints (still 38 tables / 70 FKs / 100 checks). Existing data unchanged.

**Tests executed (actual results)**
- `backend ./mvnw verify` (Docker + MySQL 8.4 via Testcontainers): **BUILD SUCCESS**. Unit/slice **121/121 passed** (new: ProfileServiceTest 17, UserDirectoryServiceTest 2, UserProfileWebMvcTest 5, AddressRequestTest 4, AddressServiceTest 4, AddressWebMvcTest 2, HostCapabilityServiceTest 6, CurrentUserTest +1; existing 80). Integration **69/69 passed**: UserProfileIT 12 (own account without secrets; other users 403 and admin 200; admin search by name, email, status, role, literal `%`; password change in `/users` logs out other sessions; admin deactivate/activate via `/users` with audit rows; personal info, phone normalisation and re-verification, photo key ownership; address CRUD, soft delete, other users' addresses 404, charger sites hidden, validation and the limit of 10; host capability: unverified 403, terms 400, no phone 422, then DRIVER+HOST, `/host/**` reachable with the same token, idempotent, suspended 409), AuthFlowIT 14, SchemaMigrationIT 27, DevSeedDataIT 7, EvShareApplicationIT 6, ProdProfileIT 3. All passed on the first full run.
- After the full run one line changed (host activation time truncated to microseconds like the database); `HostCapabilityServiceTest` and `UserProfileIT` were re-run alone: 6/6 and 12/12 passed.
- Manual: packaged JAR, `dev` profile, empty MySQL 8.4 container: 14 migrations applied (V1–V13 + seed), started; `/api/v1/openapi.json` lists all new paths; seeded `driver1@evshare.test` read `/users/me` (no secrets), `/addresses` (`[]`) and enabled host capability (roles `DRIVER`,`HOST`).
- Frontend not touched; not re-run. Verified on Linux only.

**Known limitations**
- Self-service deactivation or deletion is not offered: activation/deactivation is the admin action (BR-ACC-09). Account deletion (FR-PROF-03) needs the booking and earnings checks of BR-ACC-08 and is left for the phase that has bookings.
- Phone verification (OTP) does not exist yet; numbers are stored unverified (seeded numbers are verified).
- No photo upload yet: only a reference in the caller's `avatars/{userId}/` namespace is stored; the file pipeline (architecture §9) comes with charger photos.
- Host capability does not collect payout details (FR-HOST-02/04); host onboarding must add them before payouts. Host verifications (`host_verifications`) are not created.
- The address limit is checked without a lock, so two parallel creates could reach 11.
- Users are not shown their own CHARGER_SITE addresses here; the charger module will manage them.

### Prompt 9 – EV vehicle management (2026-12-06)

**Scope:** add, update, delete, list and view own vehicles and select a default vehicle; fields manufacturer, model, variant, registration number (optional), connector type, battery capacity, AC and DC charging capacity, vehicle image reference; multiple vehicles per user; ownership authorization; connector compatibility support for later charger search; APIs under `/api/v1/vehicles`; validation, tests, docs. Built on branch `claude/project-thread-ogruud` (Prompt 8).

**Implemented**
1. **Migration V14** (additive): `vehicles.variant`, `ac_charging_kw`, `dc_charging_kw` (`DECIMAL(6,2)`, `> 0` checks), `image_key`, and a generated `registration_marker` with unique key `(user_id, registration_marker)`. The existing `vehicles` / `vehicle_connectors` / `connector_types` tables from V1 were reused; the existing `make` column is exposed as `manufacturer`.
2. **Vehicle API** (`vehicle` module): `GET/POST /vehicles`, `GET/PUT/DELETE /vehicles/{id}`, `POST /vehicles/{id}/set-default`. Every query is scoped by owner, so another user's vehicle is `404 NOT_FOUND` (no id probing, architecture §6 layer 3). `PUT` is a full replacement (same as addresses; api-conventions §3.3 updated from the planned `PATCH`).
3. **Connector types**: a vehicle lists one or more connector types (the user's "connector type"; FR-VEH-01 allows several, e.g. CCS2 + DOMESTIC_SOCKET for a portable cable), validated against active `connector_types` rows (`INVALID_CONNECTOR_TYPE`), upper-cased and de-duplicated, max 8.
4. **Validation**: manufacturer and model required (≤ 60), variant/nickname ≤ 60, model year 1990–2100, battery 1–300 kWh (required), AC 1–50 kW (required, needs an AC-capable connector: `AC_NOT_SUPPORTED`), DC 1–500 kW (optional for AC-only vehicles, needs a DC connector: `DC_NOT_SUPPORTED`), at most 2 decimals; registration number optional, spaces/hyphens removed and upper-cased, 4–20 letters/digits (`INVALID_REGISTRATION`), unique among the user's live vehicles (`409 VEHICLE_ALREADY_REGISTERED`); image key must be `vehicles/{ownUserId}/{uuid}.jpg` (`INVALID_IMAGE_KEY`), like profile photos.
5. **Default vehicle**: the first vehicle becomes the default; `set-default` clears the old default before setting the new one (one default per user is a unique key); deleting the default promotes the oldest remaining vehicle; list returns the default first.
6. **Delete**: soft (`deleted_at`) so bookings keep their reference; blocked with `409 VEHICLE_IN_USE` while a `PENDING_PAYMENT`, `CONFIRMED` or `IN_PROGRESS` booking that has not ended uses it (FR-VEH-02, E13).
7. **Limits and concurrency**: max 10 vehicles (`422 VEHICLE_LIMIT_REACHED`, FR-VEH-03). Every write first locks the owner's `users` row (`SELECT … FOR UPDATE`), so the limit, the single default and unique registration hold under parallel requests (unlike the address limit, which is still unlocked).
8. **Connector compatibility** (`connector` module): `GET /api/v1/public/connector-types` (public reference list, also for charger forms and search filters); `ConnectorCompatibility.chargerConnectorsFor/isCompatible` (a vehicle can use a charger connector it lists; a CCS2 inlet also accepts a TYPE_2 plug and CCS1 a TYPE_1 plug; DOMESTIC_SOCKET is never implied, BR-BOOK-04); vehicle responses include `compatibleConnectorTypes`; `VehicleService.findCompatibleConnectorTypes(userId, vehicleId)` is the entry point for the charger search ("compatible with my vehicle", FR-SRCH-08) and booking validation.
9. **Privacy**: the registration number is returned only to the owner (BR-PRIV-04); no admin vehicle view yet.
10. **Swagger**: tags Vehicles and Reference data.

**Files created**
- `backend/src/main/resources/db/migration/V14__vehicle_management.sql`
- `backend/src/main/java/com/evshare/vehicle/`: `Vehicle`, `VehicleRepository`, `VehicleService`, `VehicleController`, `VehicleRequest`, `VehicleResponse`, `VehicleValues`
- `backend/src/main/java/com/evshare/connector/`: `ConnectorType`, `ConnectorCurrent`, `ConnectorTypeRepository`, `ConnectorTypeService`, `ConnectorTypeController`, `ConnectorTypeResponse`, `ConnectorCompatibility`
- Tests: `vehicle/VehicleServiceTest`, `vehicle/VehicleWebMvcTest`, `vehicle/VehicleIT`, `connector/ConnectorCompatibilityTest`

**Files modified**
- `common/error/ErrorCode.java` (`VEHICLE_LIMIT_REACHED` 422, `VEHICLE_ALREADY_REGISTERED` 409, `VEHICLE_IN_USE` 409)
- Tests: `EvShareApplicationIT` (14 migrations), `database/SchemaMigrationIT` (14 migrations, new V14 constraint test)
- Docs: `README.md`, `project_details.md`, `docs/api-conventions.md` (§3.3), `docs/database-design.md` (V14), `database/README.md`, `PROJECT_STATUS.md`

**Dependencies added/changed:** none (backend or frontend).

**APIs created:** `GET /api/v1/vehicles`, `POST /api/v1/vehicles`, `GET /api/v1/vehicles/{vehicleId}`, `PUT /api/v1/vehicles/{vehicleId}`, `DELETE /api/v1/vehicles/{vehicleId}`, `POST /api/v1/vehicles/{vehicleId}/set-default`, `GET /api/v1/public/connector-types`. **Changed:** none. New field codes: `INVALID_CONNECTOR_TYPE`, `AC_NOT_SUPPORTED`, `DC_NOT_SUPPORTED`, `INVALID_REGISTRATION`, `INVALID_IMAGE_KEY`.

**Database changes:** V14 adds 4 nullable columns and 1 generated column to `vehicles`, 1 unique key and 2 check constraints (38 tables, 70 FKs, 102 checks). Existing data unchanged (dev seed vehicles keep NULL variant/charging power/image).

**Tests executed (actual results)**
- `backend ./mvnw verify` (Docker + MySQL 8.4 via Testcontainers): unit/slice **138/138 passed** (new: VehicleServiceTest 11, VehicleWebMvcTest 2, ConnectorCompatibilityTest 4; existing 121). Integration **75/76** on the first full run: VehicleIT 5/6, because the test created an AC-only (TYPE_2) vehicle with a DC power value, which the service correctly rejected; the test data was fixed and VehicleIT re-run alone: **6/6 passed**, BUILD SUCCESS. The other ITs passed in the full run: SchemaMigrationIT 28, DevSeedDataIT 7, UserProfileIT 12, AuthFlowIT 14, EvShareApplicationIT 6, ProdProfileIT 3. No main code changed after the full run.
- VehicleIT covers: public connector list; create/read/replace/soft delete with registration normalisation, compatibility list and `vehicle_connectors` rows; optional fields cleared on replace; default selection, idempotency, default-first ordering and promotion on delete; another user's vehicle 404 on get/put/set-default/delete and invisible in lists; anonymous 401; unknown connector, DC on AC-only, foreign image key, bad registration, missing required fields; duplicate registration 409 (and the same plate allowed for another user); the 10-vehicle limit with one default.
- Manual: packaged JAR, `dev` profile, empty MySQL 8.4 container: 15 migrations applied (V1–V14 + seed); `/api/v1/openapi.json` lists the new paths; seeded `driver2@evshare.test` listed its two vehicles (default first, compatibility lists); after inserting a `CONFIRMED` future booking for one vehicle by SQL, `DELETE` returned `409 VEHICLE_IN_USE`; after setting that booking to `EXPIRED`, `DELETE` returned `204`; creating a vehicle normalised `mh 12 xy 4321` to `MH12XY4321`.
- Frontend not touched; not re-run. Verified on Linux only.

**Known limitations**
- No image upload yet: only a reference in the caller's `vehicles/{userId}/` namespace is stored (file pipeline comes with charger photos, architecture §9).
- Admins cannot view a user's vehicles yet (not requested); the host's view of a booking's plate (FR-VEH-04) comes with bookings.
- The vehicle list is not paginated (max 10 items).
- `PUT` replaces the whole vehicle; no optimistic `version` (writes are serialized per user by the row lock, last write wins).
- Connector compatibility is by connector type only; tethered-cable rules of BR-BOOK-04 are applied by the booking module with the charger's data.

### Prompt 20 – Payments, ledger, host earnings and payouts (2027-01-01)

**Scope:** Razorpay behind the existing `PaymentGateway` (orders, verification, signed webhooks, failed payments, refunds), payment history, platform commission, host earnings, payout records, double-entry ledger, reconciliation, host financial dashboard APIs. Backend only.

**Decisions**
- A booking is confirmed only through `BookingPayments.apply`, reached by a checkout signature plus server-side fetch, a signed webhook, or the reconciliation job.
- A failed attempt leaves the order payable until the hold ends; a captured payment never goes back.
- Webhook bodies are not stored (SHA-256 and ids only); no card, UPI or contact data is stored. `rzp_live_` keys start only with the prod profile.
- Earnings become available 7 days (`earnings.hold_days`) after the booking is completed. A small job completes ended bookings, because without it no earnings would ever become payable; there is still no check-in.
- Payouts are recorded by an admin after the transfer, for an exact set of earnings and their exact sum.
- A refund the provider failed is retried as a new refund row with a new key (rule E17 changed).

**Files created:** `db/migration/V19__financial_transactions.sql`; `common/config/UtcTime`; `payment/` `PaymentProperties`, `Signatures`, `RazorpayGateway`, `PaymentEventHandler`, `LedgerJournal`, `ReconciliationIssues`, `PaymentWebhooks`, `PaymentWebhookController`, `PaymentReconciliation`, `AdminReconciliationController`; `earnings/` `CommissionSplit`, `HostEarnings`, `EarningStatus`, `EarningResponse`, `EarningsSummary`, `EarningsQueries`, `HostEarningsController`, `HostPayouts`, `PayoutMethod`, `PayoutResponse`, `DuePayout`, `RecordPayoutRequest`, `AdminPayoutController`; `booking/` `BookingPaymentEvents`, `PaymentView`, `PaymentHistory`, `PaymentHistoryController`, `AdminPaymentController`; tests `CommissionSplitTest`, `RazorpayPaymentsIT`, `RazorpayStub`, `ReconciliationTestAccess`, `AuthTestTokens`.

**Files modified:** `payment/` `PaymentGateway`, `DisabledPaymentGateway`, `FakePaymentGateway`, `PaymentConfig`, `Payment`, `PaymentStatus`, `PaymentLedger`, `PaymentRepository`, `Refund`, `RefundRepository`; `booking/` `Booking`, `BookingPayments`, `BookingRefunds`, `BookingCancellations`, `BookingRepository`, `BookingService`, `BookingJobs`; `ErrorCode`, `SecurityConfig`, `application.yml`; tests `PaymentGatewayTest`, `SchemaMigrationIT`, `EvShareApplicationIT`; `.env.example`, `README.md`, `project_details.md`, `PROJECT_STATUS.md`, `database/README.md`, `docs/` (architecture, api-conventions, business-rules, database-design).

**Dependencies added:** none (JDK HTTP client and HMAC).

**APIs:** new `POST /webhooks/{provider}`, `GET /payments`, `/host/earnings/summary`, `/host/earnings`, `/host/payouts`, `/admin/payments`, `/admin/refunds/{id}/retry`, `/admin/payouts`, `/admin/reconciliation` (details in project_details.md §5). Changed: `POST /bookings/{reference}/payment` returns `checkout.keyId` with Razorpay and reuses the order after a failed attempt.

**Database changes:** V19: 5 new tables, 4 columns on `payments`, 1 on `refunds` (43 tables, 81 foreign keys, 136 checks, 173 indexes).

**Tests executed (actual results)**
- `./mvnw verify`: **398/398** unit tests and **240/240** integration tests (MySQL 8.4, Testcontainers) passed.
- `RazorpayPaymentsIT` (27, in the 240) runs the real adapter over HTTP against a local stand-in: successful, failed, repeated, parallel and out-of-order events, forged checkout results and webhooks, wrong amounts, late payments, full, partial and failed refunds, payout, refund after payout, lost webhooks, records changed by hand.
- **Not tested:** the real Razorpay sandbox (no keys). Frontend not changed; its tests were not re-run.

**Known limitations**
- The payment page does not open Razorpay Checkout.
- Admins see only the last 4 digits of a host's bank account; making a transfer needs a secure, audited way to see the full number.
- Provider fees and the provider's settlements to the bank are not in the ledger. Append-only is a code rule, not a database trigger.
- A second capture for a paid order is reported to the admin, not refunded automatically.
- No CSV export of earnings, no payout notifications, no admin or host finance pages.
- Older development databases with simulated payments show `LEDGER_MISMATCH` issues; recreate them.

### Prompt 19 – Frontend driver experience (2027-01-01)

**Scope:** driver dashboard, vehicle management, charger details page, image gallery, availability calendar, time-slot selector, booking summary, price breakdown, upcoming, past and all bookings, booking details, cancellation; connected to the existing APIs, up to payment initiation.

**Decisions**
- The booking happens on the charger's own page (`/chargers/{id}`), open to visitors; the price and the reservation need a login, and the choice survives it.
- Login and registration now lead to `/dashboard` instead of the profile.
- "Upcoming" leaves out cancelled and expired bookings; "All" has them.
- The simulated provider gets a labelled "Complete the test payment" button, so confirmed bookings and refunds can be tried in development. No real checkout was added.

**Files created:** `frontend/src/features/bookings/` (`api.ts`, `labels.ts`, `DashboardPage`, `BookingsPage`, `BookingList`, `BookingPage`, `BookingSection`, `TimePicker`, `BookingSummary`, `PriceBreakdown`, `PaymentStep`, `CancelDialog`, styles, `BookingPages.test.tsx`); `features/vehicles/` (`api.ts`, `VehiclesPage`, `VehicleForm`, `VehiclesPage.test.tsx`); `features/search/` `ChargerPage`, `PhotoGallery`, `ChargerFacts`; `components/Pager`; `lib/` `localTime.ts`, `decimalError.ts`.

**Files modified:** `src/app/` `routes.tsx`, `AccountLayout`, `Header`; `features/auth/` `LoginPage`, `RegisterPage`, `AuthPages.test.tsx`; `features/search/` `api.ts`, `availability.ts`, `ChargerPreview`, `FiltersDialog`, `FindChargersPage`; `features/host/` (imports of the moved files, `ListingsPage` uses `Pager`); `src/test/` `mockApi.ts`, `setup.ts`; `README.md`, `project_details.md`, `PROJECT_STATUS.md`. **Moved to `components/`:** `StatusBadge`, `host.module.css` (now `Page.module.css`).

**Dependencies added:** none. **APIs:** none added or changed. **Database changes:** none.

**Tests executed (actual results)**
- `npm test`: **115/115** passed (10 files; 19 new). `npm run build` passed (includes the type check): first load 130.0 KB JS gzipped.
- Chromium against the real backend (dev profile, MySQL 8.4): search, preview, details, gallery, day, start and length as a visitor, login with the choice kept, price, another driver taking the time first (message, fresh times), reservation, started payment (order stored in the database), test payment, address shown, cancellation with 100% refund, hold ended before paying, all lists, vehicles added, changed, set first and deleted, duplicate number plate refused.
- No horizontal overflow at 320, 768 and 1024 px on the charger, booking, dashboard, bookings and vehicle form pages.
- Backend not changed; its tests were not re-run.

**Known limitations**
- No real payment checkout; with another provider than the simulated one the page says so.
- The backend has no completion job, so a booking that has ended stays "Confirmed" in the past list.
- Lists can show "Waiting for payment" for up to 30 seconds after the hold ended (backend job interval); the booking's page shows it as expired at once.
- An account with an unconfirmed email cannot book, and there is still no `/verify-email` page.
- No vehicle photos (no upload API). Changes made by others appear after a reload.
- Checked in Chromium on Linux only.

### Prompt 18 – Frontend host experience (2027-01-01)

**Scope:** host onboarding, dashboard, listing form and editing, photos, specifications, amenities, price, availability, submission, approval status, rejection reasons and resubmission, listing table. No payment or payout screens.

**Decisions**
- The bank account form is part of onboarding, because the backend refuses an application without it. No other payout screen was added.
- Each step of a listing saves on its own, as a draft until it is submitted. Saving lays the step over the listing as the server has it now, because `PUT` replaces everything.
- The browser turns photos upright and scales them down before the upload. This solves sideways phone photos and most files over 5 MB.
- Changes to the address, charger type, connectors or power of an approved listing go back to review (backend rule); the form says so first.
- Blocked dates and closing stay available while a listing is under review.

**Files created:** `frontend/src/features/host/` (`api.ts`, `labels.ts`, `validation.ts`, `preparePhoto.ts`, `OnboardingPage`, `OnboardingForms`, `HostDashboardPage`, `ListingsPage`, `NewListingPage`, `ListingPage`, `ListingForms`, `ListingOverview`, `ListingActions`, `PhotosStep`, `AvailabilityStep`, `LocationMap`, `HostPhoto`, `ApprovalProgress`, `StepNav`, `StatusBadge`, styles, `HostPages.test.tsx`); `src/components/Choices`; `src/lib/` `mapTiles.ts`, `unsavedChanges.ts`.

**Files modified:** `src/api/` `client.ts`, `http.ts` (file upload and download); `src/app/` `AccountLayout`, `routes.tsx`; `src/components/Form.tsx`; `src/features/account/AddressForm.tsx`; `src/features/public/BecomeHostPage.tsx`; `src/features/search/` `api.ts`, `ChargerMap.tsx`; `src/styles/global.css`; `src/test/` `mockApi.ts`, `setup.ts`; `src/features/auth/AuthPages.test.tsx`; `README.md`, `project_details.md`, `PROJECT_STATUS.md`.

**Dependencies added:** none. **APIs:** none added or changed. **Database changes:** none.

**Tests executed (actual results)**
- `npm test`: **96/96** passed (8 files; 17 for the host pages). `npm run build` passed (includes the type check): first load 119.8 KB JS gzipped.
- Chromium against the real backend (dev profile, MySQL 8.4), one new account from registration to an archived listing: become a business host, all verification steps, rejection with reason, new documents, resubmission, verification; listing with all seven steps, map pin, three photos (one rotated, one refused as too small), submission, blocked dates, closure and reopening, rejection with reason, resubmission, approval, going live (found by the public API), price change, pause, resume, change of power sent back to review, archive. Admin decisions and the email confirmation were made through the API because they have no pages.
- No horizontal overflow at 320, 768 and 1024 px on the listing pages.
- Backend not changed; its tests were not re-run.

**Known limitations**
- The Host Agreement has no published text yet; hosts accept it by version.
- There is no `/verify-email` page, so a new user cannot confirm the email in the app, and only confirmed users can become hosts.
- Admin decisions appear after a reload; there are no notifications.
- No geocoding: the pin is set by hand. State and city are free text.
- Verified hosts cannot change documents or bank details (backend rule).
- Checked in Chromium on Linux only.

### Prompt 17 – Frontend charger discovery (2027-01-01)

**Scope:** location and current-location search, map/list, cards, markers, distance, filters, sorting, paging, preview, connected to the discovery APIs. No booking.

**Decisions**
- Cards need an image and availability, which the API did not return: added a public photo endpoint, `coverPhotoId`/`photoIds` and `nextAvailable`, instead of one availability call per card.
- No geocoding was added (not in the request). Typed places use the API's city, area and PIN code filters; the distance around a typed place is measured from the chargers found there.
- Leaflet without a React wrapper, loaded only when a map is shown. Tiles: public OpenStreetMap by default, replaceable with `VITE_MAP_TILE_URL` / `VITE_MAP_ATTRIBUTION`.
- Markers show prices inside a 500 m area and the map stops at zoom 16, so nobody reads them as an address. The visitor's position is rounded to about 100 m.
- The landing page keeps a small example day, labelled as an example; sample search results are gone.

**Files created:** `frontend/src/components/Modal`; `frontend/src/features/search/` `api.ts`, `searchParams.ts`, `availability.ts`, `labels.ts`, `ChargerCard`, `ChargerPhoto`, `ChargerMap`, `ChargerPreview`, `FiltersDialog` (with CSS Modules).

**Files modified:** `frontend/src/features/search/FindChargersPage` (rewritten, with its test), `frontend/src/features/public/HomePage.tsx`, `src/api/http.ts`, `src/lib/formatMoney.ts`, `src/vite-env.d.ts`, `src/app/App.test.tsx`, `src/test/` `setup.ts`, `mockApi.ts`, `package.json`, `package-lock.json`; backend `charger/` `AvailabilityService`, `ChargerDiscoveryController`, `ChargerDiscoveryService`, `ChargerPhotoResponses`, `PublicChargerSummary`, `PublicChargerDetail`, `security/SecurityConfig`, `ChargerDiscoveryIT`; `.env.example`, `README.md`, `docs/architecture.md`, `docs/api-conventions.md`, `project_details.md`, `PROJECT_STATUS.md`. **Moved:** `DayStrip` and `sampleChargers.ts` (now `exampleDay.ts`) to `features/public/`.

**Dependencies added:** `leaflet` 1.9.4, `@types/leaflet` 1.9.23 (dev). **APIs:** new public `GET /api/v1/chargers/{id}/photos/{photoId}`; `coverPhotoId` and `nextAvailable` in search results, `photoIds` in details. **Database changes:** none. **Environment:** `VITE_MAP_TILE_URL`, `VITE_MAP_ATTRIBUTION` (optional).

**Tests executed (actual results)**
- Backend `./mvnw verify`: unit/slice **390/390**, integration **212/212** passed.
- Frontend `npm test`: **79/79** passed (7 files; 21 for the search page). `npm run build` passed: first load 102.5 KB JS gzipped, map 44.6 KB loaded separately.
- Chromium against the real backend (dev profile, MySQL 8.4, seed data plus temporary listings and photos): place search, paging, current location allowed and denied, distance, dragging the map and searching there, connector filter, preview from card and from marker with the keyboard, focus returned on close. No horizontal overflow at 320, 390, 768, 1024 and 1440 px.
- Map background checked with real OpenStreetMap tiles in Chromium (all tile requests answered 200) and, with the tile server blocked, the failed-tiles note.

**Known limitations**
- No geocoding: a place where no charger is listed finds nothing, and names must match the host's spelling (Bangalore / Bengaluru).
- Markers cover the current result page only and can overlap; there is no clustering.
- "Search this area" searches a circle (up to 50 km), not the exact rectangle.
- No reviews list, vehicle filter or booking in the preview. Public search still has no rate limit, and photos are sent in one size.
- Checked in Chromium on Linux only.

### Prompt 16 – Frontend authentication and profile management (2027-01-01)

**Scope:** registration, login, logout, refresh, protected and role-based routes, profile view and editing, mobile number, addresses, password change, error handling, separate public and signed-in layouts. No charger discovery.

**Decisions**
- Access token in memory only; the session is restored from the `HttpOnly` cookie on page load. No CSRF token: the backend relies on `SameSite=Strict`, the cookie path and the `Origin` check.
- Registration logs the new user in. If only that login fails, the login page says the account is ready.
- Login, refresh and logout are serialised across tabs (Web Locks) and use `keepalive`, because presenting a used refresh token ends the session. Found in browser testing: without `keepalive`, quick reloads logged the user out.
- A request is never repeated as a different user; logging out in one tab logs out the others; a failed logout says the user is still logged in.
- `/host/*` and `/admin/*` are guarded by role but have no pages yet.
- Editing an address keeps its stored coordinates only while the place is unchanged.

**Files created:** `frontend/src/api/` `session.ts`, `client.ts` (new content), `errorMessage.ts`, `useApiData.ts`, `session.test.ts`; `src/app/` `PublicLayout`, `AccountLayout`, `guards`; `src/components/` `Form`, `LoadError`; `src/features/auth/` `ChangePasswordPage`, `LogoutButton`; `src/features/account/` (`ProfilePage`, `AddressesPage`, `AddressForm`, `api.ts`, `validation.ts`, styles, test); `src/test/mockApi.ts`.

**Files modified:** `src/api/http.ts` (renamed from `client.ts`), `src/app/` `App`, `Header`, `routes`; `src/features/auth/` `LoginPage`, `RegisterPage`, `validation.ts`, `AuthPage.module.css` (renamed), `AuthPages.test.tsx`; `src/styles/global.css`, `src/test/setup.ts`; `README.md`, `docs/architecture.md`, `project_details.md`, `PROJECT_STATUS.md`. **Removed:** `AuthForm.tsx` (replaced by `components/Form`).

**Dependencies added:** none. **APIs:** none added or changed. **Database changes:** none.

**Tests executed (actual results)**
- `npm test`: **59/59** passed (7 files).
- `npm run build` (includes the type check): passed; JS 96.1 KB and CSS 5.0 KB gzipped.
- Chromium against the real backend (dev profile, MySQL 8.4): registration, duplicate email, login, wrong password, reload, profile, phone, addresses, password change (other device logged out, second tab refreshed), logout in two tabs, role routes with the seed accounts, foreign origin refused with 403, simultaneous and repeated quick reloads: all passed. No horizontal overflow at 320, 375 and 820 px.
- Backend not changed; its tests were not re-run.

**Known limitations**
- `/verify-email` and `/reset-password` (the addresses in the emailed links) have no pages yet, and the login page has no "forgot password" link.
- No phone verification, profile photo or language choice.
- If a reload interrupts a refresh on a very slow connection, the user may still have to log in again.
- Visitors who are not logged in cause one expected `401` on `/auth/refresh` per page load (visible in the browser console).
- Checked in Chromium on Linux only.

### Prompt 15 – Public website and frontend foundation (2027-01-01)

**Scope:** navigation, footer, design tokens, nine public pages/shells, not-found page. No booking, no API connection.

**Decisions**
- Sample listings and the example day are labelled as samples on the page; cards have no booking or details buttons.
- Login and registration check the fields, then say that nothing was sent. Contact uses the visitor's email app, because there is no contact API.
- The backend health text was removed from the home page (visitors should not see it); `/api/v1/health` still works through the dev proxy.
- Shared components only where several pages use them: `PageHeader`, `Field`, `QuestionList`, `EarningsExample`, `DayStrip`, `StepList`, `AuthForm`.

**Files created:** `frontend/public/favicon.svg`; `frontend/src/app/` `Header`, `Footer`, `Logo` (with CSS Modules), `App.test.tsx`; `frontend/src/components/` `PageHeader`, `Field`, `QuestionList`; `frontend/src/features/public/`, `features/search/`, `features/auth/` (pages, styles, tests); `frontend/src/lib/formatMoney.ts`.

**Files modified:** `frontend/` `index.html`, `package.json`, `package-lock.json`, `src/main.tsx`, `src/vite-env.d.ts`, `src/app/` `App`, `routes`, `NotFoundPage`, `src/styles/` `tokens.css`, `global.css`, `src/test/setup.ts`; `.env.example`, `README.md`, `project_details.md`, `PROJECT_STATUS.md`. **Removed:** `src/app/HomePage.tsx` and its test (replaced by `features/public/HomePage.tsx`).

**Dependencies added:** `@fontsource-variable/archivo` 6.0.2. **APIs:** none. **Database changes:** none. **Environment:** `VITE_SUPPORT_EMAIL` (optional).

**Tests executed (actual results)**
- `npm test`: **26/26** passed (5 files; new: all pages with title and heading, no dead links, menu keyboard handling, search filters, form checks, contact page).
- `npm run build` (includes the type check): passed; JS 90.5 KB and CSS 4.4 KB gzipped.
- Chromium, all pages at 1440, 820, 375 and 320 px: no horizontal overflow and no console errors.
- Backend not touched; not re-run.

**Known limitations**
- Sample data only; no map, charger details or booking pages.
- No Terms of Service or Privacy Policy pages exist, so the registration checkbox has nothing to link to.
- Commission, refund and booking limits in the texts are fixed copies of the platform defaults.
- Checked in Chromium on Linux only.

### Prompt 14 – Booking engine (2027-01-01)

**Scope:** quote, temporary hold, booking creation, confirmation after verified payment, cancellation, history, details, hold expiry, status history, concurrency protection, payment boundary only.

**Decisions**
- Nine statuses as requested. `CANCELLED_BY_*` became `CANCELLED` plus who cancelled; `NO_SHOW` became `COMPLETED` without a check-in.
- The hold is created together with the booking (10 minutes, setting); an elapsed hold stops blocking at once, without waiting for the job.
- Locks: driver, charger, booking, in that order, in `READ COMMITTED`; one retry on deadlock; lock wait limited to 10 s; provider calls outside transactions.
- Cancelling writes `CANCELLED`, then `REFUND_PENDING` and `REFUNDED` when money is returned. Host cancellation refunds 100%.
- A late payment confirms an expired booking if the slot is still free, otherwise it is refunded in full. A wrong amount is flagged and never confirms.
- Idempotency keys never expire; the same key with other details gives `422`.

**APIs added:** `POST /bookings/quote`, `POST /bookings`, `GET /bookings`, `GET /bookings/{reference}`, `POST /bookings/{reference}/payment`, `POST …/payment/verify`, `GET …/cancellation-preview`, `POST …/cancel`, `GET /host/bookings`, `GET /host/bookings/{reference}`, `POST /host/bookings/{reference}/cancel` (all under `/api/v1`).

**Files created:** `V18__booking_engine.sql`; package `booking/` (services, entities, DTOs, controllers, jobs); package `payment/` (gateway boundary, fake and disabled gateways, ledger); `charger/ChargerReservations`; tests `BookingRulesTest`, `PaymentGatewayTest`, `BookingIT`, `BookingConcurrencyIT`, `BookingItSupport`, `AvailabilityTestAccess`.

**Files modified:** `charger/` `AvailabilityService`, `ChargerPricing`, `ChargerRepository`; `vehicle/` `VehicleRepository`, `VehicleService`; `user/` `UserRepository`, `UserAccountService`, `ProfileService`; `common/error/ErrorCode`; `application.yml`, `application-dev.yml`, `application-test.yml`; tests `EvShareApplicationIT`, `SchemaMigrationIT`, `ProdProfileIT`; `.env.example`, `README.md`, `database/README.md`, `project_details.md`, `PROJECT_STATUS.md` and the six files in `docs/`.

**Dependencies:** none. **Database changes:** V18 (status list, `bookings.cancelled_by_role`, checks; existing rows mapped). No new tables.

**Tests executed (actual results)**
- `./mvnw verify -DforkCount=3` (Linux, Docker, MySQL 8.4): BUILD SUCCESS, unit/slice **390/390**, integration **210/210** (new: BookingIT 36, BookingConcurrencyIT 31).
- Proof that the concurrency tests detect a missing lock (temporary copies, not committed): without the charger lock 18 of 31 fail; without the driver lock the same-key test and the pending-limit test fail.
- V18 data mapping: one booking per old status inserted on a V17 schema, then migrated; all mapped as intended (manual check).
- Frontend not touched; not re-run. Not load tested.

**Known limitations**
- No real provider, webhooks or reconciliation. Refunds that fail or stay in processing at the provider are not followed up yet.
- `IN_PROGRESS`, `COMPLETED` and `DISPUTED` exist in the rules but nothing sets them yet (check-in, completion, no-show job, disputes); no admin cancellation.
- No host earnings rows, no notifications, no rate limit on quotes. Suspending a user or charger does not cancel existing bookings.

### Prompt 13 – Charger discovery APIs (2027-01-01)

**Scope:** public search by city, area, PIN code, coordinates, radius, distance, connector, AC/DC, capacity, price, date, time, rating and amenities; paging and sorting; approximate locations; only approved and published chargers; search and authorization tests.

**Decisions**
- Public without sign-in (FR-SRCH-01), at `/api/v1/chargers…` as requested instead of the earlier planned `/public/chargers`. `/chargers` and `/chargers/search` are the same search, so no filter is ever silently ignored; `/nearby` requires coordinates.
- Geography: the existing index on the public coordinates plus MySQL `ST_Distance_Sphere`; no migration.
- All listings, not only residential ones, show the stored approximate point (200–500 m off); distance and sorting use it too.
- Availability is filtered before paging so totals are right; without `durationMinutes` the listing's shortest booking is used.
- Listings that are not discoverable answer `404` to everyone here.

**APIs added:** `GET /api/v1/chargers`, `/chargers/search`, `/chargers/nearby`, `/chargers/{id}`, `/chargers/{id}/availability`. **Changed:** query parameters of a wrong type now return field code `INVALID_FORMAT` without Java class names.

**Files created:** `charger/` `ChargerDiscoveryController`, `ChargerDiscoveryService`, `ChargerSearchRequest`, `PublicChargerSummary`, `PublicChargerDetail`, `PublicAvailabilityResponse`; tests `ChargerDiscoveryIT`, `ChargerDiscoveryWebMvcTest`.

**Files modified:** `charger/` `ChargerAvailability` (slots), `AvailabilityService` (public slots, batch filter), `AvailabilityRule`, `AvailabilityRuleRepository`, `BlockedPeriod`, `BlockedPeriodRepository`, `ChargerRepository`, `PlatformBookingSettings`; `security/SecurityConfig`; `common/error/GlobalExceptionHandler`; `ChargerAvailabilityTest`; `README.md`, `project_details.md`, `PROJECT_STATUS.md`, `docs/architecture.md`, `docs/api-conventions.md`.

**Dependencies:** none. **Database changes:** none.

**Tests executed (actual results)**
- `./mvnw verify -DforkCount=3` (Linux, Docker, MySQL 8.4): BUILD SUCCESS, unit/slice **363/363**, integration **142/142** (new: ChargerDiscoveryIT 55, ChargerDiscoveryWebMvcTest 14, ChargerAvailabilityTest slots 2).
- Speed, one client, 10,000 generated chargers (temporary test, not committed), slowest of 6 calls: 10 km search 44 ms, 50 km sorted by price 79 ms, browse all 238 ms, availability over all 10,000 555 ms. Not measured with 100 concurrent users (NFR-13).
- Frontend not touched; not re-run.

**Known limitations**
- City must match the host's spelling (no Bangalore/Bengaluru alias).
- Public responses have no photos yet (photo files are still served only to owner and admins).
- No map-viewport search (FR-SRCH-06), vehicle compatibility filter (FR-SRCH-08), cancellation policy text (FR-DET-05), or rate limit on the public endpoints.

### Prompt 12 – Charger availability management (2026-12-07)

**Scope:** host configuration of weekly operating days, daily start and end time, custom availability intervals, blocked dates, holidays, temporary closure, minimum and maximum booking duration, advance booking window and minimum booking notice; APIs to create, update and view availability rules, block and unblock dates and validate requested intervals; correct time zone conversion with Asia/Kolkata as the default and a configurable time zone per listing; comprehensive interval validation tests. No payment or booking confirmation. Built on branch `claude/project-thread-pf2r8j` (Prompt 11), committed on `claude/project-thread-bxl5t0`, reusing the V3 tables `availability_rules` and `charger_blocked_periods`, `chargers.time_zone` and the platform settings in `system_settings`.

**Decisions (made without asking, per the user's instruction)**
- Module: availability lives in the `charger` package (architecture §3 lists it there) and uses the same charger row lock as listings and the future booking module.
- Weekly schedule = union of a simple `weeklySchedule` (operating days + daily start/end; an end before the start runs overnight into the next day, `00:00`/`24:00` = midnight) and `customWindows`; times `HH:mm` on :00/:30; same-day overlaps rejected, touching windows merged; ≥ 1 window required. `POST` creates (409 once set), `PUT` replaces everything (omitted rules return to the platform default; omitted time zone kept).
- Booking rules are per listing, nullable (= platform setting), and may only narrow the platform settings (`booking.min_duration_minutes`, `booking.max_duration_minutes`, `booking.horizon_days`, `booking.min_lead_minutes`); when read they are clamped to the current platform values. Multiples of 30; notice shorter than the advance window; maximum notice 14 days.
- Time zone: IANA region ids only (fixed offsets and abbreviations such as `IST` rejected); host and admin can change it (FR-AVL-03 updated). Windows stay wall-clock; whole-day blocks keep local dates and move with a zone change; time-range blocks keep their instants.
- Requested times: ISO instants with `Z`/offset, or local date-times without offset read in the listing's zone (a non-existent DST local time is rejected, a repeated one means its first occurrence). Durations are real elapsed minutes. A repeated (fall-back) hour may be booked through but not started at its second occurrence (BR-AVL-06 clarified).
- Blocks: type `BLOCKED` or `HOLIDAY`, whole local days (`startDate`..`endDate` inclusive) or a 30-minute-grid time range; ≤ 366 days, ≤ 100 not-yet-ended blocks per listing, must not have ended. Temporary closure: one per listing on the `chargers` row, from now or a given time, until a time or until reopened. Blocks and closures may not cover CONFIRMED, IN_PROGRESS or unexpired PENDING_PAYMENT bookings (`409 BLOCK_OVERLAPS_BOOKING`, BR-AVL-05 widened from CONFIRMED only).
- Who: schedule/rules/time zone follow the listing edit rules (VERIFIED host; DRAFT, REJECTED, APPROVED, PUBLISHED, PAUSED) and are non-material (an approved listing stays approved). Blocks and closure: any status except ARCHIVED, also for a suspended host (they only remove time, like pause). Admins: view, calendar, validate, audited replace (`CHARGER_AVAILABILITY_UPDATED`); no admin block endpoints.
- Validation reports all broken rules at once with stable codes from architecture §7.2 (`INVALID_TIME_STEP`, `INVALID_DURATION`, `LEAD_TIME_TOO_SHORT`, `BEYOND_BOOKING_HORIZON`, `OUTSIDE_AVAILABILITY`, `SLOT_BLOCKED`, `SLOT_UNAVAILABLE`) plus `CHARGER_NOT_AVAILABLE` and `TEMPORARILY_CLOSED`; it reserves nothing (the booking module re-checks under the lock). The driver endpoint `POST /api/v1/chargers/{id}/availability/validate` answers only for discoverable listings (PUBLISHED, VERIFIED host, ACTIVE account), otherwise 404.
- FR-AVL-05: a schedule change never touches bookings; the availability view reports `bookingsOutsideSchedule`.
- The calendar shows open hours (windows minus blocks and closure) per local date, up to 31 days; bookings, notice and advance window are left to the slot endpoint of the booking prompt.

**Implemented**
1. **Migration V17**: `chargers.min_booking_minutes`, `max_booking_minutes`, `advance_booking_days`, `min_notice_minutes`, `closed_from`, `closed_until`, `closure_reason`; `charger_blocked_periods.block_type`, `start_date`, `end_date`; 8 check constraints.
2. **Host API** `/api/v1/host/chargers/{id}/availability`: `GET`, `POST`, `PUT`, `GET /calendar`, `POST /validate`, `POST /blocks`, `DELETE /blocks/{blockId}`, `PUT /closure`, `DELETE /closure`.
3. **Admin API** `/api/v1/admin/chargers/{id}/availability`: `GET`, `PUT` (audited), `GET /calendar`, `POST /validate`.
4. **Driver API** `POST /api/v1/chargers/{id}/availability/validate`.
5. **Listing submission** requires ≥ 1 weekly window (`missingFields` ends with `availability`); new listings take `app.default-time-zone`.
6. **Errors**: `AVAILABILITY_ALREADY_SET` 409, `BLOCK_OVERLAPS_BOOKING` 409, `AVAILABILITY_BLOCK_LIMIT_REACHED` 422; field codes `INVALID_TIME`, `INVALID_TIME_STEP`, `EMPTY_WINDOW`, `INVALID_WINDOW`, `OVERLAPPING_WINDOWS`, `NO_AVAILABILITY_WINDOWS`, `INVALID_TIME_ZONE`, `INVALID_BOOKING_RULE`, `INVALID_DATE_TIME`, `INVALID_INTERVAL`, `DATES_OR_TIMES`, `BLOCK_IN_PAST`, `BLOCK_TOO_LONG`, `INVALID_RANGE`.

**Files created**
- `backend/src/main/resources/db/migration/V17__charger_availability_management.sql`
- `backend/src/main/java/com/evshare/charger/`: `AvailabilityRule`, `AvailabilityRuleRepository`, `BlockedPeriod`, `BlockedPeriodRepository`, `BlockType`, `WeeklyWindow`, `BookingRules`, `PlatformBookingSettings`, `ChargerAvailability`, `AvailabilityService`, `AvailabilityRequest`, `BlockRequest`, `ClosureRequest`, `IntervalCheckRequest`, `AvailabilityResponse`, `AvailabilityCalendarResponse`, `IntervalCheckResponse`, `HostAvailabilityController`, `AdminAvailabilityController`, `ChargerAvailabilityController`
- Tests: `charger/ChargerAvailabilityTest`, `charger/WeeklyWindowTest`, `charger/AvailabilityRulesTest`, `charger/AvailabilityIT`

**Files modified**
- `charger/Charger.java` (time zone, booking rules, closure), `charger/ChargerListingService.java` (default time zone, availability required to submit), `charger/ChargerViews.java` (`availability` missing field), `charger/ChargerRepository.java` (`isDiscoverable`), `common/error/ErrorCode.java`
- Tests: `charger/ChargerListingIT`, `charger/ChargerListingServiceTest`, `database/SchemaMigrationIT` (17 migrations, V17 constraint test, DATE allowed for block dates), `EvShareApplicationIT`
- Docs: `README.md`, `project_details.md`, `PROJECT_STATUS.md`, `docs/database-design.md`, `docs/api-conventions.md`, `docs/business-rules.md` (BR-AVL-03/05/06 clarified, BR-AVL-07 added), `docs/business-requirements.md` (FR-CHG-06, FR-AVL-03)

**Dependencies added/changed:** none. Frontend not changed.

**Database changes:** V17 as above; totals 38 tables, 72 FKs, 125 checks, 154 indexes. Dev seed unchanged (its 26 rules and listings remain valid; seeded listings use platform defaults).

**Tests executed (actual results)**
- `./mvnw verify` (full suite, Linux, Docker + MySQL 8.4 Testcontainers): BUILD SUCCESS. Unit/slice **347/347 passed** (new: ChargerAvailabilityTest 44, WeeklyWindowTest 34, AvailabilityRulesTest 41; ChargerListingServiceTest 12 updated); integration **87/87 passed** (new: AvailabilityIT 2; SchemaMigrationIT 31, ChargerListingIT 3, DevSeedDataIT, EvShareApplicationIT and the other ITs unchanged and passing).
- Interval validation coverage: inside/outside weekly windows, window edges, overnight continuity (Saturday→Sunday) and non-continuous midnight, no windows, 30-minute grid in local time (incl. Asia/Kathmandu +05:45), inclusive duration limits, minimum notice and past starts, inclusive advance window, half-open block overlap and back-to-back, whole-day holidays, open-ended and dated closures, existing bookings (confirmed, unexpired and expired holds), all violations reported in order, reversed intervals, same instant valid in one zone and not another, DST spring-forward (real duration, non-existent windows) and fall-back (repeated hour), parsing of UTC/offset/local times, zone ids, booking-rule limits and clamping, calendar subtraction of blocks and closure.
- First IT run: 3 failures fixed before commit (schema test forbade the new `DATE` block columns — allowed explicitly; listing IT expected `canSubmit` before availability existed; a test read an omitted null field).
- Frontend not touched; not re-run. Verified on Linux only.

**Known limitations**
- No slot listing, booking creation or payment yet; the interval check is advisory and the booking module must repeat it under the charger lock.
- The calendar does not subtract bookings, notice or the advance window.
- DST handling is exact for checks; in the calendar a window ending inside a repeated (fall-back) hour uses the first occurrence. No DST in India, so the default zone is unaffected.
- Changing the time zone re-derives whole-day blocks but does not re-check them against existing bookings.
- No frontend pages and no notifications to drivers when hosts block or close.

### Prompt 11 – Charger listing management (2026-12-06)

**Scope:** host charger listing management: create, update, save as draft, submit for approval, view own listings and details, pause, resume an approved listing, archive; fields name, description, property type, address, city, state, PIN code, country, latitude, longitude, charger type, connector type, power kW, manufacturer, model, number of connectors, parking details, amenities, pricing configuration, photos; statuses DRAFT, SUBMITTED, UNDER_REVIEW, APPROVED, REJECTED, PUBLISHED, PAUSED, SUSPENDED, ARCHIVED; only the owner or an admin may modify a listing; unapproved chargers never discoverable; image metadata and upload storage abstraction; tests. Built on branch `claude/project-thread-55jjst` (Prompt 10), extending the V3 charger tables and reusing the storage abstraction, connector reference list and host status.

**Decisions (made without asking, per the user's instruction)**
- Workflow: DRAFT → SUBMITTED → UNDER_REVIEW → APPROVED | REJECTED; the host then publishes (APPROVED → PUBLISHED) and pauses/resumes (PUBLISHED ⇄ PAUSED) with one `resume` endpoint for both "publish" and "resume"; admin SUSPENDED → APPROVED; ARCHIVED is final. A material edit (address, coordinates, charger type, connectors, power) of an APPROVED/PUBLISHED/PAUSED listing goes back to SUBMITTED (BR-CHG-05). BR-CHG-01/02/07, FR-CHG-06, FR-APPR-01 and the lifecycle diagram were updated accordingly.
- `published` is kept and mirrors `status = PUBLISHED` (database check), so existing indexes and later discovery queries keep working.
- Drafts may be incomplete: the listing columns became nullable; a check requires them in every status except DRAFT/ARCHIVED. Only `name` is required to save.
- Each listing owns a private CHARGER_SITE address row (address module API `AddressDirectory.saveChargerSite`); India only (6-digit PIN). Public coordinates are offset 200–500 m in a random direction and kept until the exact coordinates change.
- "Connector type" accepts several types per charger (existing `charger_connectors`), validated against the charger's AC/DC type with the existing connector reference data; `numberOfConnectors` (new `connector_count`) must cover every type. AC 0.1–43 kW, DC 5–350 kW.
- Pricing: hourly rate + optional minimum in INR (time-based only). Draft prices are corrected in place; later changes close the current `charger_pricing` row and add a new one.
- Photos: JPEG/PNG only, decoded and re-encoded as JPEG (≤ 1920 px, quality 0.85) so EXIF/GPS and any other metadata are dropped; ≥ 400 × 300 px, ≤ 50 MP, ≤ 5 MB, max 10 per listing; stored unencrypted (they are meant to become public) under `charger-photos/{chargerId}/` in the existing `FileStorage`; served only to the owner and admins for now.
- Only VERIFIED hosts create, edit, submit and publish; a SUSPENDED host may still pause or archive. Listing limit per host = setting `host.max_chargers` (20), archived listings excluded. Archive blocked while unpaid/confirmed/running bookings have not ended.
- Admin moderation is API only (no UI), audited, and admins cannot moderate their own listings. Weekly availability is not a submission requirement yet (availability module comes later).

**Implemented**
1. **Migration V16** (extends V3 `chargers`): status values and data mapping (`PENDING_APPROVAL` → `SUBMITTED`, `APPROVED`+published → `PUBLISHED`, `APPROVED` unpublished → `PAUSED`, `DELETED` → `ARCHIVED`), `deleted_at` → `archived_at`, nullable draft fields, new `property_type`, `manufacturer`, `model`, `connector_count`, `parking_details`, `suspension_reason`, 8 check constraints (3 replaced). Dev seed updated (2 PUBLISHED, 1 SUBMITTED, 1 DRAFT).
2. **Host API** `/api/v1/host/chargers` (HOST role): list (status filter, paging), create (draft), get, replace, submit (`422 CHARGER_LISTING_INCOMPLETE` with `details.missingFields`), resume (publish), pause, archive, photo upload / view / set cover / delete. Another host's listing → 404. Host row then listing row are locked (`SELECT … FOR UPDATE`) for every change.
3. **Admin API** `/api/v1/admin/chargers` (ADMIN role): queue (default SUBMITTED + UNDER_REVIEW), detail, photo, edit, start-review, approve, reject, suspend, reinstate, archive; audit actions `CHARGER_UPDATED`, `CHARGER_REVIEW_STARTED`, `CHARGER_APPROVED`, `CHARGER_REJECTED`, `CHARGER_SUSPENDED`, `CHARGER_REINSTATED`, `CHARGER_ARCHIVED`.
4. **Public** `GET /api/v1/public/amenities`.
5. **Storage**: new `storage/StoredFiles` (save-until-rollback, delete-after-commit) shared by charger photos and host verification documents (refactored, behaviour unchanged); `charger_images` holds key, type, width, height, size, order, cover.
6. **Cross-module APIs**: `host/HostDirectory` (host status by user/id, host row lock), `AddressDirectory` charger-site save/find/delete.
7. **Errors**: `HOST_NOT_VERIFIED` 403, `CHARGER_LISTING_LOCKED` 409, `CHARGER_STATUS_CONFLICT` 409, `CHARGER_LISTING_INCOMPLETE` 422, `CHARGER_LIMIT_REACHED` 422, `CHARGER_PHOTO_LIMIT_REACHED` 422, `CHARGER_PHOTO_REQUIRED` 422, `CHARGER_HAS_ACTIVE_BOOKINGS` 409; field codes `ADDRESS_INCOMPLETE`, `CONNECTOR_NOT_SUPPORTED`, `INVALID_POWER`, `TOO_FEW_CONNECTORS`, `INVALID_AMENITY`, `INVALID_IMAGE_FILE`, `IMAGE_TOO_SMALL`, `IMAGE_TOO_LARGE`.

**Files created**
- `backend/src/main/resources/db/migration/V16__charger_listing_management.sql`
- `backend/src/main/java/com/evshare/charger/`: `Charger`, `ChargerStatus`, `ChargerType`, `PropertyType`, `ParkingType`, `ChargerRepository`, `ChargerImage`, `ChargerImageRepository`, `ChargerPricing`, `ChargerPricingRepository`, `Amenity`, `AmenityRepository`, `AmenityResponse`, `AmenityController`, `ChargerListingRequest`, `ListingValues`, `ChargerListingResponse`, `ChargerListingSummary`, `ChargerViews`, `ChargerListingService`, `ChargerReviewService`, `ChargerPhotos`, `ChargerPhotoResponses`, `ChargerProperties`, `PublicLocation`, `HostChargerController`, `AdminChargerController`
- `backend/src/main/java/com/evshare/host/HostDirectory.java`, `backend/src/main/java/com/evshare/storage/StoredFiles.java`
- Tests: `charger/ChargerListingServiceTest`, `charger/ChargerPhotosTest`, `charger/PublicLocationTest`, `charger/TestImages`, `charger/ChargerListingIT`

**Files modified**
- `address/AddressDirectory.java`, `common/error/ErrorCode.java`, `host/VerificationDocuments.java` (uses `StoredFiles`), `application.yml` (`app.charger.*`), `db/dev-seed/R__dev_seed_data.sql`
- Tests: `database/SchemaMigrationIT` (16 migrations, new V16 constraint test, base graph PUBLISHED), `database/DevSeedDataIT`, `EvShareApplicationIT`, `auth/AuthFlowIT`, `user/UserProfileIT` (host listing endpoint now exists)
- Docs: `README.md`, `.env.example` (STORAGE_DIR comment), `project_details.md`, `PROJECT_STATUS.md`, `database/README.md`, `docs/database-design.md`, `docs/api-conventions.md`, `docs/business-rules.md`, `docs/business-requirements.md`, `docs/user-journeys.md`

**Dependencies added/changed:** none (JDK `javax.imageio` / `java.awt` for photos). Frontend not changed.

**Database changes:** V16 as above; totals 38 tables, 72 FKs, 117 checks, 154 indexes (MySQL 8.4, `information_schema`). Data mapping verified by applying V1–V15 and the previous seed to MySQL 8.4, pausing one listing and deleting another, then V16: rows became PUBLISHED, SUBMITTED, PAUSED, ARCHIVED with property types and connector counts filled.

**Tests executed (actual results)**
- `./mvnw verify` (full suite, Linux, Docker + MySQL 8.4 Testcontainers): unit/slice **228/228 passed** (new: ChargerListingServiceTest 12, ChargerPhotosTest 5, PublicLocationTest 51 incl. 50 repetitions); integration **84/84 passed** (new: ChargerListingIT 3; SchemaMigrationIT 30, DevSeedDataIT 7, UserProfileIT 12, AuthFlowIT 14, VehicleIT 6, HostOnboardingIT 3, ProdProfileIT 3, EvShareApplicationIT 6).
- The first targeted IT run failed at startup (Hibernate expected `INT` for `connector_count`, V16 had `SMALLINT`); fixed in V16 before commit and re-run.
- ChargerListingIT covers: driver 403, unverified host `HOST_NOT_VERIFIED`, draft with name only and missing fields, early submit 422, partial address / wrong connector / bad PIN 400, complete draft (address, public location 200–500 m away, INR price, amenities), in-place draft price edit, non-image 400, PNG with hidden text re-encoded without it (bytes on disk checked), photo download, cover switch, other host 404 on view/edit/archive/photo, anonymous 401, host on admin API 403, submit and lock, admin queue, approve-before-review 409, review + approve with audit rows, `published` false until the host publishes, publish/pause/resume, non-material edit keeps PUBLISHED with 2 price rows, last-photo deletion 422, material edit back to SUBMITTED and unpublished, archive (final, list filter); reject with reason and resubmission, suspend (resume/edit blocked), reinstate to APPROVED, audited admin edit, admin photo view, admin cannot moderate own listing, admin archive, unknown id 404; listing limit from settings (archived not counted), 10-photo limit, public amenities.
- Frontend not touched; not re-run. Verified on Linux only.

**Known limitations**
- No frontend pages; no admin UI.
- No weekly availability or blocked periods yet, so submission does not require an availability window (FR-CHG-06 check is added with the availability module).
- No public discovery/detail endpoints yet; when built they must show only PUBLISHED listings of VERIFIED hosts with ACTIVE accounts (BR-CHG-07) and only public fields (BR-PRIV-02). Suspending a host does not change listing statuses; discovery must filter by host status.
- Photo EXIF orientation is not applied, so a rotated phone photo can appear sideways; WebP is not accepted.
- No notifications on submission/decisions (notification module).
- An admin edit counts toward the same rules as a host edit (a material admin edit also sends the listing back to review).

### Prompt 10 – Charger host onboarding (2026-12-06)

**Scope:** become a host (existing driver, no second account), individual/business host type, host profile, business/address details, verification information with secure handling and data minimisation, verification status tracking, Host Agreement acceptance, onboarding progress; statuses DRAFT, SUBMITTED, UNDER_REVIEW, VERIFIED, REJECTED, SUSPENDED; admin review APIs only as far as the workflow needs (no admin UI); tests and docs. Built on branch `claude/project-thread-i895ad` (Prompt 9), integrating the Prompt 8 endpoint `POST /api/v1/users/me/host-capability` instead of duplicating it.

**Implemented**
1. **Migration V15** (extends V2 tables, nothing dropped): `host_profiles.status` now holds the six onboarding statuses (existing `ONBOARDING` → `DRAFT`, `ACTIVE` → `VERIFIED`, default `DRAFT`); new `host_type`, `legal_name`, `gstin`, `address_id` (composite FK to the host's own address through new `uk_addresses_id_user`), `agreement_version`, `submitted_at`, `reviewed_at`, `reviewed_by_user_id`, `rejection_reason`, queue index; `host_verifications.document_type`, `document_last4`, `document_content_type`, type `BUSINESS_REGISTRATION`; `terms_acceptances` type `HOST_AGREEMENT`. Pattern checks use case-sensitive `REGEXP_LIKE(…, 'c')` (the column collation is case-insensitive). Dev seed hosts now `VERIFIED`.
2. **Become a host**: `POST /users/me/host-capability` now creates the host in `DRAFT` (was `ACTIVE`), takes optional `hostType` and an optional `acceptHostTerms` (was required), adds HOST and keeps DRIVER on the same account. Requirements unchanged (ACTIVE, verified email, phone).
3. **Onboarding API** `/api/v1/host/onboarding` (HOST role): `GET` (status, details, verification checks, agreement, progress with steps/next step/`canSubmit`), `PUT /profile`, `PUT /business-details`, `POST /documents` (multipart), `PUT /payout`, `POST /agreement`, `POST /submit`. Every change locks the `host_profiles` row (`SELECT … FOR UPDATE`) so host edits and admin decisions cannot interleave. Edits allowed in DRAFT/REJECTED; locked during SUBMITTED/UNDER_REVIEW (`409 HOST_ONBOARDING_LOCKED`) and SUSPENDED (`409 HOST_CAPABILITY_SUSPENDED`); VERIFIED hosts may change only name/bio and accept a newer agreement.
4. **Steps and submission**: HOST_PROFILE, BUSINESS_DETAILS (address; plus legal name for BUSINESS), IDENTITY_DOCUMENT, BUSINESS_DOCUMENT (BUSINESS only), PAYOUT_DETAILS, HOST_AGREEMENT (current `HOST_AGREEMENT_VERSION`), SUBMISSION, VERIFICATION. Submit reports missing steps (`422 HOST_ONBOARDING_INCOMPLETE`, `details.missingSteps`), re-checks the phone number and adds a pending BANK_ACCOUNT check.
5. **Secure verification data**: documents are PDF/JPEG/PNG detected from their first bytes (never from the file name or client content type), max 5 MB; encrypted with AES-256-GCM (new `common/crypto/DataCipher`, key `DATA_ENCRYPTION_KEY`, AAD bound to the storage key) and written under a random key to private file storage (new `storage/FileStorage` + `LocalFileStorage`, `STORAGE_DIR`, `java.nio` only, path-traversal safe, atomic write, removed again on rollback). The database keeps only document type and the last 4 characters of the document number; no full ID numbers, dates of birth or images. Files are deleted after the admin decision (approve or reject); replaced pending files are deleted after commit. The payout account number is encrypted (AAD bound to the host row) and only `XXXXXX` + last 4 is ever returned; `PayoutDetailsRequest.toString()` masks it. Admin downloads are audited and sent with `Cache-Control: no-store`, `Content-Disposition: attachment`, `nosniff`.
6. **Admin review API** `/api/v1/admin/hosts` (ADMIN): queue (default SUBMITTED + UNDER_REVIEW, oldest first, status filter, paging), detail with owner contact, document download, `start-review` (SUBMITTED → UNDER_REVIEW), `approve` (UNDER_REVIEW → VERIFIED, pending checks APPROVED), `reject` (reason required, SUBMITTED/UNDER_REVIEW → REJECTED, checks REJECTED, host must upload documents again), `suspend` / `reinstate` (VERIFIED ⇄ SUSPENDED, account stays a driver). Own application `422 SELF_ACTION_NOT_ALLOWED`; wrong state `409 HOST_STATUS_CONFLICT`; every action audit-logged in the same transaction (`HOST_REVIEW_STARTED`, `HOST_DOCUMENT_VIEWED`, `HOST_VERIFIED`, `HOST_REJECTED`, `HOST_SUSPENDED`, `HOST_REINSTATED`).
7. **Errors**: new codes `HOST_ONBOARDING_LOCKED` 409, `HOST_STATUS_CONFLICT` 409, `HOST_ONBOARDING_INCOMPLETE` 422, `PAYLOAD_TOO_LARGE` 413; multipart size → 413, missing part → `VALIDATION_FAILED`, broken multipart → `MALFORMED_REQUEST`.
8. **Swagger**: tags Host onboarding and Admin: host verification.

**Files created**
- `backend/src/main/resources/db/migration/V15__host_onboarding.sql`
- `backend/src/main/java/com/evshare/host/`: `HostType`, `HostVerification`, `HostVerificationRepository`, `VerificationType`, `VerificationStatus`, `DocumentType`, `OnboardingStep`, `HostProperties`, `HostViews`, `VerificationDocuments`, `HostOnboardingService`, `HostOnboardingController`, `HostReviewService`, `AdminHostController`, `HostProfileRequest`, `BusinessDetailsRequest`, `PayoutDetailsRequest`, `AgreementRequest`, `ReasonRequest`, `HostOnboardingResponse`, `AdminHostSummaryResponse`, `AdminHostDetailResponse`
- `backend/src/main/java/com/evshare/common/crypto/`: `DataCipher`, `EncryptionProperties`; `backend/src/main/java/com/evshare/storage/`: `FileStorage`, `LocalFileStorage`, `StorageProperties`; `backend/src/main/java/com/evshare/address/AddressDirectory.java`
- Tests: `host/HostOnboardingServiceTest`, `host/VerificationDocumentsTest`, `host/HostOnboardingIT`, `common/crypto/DataCipherTest`, `storage/LocalFileStorageTest`

**Files modified**
- `host/HostProfile` (all columns, workflow methods), `HostStatus` (six statuses), `HostProfileRepository` (row locks, queue), `HostCapabilityService` / `HostCapabilityController` / `EnableHostRequest` / `HostCapabilityResponse` (DRAFT start, host type, optional agreement, `hostProfileId`, `verifiedAt` instead of `activatedAt`), `common/error/ErrorCode.java`, `common/error/GlobalExceptionHandler.java`
- `application.yml` (multipart limits, `app.encryption`, `app.storage`, `app.host`), `application-dev.yml` / `application-test.yml` (ephemeral encryption key allowed), `application-prod.yml` (`DATA_ENCRYPTION_KEY` required), `db/dev-seed/R__dev_seed_data.sql` (hosts `VERIFIED`)
- Tests: `host/HostCapabilityServiceTest`, `user/UserProfileIT` (DRAFT, agreement row), `database/SchemaMigrationIT` (15 migrations, V15 constraint test), `database/DevSeedDataIT` (VERIFIED hosts), `EvShareApplicationIT` (15 migrations), `ProdProfileIT` (test encryption key)
- Docs: `.env.example`, `README.md`, `project_details.md`, `docs/architecture.md` (§5 role table, §4 module table, §14 `DATA_ENCRYPTION_KEY` replaces planned `PAYOUT_ENCRYPTION_KEY`), `docs/api-conventions.md` (§3), `docs/database-design.md` (V15, §5.2, §11, §13), `docs/business-requirements.md` (FR-HOST-03 note), `database/README.md`, `PROJECT_STATUS.md`

**Dependencies added/changed:** none (JDK `javax.crypto` and `java.nio` only). Frontend not changed.

**APIs created:** `GET /api/v1/host/onboarding`, `PUT /api/v1/host/onboarding/profile`, `PUT /api/v1/host/onboarding/business-details`, `POST /api/v1/host/onboarding/documents`, `PUT /api/v1/host/onboarding/payout`, `POST /api/v1/host/onboarding/agreement`, `POST /api/v1/host/onboarding/submit`, `GET /api/v1/admin/hosts`, `GET /api/v1/admin/hosts/{hostProfileId}`, `GET /api/v1/admin/hosts/{hostProfileId}/verifications/{verificationId}/document`, `POST /api/v1/admin/hosts/{hostProfileId}/start-review|approve|reject|suspend|reinstate`. **Changed:** `POST /api/v1/users/me/host-capability` (starts DRAFT; `hostType` and optional `acceptHostTerms`), `GET/POST` response adds `hostProfileId`, `hostType`, renames `activatedAt` → `verifiedAt`. New field codes: `INVALID_GSTIN`, `INVALID_LAST4`, `INVALID_DOCUMENT_FILE`, `INVALID_ACCOUNT_NUMBER`, `INVALID_IFSC`, `AGREEMENT_VERSION_OUTDATED`.

**Database changes:** V15 as above: 10 columns on `host_profiles`, 3 on `host_verifications`, 2 FKs, 1 unique key, 1 index, check constraints replaced/added; totals 38 tables, 72 FKs, 112 checks, 154 indexes (MySQL 8.4, `information_schema`). Existing rows mapped losslessly; verified by applying V1–V14 + the previous seed to a MySQL 8.4 container, adding an `ONBOARDING` host, then V15 + the new seed: rows became `VERIFIED`, `VERIFIED`, `DRAFT` with no errors.

**Tests executed (actual results)**
- Unit/slice (`./mvnw verify`, surefire): **160/160 passed** (new: HostOnboardingServiceTest 13, VerificationDocumentsTest 3, DataCipherTest 3, LocalFileStorageTest 2, HostCapabilityServiceTest +1 = 7; existing 138).
- Integration (Docker + MySQL 8.4 via Testcontainers), first full run **76/80**: HostOnboardingIT 3/3, UserProfileIT 12, AuthFlowIT 14, VehicleIT 6, DevSeedDataIT 7, EvShareApplicationIT 6 passed; SchemaMigrationIT 28/29 (the new V15 test showed a lower-case GSTIN was accepted, because `REGEXP` follows the case-insensitive collation; fixed with `REGEXP_LIKE(…, 'c')` for the GSTIN and document suffix checks) and ProdProfileIT 0/3 (prod now requires `DATA_ENCRYPTION_KEY`; the test supplies a test key). Re-run alone after the fixes: SchemaMigrationIT **29/29**, ProdProfileIT **3/3**. The dev seed's agreement version was then aligned and DevSeedDataIT re-run alone: **7/7**. The full suite was not re-run after these two SQL-only changes.
- HostOnboardingIT covers: driver → host on the same account (no second user row), 403 on onboarding before becoming a host, progress 1/7 and missing steps on early submit, all steps, account number and document encrypted at rest (DB bytes and file on disk do not contain the plain values), responses never contain the number, storage keys or file contents, submit + lock, admin queue/detail, approve before review 409, start review, document download (bytes, type, no-store, attachment) and audit rows, approve → VERIFIED 100 % with files deleted, verified host renames but cannot change payout; business host: legal name required, GST certificate, missing BUSINESS_DOCUMENT, 3-character suffix rejected, rejection with reason (blank reason 400), files deleted, re-upload and resubmit; admin cannot review own application, HTML file 400, 5 MB+ file 413, unknown document type 400, suspend (driver features still work, edits 409, double suspend 409), reinstate, status filter, unknown id 404.
- Frontend not touched; not re-run. Verified on Linux only.

**Known limitations**
- No frontend pages (frontend auth comes first); no admin UI (later phase).
- No email notifications on submission/decision (notification module not built).
- Verified hosts cannot change payout details or business/identity data online; this needs a re-verification flow (with the payouts module). Payout bank accounts are not validated with a bank (penny drop) or KYC provider (FE-05).
- Documents are deleted after the decision, so re-verification needs a new upload; there is no time-based purge of documents of abandoned drafts yet.
- Losing or changing `DATA_ENCRYPTION_KEY` makes stored payout numbers and pending documents unreadable (no key rotation yet). In dev without the variable, data from an earlier run cannot be decrypted.
- Suspending a host does not yet hide its chargers (charger module, BR-CHG-08); charger creation must check `VERIFIED` when that module is built.
- Seeded hosts have no encrypted account number, so their payout step shows incomplete.

## Outstanding work / open questions

- GST treatment of commission/bookings to be reviewed with an accountant before public launch (not blocking development).
- Production map tile / geocoding account to be opened at deployment time (config only).
- All code lives on the single `main` branch (user's decision, 2027-01-01): commit and push every prompt there, no feature branches. The older `claude/project-thread-*` branches are fully contained in `main` and are no longer updated.
- Windows and macOS runs not yet verified on real machines (only Linux).
- ESLint not yet configured.
- Email delivery (notification module) is required before production sign-ups can verify email or reset passwords.
- Phone OTP verification, profile photo and vehicle image upload, account deletion (FR-PROF-03), payout detail changes for verified hosts and an admin UI for host review are still to be built.
- Frontend: pages for email verification and password reset links; admin pages and the hosts' booking pages are not built yet.
- The Host Agreement text is needed before hosts can sign up in production.
- Terms of Service and Privacy Policy texts and pages are needed before registration opens.
- `VITE_SUPPORT_EMAIL` must be set at build time for the Contact page to offer a way to write.
- Razorpay: run the sandbox with real test keys, then connect the checkout page; live keys and live webhook before launch.
- Secure, audited view of a host's full bank account number for payouts; provider fees and settlements in the ledger; finance pages for hosts and admins.
- Check-in, disputes, admin cancellation, notifications, place search with geocoding, rate limiting of public search, admin UI for listing moderation and photo EXIF orientation handling are still to be built.
- Production needs `DATA_ENCRYPTION_KEY` (backed up securely) and a backed-up absolute `STORAGE_DIR`.

## Next prompt

Connect the payment page to Razorpay Checkout. It needs Razorpay test keys in `.env` (README "Razorpay sandbox"):

> Read the EVShare project instructions, PROJECT_STATUS.md, project_details.md (§3, §5) and docs/architecture.md (§8). Connect the payment step of the booking page (`PaymentStep.tsx`) to Razorpay Checkout in test mode: open the checkout with the values of `POST /bookings/{reference}/payment`, send its signed result to `/payment/verify`, and follow the booking until the backend confirms it. Handle a closed checkout, failed payments and holds that end meanwhile. Add tests, check against the dev backend, update the docs and commit.

Small follow-up that can run at any time:

> Add the frontend pages for the emailed links: `/verify-email` and `/reset-password` (token from the URL fragment `#token=`), "forgot password" on the login page and "send a new confirmation email" on the profile, using the existing `/api/v1/auth/verify-email*` and `/auth/password-reset/*` endpoints. Add tests, update the docs and commit.
