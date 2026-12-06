# EVShare – Project Details

EVShare is a peer-to-peer EV charger sharing and booking marketplace connecting **EV Drivers**, **Charger Hosts** and **Admins** (reference model: https://co-charger.com/).

> **Current state (2026-12-06):** Phase 0 (business analysis), Phase 1 (architecture) and Phase 2 (project scaffolding) done. A runnable frontend and backend skeleton exists; **no business modules are implemented yet.** Sections marked *Planned* describe the agreed target. Nothing here should be read as implemented until the "Implemented functionality" section says so.

## 1. Requirements documents

| Document | Content |
|---|---|
| [docs/business-requirements.md](docs/business-requirements.md) | Business model, roles, MVP vs future scope, functional requirements (`FR-*`) with acceptance criteria, non-functional requirements (`NFR-*`), open questions |
| [docs/user-journeys.md](docs/user-journeys.md) | Journeys J01–J21 for Visitor, Driver, Host and Admin; booking and charger lifecycles |
| [docs/business-rules.md](docs/business-rules.md) | Business rules (`BR-*`), status machines, calculations, error codes, edge cases E01–E35 |
| [docs/architecture.md](docs/architecture.md) | Technical architecture: system, frontend, backend modules, database, auth, authorization, booking concurrency, payment, images, notifications, maps, environments, decisions AD-01..AD-10 (with Mermaid diagrams) |
| [docs/api-conventions.md](docs/api-conventions.md) | REST conventions: versioning, URL design, status codes, error body, money/time formats, pagination, idempotency, rate limits, webhooks |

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
│       │   └── db/migration/                           # Flyway (empty until first module)
│       └── test/java/com/evshare/                      # unit, @WebMvcTest, Testcontainers IT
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
├── docs/                            # requirements, rules, journeys, architecture, API conventions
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
- Datasource: Hikari `READ_COMMITTED`, Hibernate `ddl-auto: validate`, `open-in-view: false`, JDBC time zone UTC. Flyway enabled (`classpath:db/migration`).
- Actuator: only `health` exposed at `/api/v1/health`, details/components hidden, probe groups disabled.

## 4. Domain entities (Planned, conceptual)

| Entity | Key attributes | Notes |
|---|---|---|
| User | id, email, passwordHash, fullName, phone, status, emailVerifiedAt, roles, tokenVersion, failedLoginCount, loginLockedUntil | One user can be Driver and Host (BR-ACC-04) |
| HostProfile | userId, displayName, bio, payout account (encrypted), status, termsAcceptedAt | Host capability |
| Vehicle | id, userId, make, model, year, connectorTypes, batteryKwh, plate, isDefault | |
| Charger | id, hostId, title, description, chargerType, connectorTypes, powerKw, tethered, parkingType, address fields, exact lat/lng, public lat/lng, locality, timeZone, hourlyRate DECIMAL(12,2), minimumPrice DECIMAL(12,2), status, published, avgRating, reviewCount | Exact location private (BR-PRIV) |
| ChargerPhoto | id, chargerId, storagePath, sortOrder | |
| AvailabilityWindow | id, chargerId, dayOfWeek, startTime, endTime | Local time of charger |
| AvailabilityBlock | id, chargerId, startUtc, endUtc, reason | |
| Booking | id, reference, chargerId, driverId, vehicleSnapshot, startUtc, endUtc, durationMinutes, totalAmount DECIMAL(12,2), currency, commissionRate DECIMAL(5,2), cancellation policy snapshot, status, holdExpiresAt, checkInAt, completedAt, idempotencyKey, version | BR-BOOK |
| PaymentTransaction | id, bookingId, type (PAYMENT/REFUND), status, amount DECIMAL(12,2), currency, provider, providerRef, idempotencyKey | |
| WebhookEvent | providerEventId (unique), type, receivedAt, processedAt | Idempotency (BR-PAY-06) |
| EarningEntry | id, hostId, bookingId, gross, commission, net (all DECIMAL(12,2)), status, availableAt, payoutId | BR-EARN |
| Payout | id, hostId, amount DECIMAL(12,2), externalReference, paidAt, recordedBy | |
| Review | id, bookingId (unique), chargerId, driverId, rating, comment, hidden, hiddenReason | |
| Issue | id, bookingId, reporterId, type, description, status, resolution, refundAmount | |
| RefreshToken | id, userId, tokenHash, familyId, expiresAt, revokedAt | Auth (architecture §5) |
| Notification | id, userId, channel (EMAIL/IN_APP), template, payload, status, attempts, nextAttemptAt, sentAt, readAt | Outbox (architecture §10) |
| PlatformSetting | key, value, updatedBy, updatedAt | FR-ADM-08 |
| AuditLog | id, actorId, action, targetType, targetId, details, createdAt | |

Planned table groups, key unique constraints and indexes: docs/architecture.md §4. Detailed column definitions will be added here when the Flyway migrations are written.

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
- Project scaffolding (Phase 2): runnable backend skeleton (health endpoint, standard error body, request ids, deny-by-default stateless security, Flyway/JPA wired to MySQL) and frontend skeleton (router, typed API client with error parsing, CSS tokens, home page showing backend health). No business modules.
