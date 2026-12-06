# EVShare – Project Details

EVShare is a peer-to-peer EV charger sharing and booking marketplace connecting **EV Drivers**, **Charger Hosts** and **Admins** (reference model: https://co-charger.com/).

> **Current state (2026-12-06):** Phase 0 (business analysis), Phase 1 (architecture), Phase 2 (project scaffolding) and Phase 3 (initial database schema) done. A runnable frontend and backend skeleton exists and Flyway creates the full MySQL schema; **no business modules (Java entities, services, APIs) are implemented yet.** Sections marked *Planned* describe the agreed target. Nothing here should be read as implemented until the "Implemented functionality" section says so.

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
- **Authentication:** BCrypt; 15-min JWT access token (in memory in SPA) + rotating opaque refresh token in `HttpOnly; SameSite=Strict` cookie; `token_version` for instant revocation.
- **Authorization:** computed authorities `ROLE_DRIVER` / `ROLE_HOST` / `ROLE_ADMIN`; URL rules + service capability checks + owner-scoped queries (404 on foreign resources); separate DTOs for private fields.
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
│       │   ├── common/config/ClockConfig.java          # UTC Clock bean
│       │   ├── common/error/                           # ErrorCode, ApiException, ErrorResponse,
│       │   │                                           #   ErrorResponseFactory, GlobalExceptionHandler
│       │   ├── common/web/RequestIdFilter.java         # X-Request-Id header + MDC
│       │   └── security/SecurityConfig.java            # stateless; only /api/v1/health public
│       ├── main/resources/
│       │   ├── application.yml, application-dev.yml, application-prod.yml
│       │   ├── db/migration/                           # Flyway V1–V11: schema, reference data, integrity fixes
│       │   └── db/dev-seed/                            # R__dev_seed_data.sql (dev profile only)
│       └── test/java/com/evshare/                      # unit, @WebMvcTest, Testcontainers IT
│                                                       #   (database/SchemaMigrationIT, DevSeedDataIT)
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
- Spring profile defaults to `dev` (`spring.profiles.default`). `SPRING_PROFILES_ACTIVE` must be a real environment variable to change it. `application-prod.yml` removes datasource defaults so production fails fast if they are missing.
- Datasource: Hikari `READ_COMMITTED`, Hibernate `ddl-auto: validate`, `open-in-view: false`, JDBC time zone UTC. Flyway enabled (`classpath:db/migration`, migrations V1–V11). The `dev` profile adds `classpath:db/dev-seed` (development seed data); the `prod` profile pins locations to `classpath:db/migration` only.
- Actuator: only `health` exposed at `/api/v1/health`, details/components hidden, probe groups disabled.

## 4. Database schema (implemented)

The initial MySQL schema is implemented as Flyway migrations `V1`–`V11` in `backend/src/main/resources/db/migration/` and documented in **[docs/database-design.md](docs/database-design.md)** (conventions, every table, constraints, indexes, deletion policy, seed data, ER diagram: [Mermaid](docs/database-design.md#4-entity-relationship-diagram), [SVG](docs/database-er-diagram.svg), [PNG](docs/database-er-diagram.png)). No JPA entities exist yet; each module maps its tables when it is implemented (Hibernate `validate`).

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
| Integrity (V11) | composite FKs: booking vehicle owned by the driver, payments/refunds/earnings in the booking currency, payment earnings tied to the payment's booking; booking length 30 min–24 h; hold expiry after creation |
| Dev seed (`db/dev-seed`, dev profile only) | 1 admin, 2 drivers, 2 hosts (temporary passwords in docs/database-design.md §13 and database/README.md), 4 vehicles, 4 chargers (2 approved + published, 1 pending, 1 draft) with connectors, amenities, prices and 26 availability rules |

Key properties: 33 InnoDB `utf8mb4_0900_ai_ci` tables, 65 foreign keys, 91 CHECK constraints; UTC `DATETIME(6)`; money `DECIMAL(12,2)`, percentages `DECIMAL(5,2)`; `created_at`/`updated_at` everywhere except the two append-only logs; soft deletion for users, chargers, vehicles, addresses, messages (reviews hidden); financial rows never cascade-deleted; partial unique rules (one default vehicle, one current price, one current commission rule per scope, one cover image) via generated columns; booking overlap prevention stays the charger-row lock (architecture §7.3) with the overlap query reading `booking_holds`.

Deferred to their own phases: `refresh_tokens`, `email_verification_tokens`, `password_reset_tokens`, `terms_acceptances` (auth), `payment_webhook_events` (payments), `issues`, `review_reports`.

## 5. API endpoints

| Method & path | Auth | Response | Notes |
|---|---|---|---|
| `GET /api/v1/health` | public | `200 {"status":"UP"}` | Spring Boot Actuator health |
| any other path | – | `401 UNAUTHENTICATED` error body | Until the auth module exists |

Every response carries `X-Request-Id` (client value reused if it matches `[A-Za-z0-9-]{1,64}`, otherwise a 16-hex id). All errors use the body `{code, message, fieldErrors[], requestId, timestamp, details?}` (docs/api-conventions.md §5).

Implemented error codes (`ErrorCode`): `VALIDATION_FAILED` 400, `MALFORMED_REQUEST` 400, `UNAUTHENTICATED` 401, `FORBIDDEN` 403, `NOT_FOUND` 404, `METHOD_NOT_ALLOWED` 405, `UNSUPPORTED_MEDIA_TYPE` 415, `INTERNAL_ERROR` 500. Field-level codes from Bean Validation: `REQUIRED`, `INVALID_SIZE`, `INVALID_EMAIL`, `INVALID_FORMAT`, `OUT_OF_RANGE`, `INVALID`.

Business endpoints: none yet. Conventions: docs/api-conventions.md (audience prefixes `/public`, `/host`, `/admin`, `/webhooks`; money as decimal strings). Booking error codes: docs/business-rules.md §5. Representative endpoint map: docs/api-conventions.md §3.3.

## 6. Key business rules (summary)

- Only `APPROVED` + published chargers of active Hosts are discoverable (BR-CHG-07).
- Exact address visible only after booking confirmation (BR-PRIV-01).
- Time-based booking, 30-minute steps, 30 min–12 h, overlaps prevented transactionally (BR-BOOK-05).
- Price = max(hourly rate × hours, minimum price), calculated by backend, BigDecimal / DECIMAL(12,2), HALF_UP (BR-PAY-01/02).
- Booking confirmed only by verified payment response or signed webhook (BR-PAY-05).
- Default commission 12% deducted from Host share (BR-EARN-01); Driver refund 100% / 50% / 0% at ≥24 h / ≥2 h / <2 h (BR-CANC-01).
- Host earnings derived only from verified transactions (BR-EARN-02).

## 7. Dependencies

**Backend** (`backend/pom.xml`; versions managed by the Spring Boot 4.1.3 parent BOM): `spring-boot-starter-webmvc`, `-validation`, `-security`, `-data-jpa` (Hibernate 7.4.15.Final), `-flyway` + `flyway-mysql` (Flyway 12.4.0), `-actuator`, `mysql-connector-j` 26.10.0 (runtime). Test: `spring-boot-starter-test` (JUnit 5, Mockito, AssertJ), `-webmvc-test`, `-security-test`, `spring-boot-testcontainers`, `testcontainers-junit-jupiter` / `testcontainers-mysql` 2.0.5. Build: Maven 3.9.16 via Maven Wrapper 3.3.4, `maven-failsafe-plugin` for `*IT` tests. Remaining starters from architecture §17 (mail, thymeleaf, oauth2-resource-server, springdoc, imageio-webp) are added in the phase that first uses them.

**Frontend** (`frontend/package.json`, exact versions, `package-lock.json` committed): `react` 19.3.1, `react-dom` 19.3.1, `react-router` 8.5.3. Dev: `vite` 8.4.1, `@vitejs/plugin-react` 6.3.1, `typescript` 7.0.2, `vitest` 5.1.2, `jsdom` 31.0.1, `@testing-library/react` 16.3.3, `@testing-library/dom` 10.4.2, `@testing-library/jest-dom` 8.0.0, `@testing-library/user-event` 14.6.14, `@types/react` 19.3.3, `@types/react-dom` 19.3.0, `@types/node` 22.20.7. `leaflet` is added with the search/map feature. ESLint is deferred (not yet added).

**Tooling:** Java 21, Node.js ≥ 22.12 (Vite 8), MySQL 8.0+ (8.4 used for Docker/tests).

## 8. Implemented functionality

- Business analysis and requirements documentation (Phase 0).
- Architecture and API conventions documentation (Phase 1).
- Initial database schema (Phase 3): Flyway migrations V1–V11 creating 33 tables with keys, constraints, indexes and reference data; validated on MySQL 8.4 (Testcontainers + standalone, clean databases) and 8.0. Development seed data for the `dev` profile. No Java entities or business logic yet.
- Project scaffolding (Phase 2): runnable backend skeleton (health endpoint, standard error body, request ids, deny-by-default stateless security, Flyway/JPA wired to MySQL) and frontend skeleton (router, typed API client with error parsing, CSS tokens, home page showing backend health). No business modules.
