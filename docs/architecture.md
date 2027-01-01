# EVShare – Application Architecture

| Item | Value |
|---|---|
| Document status | Draft v1.0 (Phase 1 – architecture design, no code yet) |
| Date | 2026-12-06 |
| Related | [business-requirements.md](business-requirements.md), [business-rules.md](business-rules.md), [user-journeys.md](user-journeys.md), [api-conventions.md](api-conventions.md) |

This document defines **how** EVShare will be built. It describes target design only; nothing here is implemented until [project_details.md](../project_details.md) §"Implemented functionality" says so. Requirement IDs (`FR-*`, `NFR-*`, `BR-*`) refer to the Phase 0 documents.

**Guiding constraints** (from the project instructions):

- One deployable backend (modular monolith), one single-page frontend, one MySQL database. No microservices, message brokers, caches, search engines or container orchestrators in the MVP.
- Every piece of infrastructure must be justified by an MVP requirement.
- Runs on Windows, Linux and macOS without code changes (NFR-19). Only production deployment scripts target Ubuntu.
- Minimal, pinned dependencies.

---

## Contents

1. [Overall system architecture](#1-overall-system-architecture)
2. [Frontend architecture](#2-frontend-architecture)
3. [Backend package structure](#3-backend-package-structure)
4. [Database architecture](#4-database-architecture)
5. [Authentication architecture](#5-authentication-architecture)
6. [Authorization architecture](#6-authorization-architecture)
7. [Booking architecture and concurrency strategy](#7-booking-architecture-and-concurrency-strategy)
8. [Payment architecture](#8-payment-architecture)
9. [Image storage architecture](#9-image-storage-architecture)
10. [Notification architecture](#10-notification-architecture)
11. [Map and geolocation architecture](#11-map-and-geolocation-architecture)
12. [Frontend–backend communication](#12-frontendbackend-communication)
13. [Scheduled jobs](#13-scheduled-jobs)
14. [Environment configuration](#14-environment-configuration)
15. [Development and production environments](#15-development-and-production-environments)
16. [Testing architecture](#16-testing-architecture)
17. [Technology and dependency list](#17-technology-and-dependency-list)
18. [Architecture decisions and open items](#18-architecture-decisions-and-open-items)

---

## 1. Overall system architecture

EVShare is a three-tier web application:

| Tier | Component | Responsibility |
|---|---|---|
| Presentation | React + TypeScript SPA built by Vite into static files | UI, routing, form input, map display. Holds no business rules that affect money, availability or privacy. |
| Application | Spring Boot modular monolith (single executable JAR) | REST API, all business rules, pricing, booking concurrency, payment verification, scheduled jobs, email sending, image processing. |
| Data | MySQL 8.0+ (InnoDB, utf8mb4) | System of record for all data, including money ledger and notification outbox. |
| Files | Local file system directory (configurable path) | Charger photos (processed copies only). |

External services (all reached only from the backend except map tiles and the payment checkout widget):

| Service | Used for | Called by |
|---|---|---|
| Payment provider (Razorpay – see §8) | Payment orders, checkout, refunds, webhooks | Backend (API + webhooks); browser loads the provider's hosted checkout script |
| SMTP server | Transactional email | Backend |
| Map tile server (OpenStreetMap-compatible URL, configurable) | Map background tiles | Browser |
| Geocoding API (Nominatim-compatible, configurable) | Address/place → coordinates, coordinates → locality, time zone | Backend only (proxied) |

```mermaid
flowchart LR
    subgraph Client["User's browser (desktop / mobile)"]
        SPA["EVShare SPA<br/>React + TypeScript"]
        Checkout["Payment provider<br/>hosted checkout"]
    end

    subgraph Server["Production host (Ubuntu)"]
        Nginx["Nginx<br/>TLS, static files,<br/>reverse proxy"]
        subgraph App["Spring Boot application (single JAR)"]
            API["REST API /api/v1"]
            Modules["Domain modules<br/>auth, user, host, charger,<br/>search, booking, payment,<br/>review, earnings, admin"]
            Jobs["Scheduled jobs"]
            Outbox["Email sender<br/>(outbox worker)"]
        end
        DB[("MySQL 8")]
        Files[["Upload directory<br/>(charger photos)"]]
    end

    Tiles["Map tile server"]
    Geo["Geocoding API"]
    Pay["Payment provider API"]
    SMTP["SMTP server"]

    SPA -- "HTTPS JSON /api/v1" --> Nginx
    SPA -- "static assets" --> Nginx
    SPA -- "tiles" --> Tiles
    SPA --> Checkout
    Checkout --> Pay
    Nginx --> API
    API --> Modules
    Modules --> DB
    Modules --> Files
    Jobs --> Modules
    Outbox --> DB
    Outbox --> SMTP
    Modules -- "server-side calls" --> Pay
    Modules -- "server-side calls" --> Geo
    Pay -- "signed webhooks" --> Nginx
```

**Key properties**

- **Single origin.** In production Nginx serves the SPA and proxies `/api/` to the backend on the same domain, so no CORS is needed and cookies can be `SameSite=Strict`. In development the Vite dev server proxies `/api` to the backend to reproduce this.
- **Stateless application tier.** No HTTP session state in memory; authentication uses tokens (§5). The MVP runs one backend instance; scaling to two instances later only requires adding a job lock (§13) and shared file storage (§9).
- **The database is the only coordination point.** Booking concurrency, idempotency, job progress and the notification outbox all rely on MySQL transactions and constraints, so no Redis or message broker is needed.

---

## 2. Frontend architecture

### 2.1 Stack

| Concern | Choice | Reason |
|---|---|---|
| Language / build | TypeScript (strict) + Vite | Required stack; fast dev server, static build |
| UI | React 19 function components and hooks | Required stack |
| Routing | `react-router` (data-less "declarative" mode) | Only routing library needed |
| Server data | Small typed `fetch` wrapper + custom hooks (`useApi`) | Avoids a data-fetching library; API surface is modest |
| Global state | React Context for auth session and current user only | No Redux/Zustand needed |
| Forms | Controlled components + small validation helpers; backend field errors mapped onto fields | No form library needed |
| Styling | Plain CSS: global `tokens.css` (CSS custom properties) + CSS Modules per component (built into Vite) | "Lightweight CSS", no UI framework |
| Map | Leaflet used directly through a thin `<MapView>` wrapper component | Small, open-source, no API key (§11) |
| Dates | Native `Intl.DateTimeFormat` with the charger's IANA time zone | No date library needed |
| Testing | Vitest + React Testing Library + jsdom | Required stack (RTL); Vitest reuses Vite config |

### 2.2 Folder structure

```
frontend/
├── index.html
├── package.json / package-lock.json     # exact versions pinned
├── vite.config.ts                       # dev proxy /api -> backend
├── (env from repository-root .env)      # Vite envDir = ..; only VITE_* reach the browser
└── src/
    ├── main.tsx                         # bootstrap
    ├── app/
    │   ├── App.tsx                      # session restore, focus and scroll
    │   ├── routes.tsx                   # route table, lazy-loaded areas
    │   ├── PublicLayout.tsx, AccountLayout.tsx
    │   └── guards.tsx                   # RequireAuth, RequireRole
    ├── api/
    │   ├── http.ts                      # fetch wrapper: base URL, headers, error parsing
    │   ├── session.ts                   # access token in memory, refresh, login, logout
    │   ├── client.ts                    # calls as the signed-in user, refresh on 401
    │   ├── errors.ts                    # ApiError type (code, message, fieldErrors)
    │   └── types.ts                     # shared DTO types (Money, Page<T>, ...)
    ├── features/
    │   ├── auth/                        # login, register, password change
    │   ├── search/                      # map + list search, filters
    │   ├── charger-details/             # details page, slot picker, quote
    │   ├── booking/                     # checkout, my bookings, cancellation, check-in
    │   ├── account/                     # profile, vehicles, password
    │   ├── host/                        # onboarding, listings, availability, host bookings, earnings
    │   ├── reviews/
    │   └── admin/                       # approval queue, users, bookings, issues, payouts, settings
    ├── components/                      # shared UI: Button, Field, Modal, Pagination, MapView, Money
    ├── lib/                             # formatMoney, formatDateTime(zone), idempotencyKey
    └── styles/
        ├── tokens.css                   # colours, spacing, typography variables
        └── global.css
```

Each `features/<name>/` folder holds its pages, feature components, `api.ts` (typed calls for that feature) and tests side by side.

### 2.3 Rules

- **No business-critical logic in the browser.** The frontend never computes payable amounts, refunds, slot availability or commission; it displays backend results (FR-DET-03/04, FR-CANC-05, BR-PAY-04).
- **Money is displayed, never calculated.** Amounts arrive as decimal strings (see api-conventions §6) and are only formatted with `Intl.NumberFormat`.
- **Times** are displayed in the charger's time zone with the zone label (NFR-12); the browser's own zone is used only for "now"-relative text.
- **Code splitting.** The `host` and `admin` areas and the Leaflet map are lazy-loaded routes/components so that a Driver's first load stays under the 300 KB gzipped budget (NFR-14).
- **Route guards** only improve UX. Every permission is enforced again on the backend (§6).
- **Accessibility** (NFR-18): semantic HTML, labelled form controls, focus management in modals, the list view is the accessible alternative to the map.

```mermaid
flowchart TB
    subgraph Browser
        Routes["routes.tsx<br/>(public / auth / host / admin)"]
        Guards["Route guards"]
        Pages["Feature pages"]
        Comp["Shared components"]
        AuthCtx["api/session<br/>(access token in memory,<br/>current user)"]
        Client["api/client.ts"]
    end
    Routes --> Guards --> Pages
    Pages --> Comp
    Pages --> AuthCtx
    Pages -- "feature api.ts" --> Client
    AuthCtx --> Client
    Client -- "fetch /api/v1/** <br/>Authorization: Bearer" --> Backend["Spring Boot API"]
    Client -- "401 → POST /auth/refresh<br/>(HttpOnly cookie)" --> Backend
```

---

## 3. Backend package structure

### 3.1 Modular monolith

The backend is one Maven project (`backend/`, built with the Maven Wrapper) producing one JAR. Code is organised **by business module first, then by layer**. Modules map one-to-one to the requirement areas.

```
backend/
├── mvnw, mvnw.cmd, .mvn/                     # Maven Wrapper (cross-platform)
├── pom.xml                                   # pinned versions
└── src/
    ├── main/java/com/evshare/
    │   ├── EvShareApplication.java
    │   ├── common/                           # shared kernel (no business rules)
    │   │   ├── config/                       # Clock, Jackson, scheduling, web config
    │   │   ├── error/                        # ApiException, ErrorCode, GlobalExceptionHandler
    │   │   ├── money/                        # Money helpers (BigDecimal, HALF_UP, currency)
    │   │   ├── time/                         # UTC/zone helpers, 30-minute step validation
    │   │   ├── web/                          # PageResponse, request-id filter, rate limiter
    │   │   └── persistence/                  # BaseEntity (id, createdAt, updatedAt, version)
    │   ├── security/                         # SecurityConfig, JWT encode/decode, auth filter,
    │   │                                     #   CurrentUser, ownership helpers
    │   ├── auth/                             # register, login, refresh, logout, verify, reset
    │   ├── user/                             # User, profile, vehicles, account deletion
    │   ├── host/                             # HostProfile, onboarding, payout account (encrypted)
    │   ├── charger/                          # Charger, photos, availability windows/blocks,
    │   │                                     #   approval workflow, location obfuscation
    │   ├── search/                           # discovery queries, slot calculation (read side)
    │   ├── booking/                          # quote, create, cancel, check-in, complete,
    │   │                                     #   expiry/no-show jobs, issues
    │   ├── payment/                          # PaymentGateway port, provider adapter,
    │   │                                     #   transactions ledger, webhooks, refunds
    │   ├── earnings/                         # earning entries, payouts
    │   ├── review/                           # reviews, rating aggregation, moderation
    │   ├── notification/                     # outbox, email templates, sender job, in-app list
    │   ├── storage/                          # FileStorage (local), image processing
    │   ├── geo/                              # geocoding client, distance, time zone lookup
    │   └── admin/                            # settings, audit log, dashboard, admin-only facades
    ├── main/resources/
    │   ├── application.yml                   # defaults + ${ENV_VAR} placeholders
    │   ├── application-dev.yml / -prod.yml
    │   ├── db/migration/                     # Flyway V1__init.sql, V2__..., ...
    │   └── templates/email/                  # Thymeleaf email templates
    └── test/java/com/evshare/...             # mirrors main packages
```

### 3.2 Inside a module

Every business module uses the same flat layout (sub-packages only when a module grows past ~15 classes):

| Class kind | Example (booking module) | Visibility |
|---|---|---|
| Controller | `BookingController`, `HostBookingController`, `AdminBookingController` | public |
| Request/response DTOs (Java records) | `CreateBookingRequest`, `BookingResponse` | public |
| Service (transaction boundary) | `BookingService`, `BookingQueryService` | public (the module's API) |
| Entity, enums | `Booking`, `BookingStatus` | public (read by other modules through services) |
| Repository | `BookingRepository` | **package-private** |
| Job | `BookingExpiryJob` | package-private |

**Module rules**

1. Layering is controller → service → repository (NFR-20). Controllers contain no business logic; they validate input shape (Bean Validation), call one service method and map to DTOs.
2. A module may call another module's **public service**, never its repository. Package-private repositories make this a compile-time rule without extra tooling.
3. Entities are never returned from controllers; DTOs are. This keeps private fields (exact address, phone, plate) out of public responses by construction (NFR-07).
4. Transactions start in services (`@Transactional`), never in controllers.
5. Cross-module dependencies point one way (no cycles):

```mermaid
flowchart TD
    auth --> user
    host --> user
    charger --> host
    charger --> storage
    charger --> geo
    search --> charger
    booking --> charger
    booking --> user
    booking --> payment
    earnings --> payment
    booking --> earnings
    review --> booking
    admin --> booking
    admin --> charger
    admin --> user
    admin --> earnings
    admin --> review

    booking --> notification
    charger --> notification
    auth --> notification
    earnings --> notification
    payment -. "callback interface<br/>PaymentEventHandler" .-> booking

    subgraph shared["shared by all"]
        common
        security
    end
```

`payment` must tell `booking` when a payment succeeds without depending on it (that would create a cycle). `payment` defines a small `PaymentEventHandler` interface; `booking` implements it. This is the only callback interface planned.

`admin` contains settings, the audit log and the dashboard; admin-only endpoints for other domains live in those domains' modules (e.g. `AdminBookingController` in `booking`) so business rules stay in one place.

---

## 4. Database architecture

### 4.1 Platform

| Setting | Value | Reason |
|---|---|---|
| Engine | MySQL 8.0+ InnoDB | Required; row-level locks and transactions for booking concurrency |
| Character set | `utf8mb4` / `utf8mb4_0900_ai_ci` | Full Unicode, case-insensitive email comparison (BR-ACC-01) |
| Isolation level | `READ COMMITTED` (set on the connection pool) | Predictable locking; avoids gap-lock deadlocks of `REPEATABLE READ`. Correctness for bookings comes from explicit row locks (§7). |
| Time | All `DATETIME(6)` columns hold **UTC**; JDBC `connectionTimeZone=UTC`, Hibernate `jdbc.time_zone=UTC`, Java type `Instant` | NFR-12; independent of server OS time zone |
| Money | `DECIMAL(12,2)`; percentages `DECIMAL(5,2)`; Java `BigDecimal` | BR-PAY-01 |
| Coordinates | `DECIMAL(9,6)` latitude/longitude columns | ~0.1 m precision; simple B-tree indexing (§11) |
| Primary keys | `BIGINT AUTO_INCREMENT` internal ids | Simple, efficient joins |
| Public identifiers | Bookings exposed by `reference` (`EVS-XXXXXX`); other resources by id with ownership checks | Non-guessable booking reference (FR-BOOK-08); IDOR prevented by authorization, not by obscurity |
| Schema changes | **Flyway** versioned SQL migrations in `db/migration`; Hibernate `ddl-auto=validate` | NFR-20; schema is reviewed SQL, not generated |
| Optimistic locking | `version` column on mutable aggregates (charger, booking, host profile, settings) | Detects lost updates on concurrent edits |

### 4.2 Table groups

> **Implemented:** the initial schema (Flyway `V1`–`V10`) is documented in [database-design.md](database-design.md), which supersedes the planned table list and constraints below (differences: database-design.md §9).

The originally planned tables and their ownership:

| Module | Tables |
|---|---|
| user / auth | `users`, `user_roles`, `refresh_tokens`, `email_verification_tokens`, `password_reset_tokens`, `vehicles`, `vehicle_connectors`, `terms_acceptances` |
| host | `host_profiles`, `host_verifications` (payout account number and verification document files AES-256-GCM encrypted, NFR-08; documents deleted after review) |
| charger | `chargers`, `charger_connectors`, `charger_amenities`, `charger_photos`, `availability_windows`, `availability_blocks` |
| booking | `bookings`, `booking_status_history`, `issues` |
| payment | `payment_transactions`, `webhook_events` |
| earnings | `earning_entries`, `payouts` |
| review | `reviews`, `review_reports` |
| notification | `notifications` (outbox + in-app list) |
| admin | `platform_settings`, `audit_logs` |

```mermaid
erDiagram
    users ||--o{ user_roles : has
    users ||--o{ vehicles : owns
    users ||--o| host_profiles : "may become host"
    users ||--o{ refresh_tokens : has
    host_profiles ||--o{ chargers : lists
    chargers ||--o{ charger_photos : has
    chargers ||--o{ availability_windows : "weekly schedule"
    chargers ||--o{ availability_blocks : "blocked ranges"
    chargers ||--o{ bookings : "booked as"
    users ||--o{ bookings : "drives"
    bookings ||--o{ booking_status_history : logs
    bookings ||--o{ payment_transactions : "paid / refunded by"
    bookings ||--o| earning_entries : "earns (net of commission)"
    payouts ||--o{ earning_entries : settles
    host_profiles ||--o{ payouts : receives
    bookings ||--o| reviews : "reviewed in"
    bookings ||--o{ issues : "reported in"
    users ||--o{ notifications : receives
    users ||--o{ audit_logs : "acts in (admin)"
```

### 4.3 Key constraints and indexes (decided now because they shape the code)

| Table | Constraint / index | Purpose |
|---|---|---|
| `users` | `UNIQUE(email)` (stored lowercase) | BR-ACC-01 |
| `chargers` | `INDEX(status, published, public_lat, public_lng)` | Discovery bounding-box search (§11) |
| `bookings` | `UNIQUE(reference)` | FR-BOOK-08 |
| `bookings` | `UNIQUE(driver_id, idempotency_key)` | Duplicate submission returns same booking (E35) |
| `bookings` | `INDEX(charger_id, status, start_at, end_at)` | Overlap check inside the lock (§7) |
| `bookings` / `booking_holds` | `booking_holds INDEX(released_at, expires_at)`, `bookings INDEX(status, end_at)` | Expiry / no-show / auto-complete jobs (hold moved to `booking_holds`, see database-design.md) |
| `payment_transactions` | `UNIQUE(provider, provider_ref)`, `UNIQUE(idempotency_key)` | One ledger row per provider payment/refund |
| `webhook_events` | `UNIQUE(provider, provider_event_id)` | Webhook idempotency (BR-PAY-06) |
| `earning_entries` | `UNIQUE(booking_id, entry_type)` | One primary earnings entry per booking (FR-PAY-04) |
| `reviews` | `UNIQUE(booking_id)` | One review per booking (BR-REV-01) |
| money columns | `CHECK (amount >= 0)` where applicable | Defence in depth |

Deletion: users and chargers are **soft-deleted** (status `DELETED`, personal data anonymised for users per NFR-09); financial rows are never deleted.

---

## 5. Authentication architecture

### 5.1 Approach: short-lived JWT access token + rotating refresh token cookie

| Element | Design |
|---|---|
| Password storage | BCrypt, cost 12, via Spring Security `PasswordEncoder` (NFR-01) |
| Access token | JWT signed HS256 with `JWT_SECRET` (≥ 256-bit, from env). Lifetime 15 min. Claims: `sub` (user id), `sid` (login session id), `tv` (token version), `iss`, `iat`, `exp`. **No roles in the token**; they are loaded per request (§5.3). Sent as `Authorization: Bearer <token>`. Kept **only in memory** in the SPA (never `localStorage`). |
| Refresh token | 256-bit random opaque value. Stored server-side as SHA-256 hash in `refresh_tokens`; the family is a row in `auth_sessions` (one per login, with `revoked_at`/`revoke_reason`). Expiry 14 days from issue. Sent to the browser as cookie `evs_refresh`: `HttpOnly; Secure; SameSite=Strict; Path=/api/v1/auth`. |
| Rotation | Every `/auth/refresh` revokes the presented token and issues a new one in the same family. Re-use of a revoked token revokes the whole family (theft detection). |
| Logout | Revokes the session (refresh token family) and clears the cookie (FR-AUTH-05). Because access tokens carry `sid`, that session's access tokens are rejected on the next request too. `POST /auth/logout-all` revokes every session and increments `token_version`. |
| Revocation of access tokens | `users.token_version` is incremented on password reset/change, suspension and deletion. The auth filter rejects tokens whose `tv` differs. Effect is immediate (FR-AUTH-06, FR-AUTH-09). |
| Email verification / password reset tokens | Random 256-bit values, stored hashed, single use, expiry 24 h / 30 min (FR-AUTH-02, FR-AUTH-06). |
| Login throttling | `users.failed_login_count`, `users.login_locked_until` (BR-ACC-06) plus per-IP rate limit on auth endpoints (NFR-06). |
| CSRF | API endpoints use the `Authorization` header, which browsers never attach automatically, so they are not CSRF-exposed; Spring CSRF protection is disabled for them. The only cookie-authenticated endpoints (`/auth/refresh`, `/auth/logout`, plus `/auth/login` which sets the cookie) are protected by `SameSite=Strict`, `Path=/api/v1/auth` **and** an `Origin` allow-list check (`APP_BASE_URL` origin + `CORS_ALLOWED_ORIGINS`; `Referer` is used when `Origin` is absent; requests with neither, i.e. non-browser clients, are accepted). The bearer token is ignored on the public auth endpoints, so a stale access token never blocks login, refresh or logout. |
| JWT library | Spring Security OAuth2 Resource Server's built-in `NimbusJwtEncoder/Decoder` (no third-party JWT library) |

Why not server-side HTTP sessions: sessions would need sticky routing or Spring Session storage later and full CSRF token handling in the SPA. Why not long-lived JWTs alone: they cannot be revoked. The chosen design gives stateless requests plus immediate revocation.

### 5.2 Flows

```mermaid
sequenceDiagram
    autonumber
    participant B as Browser (SPA)
    participant A as Backend /api/v1/auth
    participant DB as MySQL

    B->>A: POST /auth/login {email, password}
    A->>DB: load user, check status, lock, BCrypt verify
    A->>DB: insert refresh_tokens (hash, family, expiry)
    A-->>B: 200 {accessToken, expiresIn, user} + Set-Cookie evs_refresh (HttpOnly)
    Note over B: access token kept in memory only

    B->>A: GET /api/v1/bookings (Authorization: Bearer ...)
    A->>A: verify JWT signature + exp
    A->>DB: load user (status, token_version, roles)
    A-->>B: 200 data

    Note over B: access token expired or page reloaded
    B->>A: POST /auth/refresh (cookie sent automatically)
    A->>DB: find token by hash, check not revoked/expired
    A->>DB: revoke old, insert new (same family)
    A-->>B: 200 {accessToken} + Set-Cookie new evs_refresh
```

### 5.3 Per-request authentication

The JWT filter verifies signature, issuer and expiry, then loads the user by primary key to check `status` (`ACTIVE`/`PENDING_VERIFICATION` allowed, `SUSPENDED` → 403 `ACCOUNT_SUSPENDED`, `DELETED` rejected), `token_version`, that the `sid` session is not revoked, and loads the roles from `user_roles`. The result is the `CurrentUser` principal. These three indexed primary-key lookups are the price of instant revocation and are well within the NFR-13 budget. Implemented in `auth/DatabaseAccessTokenAuthenticator` (Prompt 7).

---

## 6. Authorization architecture

### 6.1 Roles and capabilities

A user is never "only a host": one account holds any combination of roles (e.g. `DRIVER` + `HOST`). Authorities are loaded from `user_roles` on every request, so a granted or removed role applies to existing tokens immediately (implemented in Prompt 7):

| Authority | Granted when | BR |
|---|---|---|
| `ROLE_DRIVER` | `user_roles` row `DRIVER`, created for every account at registration | BR-ACC-04 |
| `ROLE_HOST` | `user_roles` row `HOST`, added to the same account by "become a host" (`POST /users/me/host-capability`), which starts onboarding in `host_profiles.status = DRAFT`; listing chargers additionally requires `VERIFIED` after admin review, and host suspension (`SUSPENDED`) is checked by host services (BR-ACC-07) | BR-ACC-04, FR-HOST-05 |
| `ROLE_ADMIN` | `user_roles` row `ADMIN` (only created by another Admin or `ADMIN_BOOTSTRAP_EMAIL` at startup when no admin exists) | BR-ACC-04, BR-ACC-09 |
| `EMAIL_VERIFIED` (attribute, not a role) | `email_verified_at` set and status `ACTIVE` | BR-ACC-05 |

### 6.2 Three enforcement layers

| Layer | Mechanism | Example |
|---|---|---|
| 1. URL rules (coarse) | `SecurityFilterChain`: `/api/v1/public/**` and `/api/v1/auth/**` open; `/api/v1/host/**` requires `ROLE_HOST` (onboarding endpoints excepted); `/api/v1/admin/**` requires `ROLE_ADMIN`; `/api/v1/webhooks/**` open but signature-verified; everything else authenticated | Visitor cannot call `/api/v1/bookings` |
| 2. Capability checks in services | Explicit guard calls such as `requireVerified(user)` | Unverified user booking → 403 `EMAIL_NOT_VERIFIED` (FR-AUTH-08) |
| 3. Ownership checks in services | Every query for a user-owned resource is **scoped by owner in the repository query** (`findByIdAndHostId`, `findByReferenceAndDriverId`). A miss returns 404 `NOT_FOUND` (not 403) so existence is not leaked | Host A cannot read Host B's charger (NFR-04) |

**Field-level privacy** (BR-PRIV) is enforced by **separate response DTOs**: `PublicChargerSummary`/`PublicChargerDetail` have no address or exact coordinates fields at all; `HostChargerResponse` and `BookingDetailsResponse` include them only when the BR-PRIV-01 condition holds. Contract tests assert those fields are absent (E29).

Admin write actions go through services that write an `audit_logs` row in the same transaction (BR-ADM-01).

---

## 7. Booking architecture and concurrency strategy

This section was written before implementation and updated to match the booking engine built in Prompt 14.

### 7.1 Booking flow

```mermaid
sequenceDiagram
    autonumber
    participant B as Browser
    participant BK as BookingService
    participant DB as MySQL
    participant PG as PaymentGateway
    participant P as Provider

    B->>BK: GET /chargers/{id}/availability?from=
    BK-->>B: free start times (computed server-side)
    B->>BK: POST /bookings/quote {chargerId, vehicleId, startAt, durationMinutes}
    BK-->>B: {total, currency, breakdown} (no DB write)
    B->>BK: POST /bookings (Idempotency-Key header)
    BK->>DB: BEGIN, lock driver row, lock charger row (FOR UPDATE)
    BK->>DB: re-validate + overlap query
    BK->>DB: INSERT booking PENDING_PAYMENT + booking_holds row, expires_at = now + 10 min
    BK->>DB: COMMIT
    BK-->>B: 201 booking (reference, total, payBefore)
    B->>BK: POST /bookings/{ref}/payment (Idempotency-Key header)
    BK->>PG: createOrder(reference, total, currency)
    PG->>P: create order / payment intent
    PG-->>BK: providerOrderId
    BK-->>B: {provider, orderId, amount, payBefore, checkout}
    B->>P: hosted checkout (card / UPI)
    P-->>B: success callback (payload + signature)
    B->>BK: POST /bookings/{ref}/payment/verify {payload, signature}
    P-->>BK: webhook payment.captured (signed)
    Note over BK: whichever arrives first confirms,<br/>the other is an idempotent no-op (§8)
    BK-->>B: booking CONFIRMED (exact address now visible)
```

The provider order is created by its own request **after** the booking transaction commits, so a slow provider call never holds the charger lock. If order creation fails the booking stays `PENDING_PAYMENT`, the client can retry `POST /bookings/{ref}/payment` within the hold, and the expiry job eventually frees the slot.

### 7.2 Validation order (inside the transaction)

1. Driver: `ACTIVE`, email verified, phone present → `EMAIL_NOT_VERIFIED`, `PHONE_REQUIRED`.
2. Driver pending-booking limit (BR-BOOK-07) → `TOO_MANY_PENDING`.
3. Charger discoverable (BR-CHG-07) → `CHARGER_NOT_AVAILABLE`; not own charger → `OWN_CHARGER`.
4. Vehicle owned and compatible (BR-BOOK-04) → `VEHICLE_NOT_FOUND`, `VEHICLE_INCOMPATIBLE`.
5. Time: 30-minute steps, duration 30 min–12 h, lead time, horizon → `INVALID_TIME_STEP`, `INVALID_DURATION`, `LEAD_TIME_TOO_SHORT`, `BEYOND_BOOKING_HORIZON`.
6. Inside weekly windows (in charger time zone, DST rules BR-AVL-06) → `OUTSIDE_AVAILABILITY`; not in a block → `SLOT_BLOCKED`.
7. No overlapping active booking → `SLOT_UNAVAILABLE` (409).
8. Price calculated from current charger rate and settings; snapshot stored (BR-BOOK-08).

Steps 1–6 also run in the quote endpoint (without locks) so the user sees errors early; **only the locked check in step 7 is authoritative.**

### 7.3 Concurrency strategy

**Problem.** Two requests for overlapping time on the same charger can both pass an "is it free?" check and both insert (check-then-act race). MySQL has no exclusion constraint for time ranges, so a unique index cannot prevent overlaps.

**Chosen strategy: pessimistic row lock on the charger (a per-charger mutex in the database).**

```sql
-- inside one transaction, READ COMMITTED
SELECT id FROM users    WHERE id = :driverId  FOR UPDATE;   -- serialises one driver's requests (limits)
SELECT id, status, published, version, ...
       FROM chargers WHERE id = :chargerId FOR UPDATE;      -- serialises bookings for this charger

SELECT COUNT(*) FROM bookings
 WHERE charger_id = :chargerId
   AND start_at < :newEnd AND end_at > :newStart              -- BR-AVL-04 overlap test
   AND ( status IN ('CONFIRMED','IN_PROGRESS','DISPUTED')
         OR (status = 'PENDING_PAYMENT' AND EXISTS (SELECT 1 FROM booking_holds h
              WHERE h.booking_id = bookings.id AND h.released_at IS NULL AND h.expires_at > :now)) );

-- if 0: INSERT INTO bookings (...) VALUES (...);
COMMIT;
```

Why it is correct: every code path that can create or extend occupation of a charger's time (create booking, confirm a late payment for an expired booking, create an availability block) first takes `FOR UPDATE` on the same `chargers` row. InnoDB grants that lock to one transaction at a time, so the overlap check and the insert happen atomically per charger. The second concurrent request waits, then sees the first booking (committed, visible under `READ COMMITTED`) and receives `409 SLOT_UNAVAILABLE`. Requests for **different chargers do not block each other**.

**Design details**

| Concern | Decision |
|---|---|
| Expired holds | The overlap query treats a `PENDING_PAYMENT` booking as blocking **only while its `booking_holds` row is unreleased and `expires_at > now`**. Correctness therefore never depends on the expiry job running on time; the job only tidies status to `EXPIRED`. |
| Lock order (deadlock prevention) | Always `users` (driver) → `chargers` → `bookings`. Paths that start from a booking (payment confirmation, cancellation) read the booking's `charger_id` without a lock first, then lock in the standard order. |
| Lock duration | Only DB work inside the lock: no provider, SMTP or geocoding calls. Target < 50 ms. `innodb_lock_wait_timeout` is 10 s for every pooled connection (Hikari `connection-init-sql`). |
| Deadlock / lock-timeout safety net | MySQL deadlock (`1213`) or lock timeout (`1205`) → the transaction is retried once (`BookingTransactions`); if it fails again the common error handling answers as for any lock failure. |
| Duplicate submissions | `Idempotency-Key` header (UUID generated by the client per "Book and pay" click). `UNIQUE(driver_id, idempotency_key)`; a repeat returns the existing booking with `200` (E35); the same key with another charger, vehicle or time gives `422 IDEMPOTENCY_KEY_REUSED`. |
| Blocks vs bookings | Creating an availability block locks the charger row and rejects overlap with `CONFIRMED/IN_PROGRESS/unexpired PENDING_PAYMENT` bookings → `BLOCK_OVERLAPS_BOOKING` (BR-AVL-05). |
| Late payment for expired hold | Confirmation locks the charger row, re-runs the overlap query excluding this booking, confirms if free, otherwise starts an automatic full refund (BR-PAY-07). |
| Status changes | All transitions go through `BookingLifecycle`, which checks the allowed-transition table (BR-BOOK-10) and writes `booking_status_history`. Jobs and user actions use conditional updates / the `version` column so a job and a user cannot both transition the same booking. |

**Alternatives considered and rejected**

| Alternative | Why rejected |
|---|---|
| Unique index on (charger, slot start) with one row per 30-min slot | Works, but multiplies rows (up to 24 per booking), complicates variable durations and cancellations. Kept as a fallback only if lock contention is ever measured as a problem. |
| `SERIALIZABLE` isolation | Locks far more than needed (gap locks on range scans), higher deadlock rate, and still needs retry logic. |
| Optimistic locking (version on charger) only | Correct but forces retries on every concurrent booking of popular chargers and on unrelated charger edits. |
| Java `synchronized` / in-memory locks | Breaks as soon as there are two instances or a second JVM; not transactional with the DB. |
| MySQL `GET_LOCK()` named locks | Session-scoped (not transaction-scoped); easy to leak with connection pooling. |
| Redis/distributed lock | Adds infrastructure for no MVP benefit. |

**Verification (NFR-11): done** in `BookingConcurrencyIT` (31 tests against MySQL 8.4). Removing the charger lock makes 18 of them fail; removing the driver lock makes the pending-limit and same-key tests fail. Original requirement: an integration test against real MySQL (Testcontainers, §16) fires ≥ 10 parallel `create` calls for overlapping slots on one charger and asserts exactly one booking exists and the others got `SLOT_UNAVAILABLE`; a second test checks back-to-back bookings both succeed; a third checks concurrent requests on different chargers all succeed.

### 7.4 Booking state machine

```mermaid
stateDiagram-v2
    [*] --> PENDING_PAYMENT: create (slot held)
    PENDING_PAYMENT --> CONFIRMED: verified payment
    PENDING_PAYMENT --> EXPIRED: hold elapsed (job)
    PENDING_PAYMENT --> CANCELLED: driver / admin
    CONFIRMED --> IN_PROGRESS: check-in
    CONFIRMED --> COMPLETED: no check-in by end (job)
    CONFIRMED --> CANCELLED: driver / host / admin
    IN_PROGRESS --> COMPLETED: complete / auto-complete (job)
    IN_PROGRESS --> DISPUTED
    COMPLETED --> DISPUTED
    DISPUTED --> COMPLETED: no refund
    DISPUTED --> REFUND_PENDING: refund decided
    CANCELLED --> REFUND_PENDING: money to return
    EXPIRED --> CONFIRMED: late payment, slot still free
    EXPIRED --> REFUND_PENDING: late payment, slot taken
    REFUND_PENDING --> REFUNDED: provider confirmed the refund
    REFUNDED --> [*]
```

**Implementation status (Prompt 14).** The table lives in `BookingStatus.next()`; `BookingLifecycle` is the only class that changes a status and it writes `booking_status_history` in the same transaction. `cancelled_by_role` says who cancelled (formerly part of the status), and a no-show is a `COMPLETED` booking without `checked_in_at` (formerly `NO_SHOW`). Working today: create, confirm, expire, driver and host cancellation, refunds. Defined but **without an endpoint or job yet**: `IN_PROGRESS`, `COMPLETED`, `DISPUTED` and admin cancellation.

### 7.5 Slot calculation (read side)

`GET /chargers/{id}/availability?from=YYYY-MM-DD&days=` (implemented; dates in charger time zone): `ChargerAvailability.slots` expands weekly windows for that local date into UTC instants with `java.time.ZoneId` rules (DST-safe), subtracts blocks and active bookings, applies lead time and horizon, and returns 30-minute start times with the maximum bookable duration for each. No locks; results are advisory (E33).

---

## 8. Payment architecture

### 8.1 Provider choice

**Decision: Razorpay** (resolves Q2). The launch market is India with INR, and Indian users expect UPI, which Razorpay supports natively alongside cards, with a hosted checkout and HMAC-SHA256-signed webhooks. The design stays provider-neutral behind one interface, so Stripe could be added later as one adapter class if the platform expands outside India.

### 8.2 Components

| Component | Responsibility |
|---|---|
| `PaymentGateway` (interface, `payment` module) | `createOrder(bookingRef, amount, currency)`, `verifyClientPayment(payload)`, `fetchPayment(providerRef)`, `refund(paymentRef, amount, idempotencyKey)`, `verifyWebhook(rawBody, signatureHeader)`, `parseEvent(...)` |
| `RazorpayGateway` | The only class that knows the provider's API and signature scheme. Uses the JDK `HttpClient` + HMAC-SHA256 (no provider SDK needed, keeping dependencies minimal; an SDK may be used if it simplifies refunds, decided in the payment phase). |
| `FakePaymentGateway` | Enabled only with `PAYMENT_PROVIDER=fake` in `dev`/`test` profiles; simulates success/failure with signed payloads so the full flow can run locally and in tests. Refused at startup in `prod`. |
| `PaymentService` | Records `payment_transactions` (ledger), checks amount/currency equality (BR-PAY-05), calls `PaymentEventHandler.onPaymentSucceeded(...)` implemented by `booking`. |
| `WebhookController` `/api/v1/webhooks/{provider}` | Reads the **raw body**, verifies signature, stores `webhook_events` (unique event id) and processes in the same transaction; returns 2xx for duplicates. |
| `RefundService` | Calculates refund per snapshotted policy (BR-REF-01), enforces refund cap (BR-REF-02), creates `REFUND` transaction `PENDING` with idempotency key, calls provider after commit, updates status only from verified responses/webhooks. |

**Built in Prompt 14 (boundary only):** `PaymentGateway`, `FakePaymentGateway`, `DisabledPaymentGateway` (`PAYMENT_PROVIDER=none`), `PaymentLedger` with the `payments` and `refunds` tables, and the booking side (`BookingPayments`, `BookingRefunds`).

**Built in Prompt 20:** `RazorpayGateway` (JDK `HttpClient`, no SDK), `PaymentWebhooks` + `PaymentWebhookController`, `LedgerJournal`, `PaymentReconciliation`, `HostEarnings`, `HostPayouts`. Names that differ from the table above: `PaymentService` is `PaymentLedger` + `BookingPayments`, `RefundService` is `BookingRefunds`, `webhook_events` is `payment_webhook_events`.

- **One way to confirm:** checkout signature plus server-side fetch, signed webhook, and reconciliation fetch all end in `BookingPayments.apply`. Nothing else confirms a booking.
- **Ledger (double entry, append-only):** accounts `PROVIDER_CLEARING` (money at the provider), `HOST_PAYABLE` (owed to a host), `PLATFORM_COMMISSION`, `DRIVER_REFUNDABLE` (captured money that must go back), `PLATFORM_BANK` (paid out by the platform). A payment, a refund and a payout are each booked once, in the transaction that records them. Corrections are new transactions. Append-only is a code rule, not a database trigger.
- **Not in the ledger yet:** provider fees and the provider's settlements to the platform's bank.
- **Dependencies:** `earnings` uses `payment` (`LedgerJournal`), `payment` does not know `earnings`.

### 8.3 Confirmation rules

```mermaid
flowchart TD
    A["Client callback POST /payment/verify<br/>or signed webhook"] --> B{"Signature valid?"}
    B -- no --> X["400 / 401, log, no state change"]
    B -- yes --> C{"Event already processed?<br/>(webhook_events / provider_ref unique)"}
    C -- yes --> OK["200, no-op"]
    C -- no --> D{"Amount and currency =<br/>booking total?"}
    D -- no --> F["Transaction FLAGGED,<br/>booking not confirmed,<br/>admin alerted (E05)"]
    D -- yes --> E{"Booking status"}
    E -- PENDING_PAYMENT --> G["Lock charger + booking,<br/>CONFIRMED, ledger PAYMENT SUCCEEDED,<br/>earning entry PENDING,<br/>outbox emails — one transaction"]
    E -- EXPIRED --> H{"Slot still free?<br/>(under charger lock)"}
    H -- yes --> G
    H -- no --> R["Ledger PAYMENT SUCCEEDED +<br/>automatic full refund (BR-PAY-07)"]
    E -- CANCELLED --> R
    E -- "CONFIRMED or later" --> OK
```

- A browser redirect or query parameter **never** confirms a booking (FR-PAY-03). The client verify endpoint re-checks the signature server-side and, for robustness, fetches the payment status from the provider API.
- Out-of-order events never move a booking backwards: the handler only applies transitions allowed by the state machine.
- **Earnings** are created only in the same transaction as a verified `PAYMENT SUCCEEDED` ledger row, and adjusted only with verified `REFUND SUCCEEDED` rows (BR-EARN-02).
- **Reconciliation job** (§13): every 15 min, for bookings `PENDING_PAYMENT` with a provider order older than 5 min, fetch status from the provider; this covers lost webhooks.
- Card/UPI data never reaches EVShare (FR-PAY-01). Webhook secret and API keys come from env.

---

## 9. Image storage architecture

| Concern | Design |
|---|---|
| Storage | Local directory `STORAGE_DIR` (absolute or relative path from env), accessed only via `java.nio.file.Path`/`Files` (cross-platform). Outside any web root; never served by Nginx directly. |
| Abstraction | `FileStorage` interface (`save`, `open`, `delete`) with one implementation `LocalFileStorage`. Justified because production may later move to S3-compatible storage (needed for multiple instances) without touching the `charger` module. |
| Upload | `POST /api/v1/host/chargers/{id}/photos` multipart, max 5 MB (Spring multipart limit + Nginx `client_max_body_size`), max 8 per charger (FR-CHG-05). |
| Validation | Content sniffed by decoding the image (magic bytes + successful decode), not by extension or `Content-Type`. Reject images over 40 megapixels (decompression-bomb guard). |
| Processing | Decode with `javax.imageio` (JPEG, PNG built-in; WebP via the TwelveMonkeys `imageio-webp` reader plugin), resize to max 1600 px long edge and a 400 px thumbnail, **re-encode as JPEG**. Re-encoding drops all EXIF/GPS metadata (BR-PRIV-05). Original upload is discarded. |
| Naming | `chargers/{chargerId}/{uuid}.jpg` and `{uuid}_thumb.jpg`; DB row `charger_photos(storage_key, sort_order)`. User file names are never used in paths (path traversal prevention). |
| Serving | `GET /api/v1/public/photos/{photoId}?size=thumb|full` streams the file with `Cache-Control: public, max-age=86400` and an ETag. Photos of non-discoverable chargers are served only to the owner Host and Admins. |
| Deletion | Deleting a photo deletes the row in the transaction and the file **after commit**; a weekly orphan-cleanup job removes files without rows. |
| Backup | `STORAGE_DIR` is included in the production backup (§15). |

---

## 10. Notification architecture

**Transactional outbox in MySQL** – no message broker.

```mermaid
sequenceDiagram
    autonumber
    participant S as Business service<br/>(e.g. BookingService)
    participant DB as MySQL
    participant J as NotificationSenderJob
    participant M as SMTP

    S->>DB: BEGIN, update booking, INSERT notifications (PENDING), COMMIT
    Note over S,DB: email is queued atomically with the business change
    loop every 30 s
        J->>DB: SELECT ... WHERE status=PENDING AND next_attempt_at<=now<br/>ORDER BY id LIMIT 50 FOR UPDATE SKIP LOCKED
        J->>J: render Thymeleaf template (HTML + text)
        J->>M: send
        alt success
            J->>DB: status=SENT, sent_at
        else failure
            J->>DB: attempts+1, next_attempt_at = backoff (1, 5, 15, 60 min), FAILED after 6
        end
    end
```

| Concern | Design |
|---|---|
| Atomicity | `NotificationService.enqueue(...)` is called inside the business transaction. If the business change rolls back, no email is sent; if SMTP is down, the business change still succeeds (FR-NOTIF-01). |
| Templates | Thymeleaf templates in `templates/email/` (HTML with automatic escaping of user content + plain-text part). One template per event listed in FR-NOTIF-01. |
| Privacy | The payload stores only ids and the minimum display data; the exact address is resolved at render time and only for templates allowed by BR-PRIV-01 (Driver booking confirmation). Logs record notification id and template, never content (BR-PRIV-06). |
| In-app notifications (FR-NOTIF-02, "Should") | The same `notifications` table with `channel = IN_APP`, read via `GET /api/v1/notifications`, `read_at` column. |
| Development | `MAIL_ENABLED=false` (default in dev) uses a logging sender that writes "email queued to <masked recipient>, template X" and stores the rendered body for viewing; optionally point SMTP at any local mail catcher. |
| Future channels | SMS/push are out of MVP; a new channel is a new sender for the same outbox. |

---

## 11. Map and geolocation architecture

| Concern | Design |
|---|---|
| Map rendering | **Leaflet** (open-source, ~40 KB gzipped, no API key) wrapped in one `<MapView>` component, lazy-loaded. |
| Tiles | URL template and attribution from env (`VITE_MAP_TILE_URL`, `VITE_MAP_ATTRIBUTION`). Development uses the public OpenStreetMap tile server (acceptable for low-volume development under the OSM tile usage policy). **Production must use a tile provider whose terms allow commercial traffic** (e.g. a paid OSM-based tile service or self-hosted tiles); changing provider is a configuration change only. |
| Geocoding | Called **only by the backend** through `GeocodingClient` in the `geo` module, against a Nominatim-compatible HTTP API configured by `GEOCODING_BASE_URL` / `GEOCODING_API_KEY`. Used for (a) Driver place search `GET /api/v1/public/geo/search?q=` and (b) Host address → coordinates suggestion and reverse geocoding for locality. The backend adds rate limiting (1 req/s/user, per provider terms), a small bounded in-memory cache (plain `LinkedHashMap`, no cache library), the required `User-Agent`, and hides the API key. |
| Browser geolocation | `navigator.geolocation` used only after user action ("Use my location"); denied → manual search (E28). Coordinates are sent to the backend only as search parameters, never stored. |
| Host pin confirmation | Host places or drags the pin on the map (FR-CHG-03); the backend validates ranges and stores exact `lat/lng`. |
| Time zone of a charger | Derived from coordinates by the geocoding response where available, otherwise defaulted from `DEFAULT_TIME_ZONE` (e.g. `Asia/Kolkata`) and editable by Admin (FR-AVL-03). No extra time-zone service. |
| Location privacy | On creation (and on material location change) the backend generates a random bearing and distance of 200–500 m once and stores `public_lat/public_lng` (BR-PRIV-02). Public APIs expose only public coordinates and locality; the map shows a circle, not a pin. |
| Spatial search | Implemented in `ChargerDiscoveryService`: bounding box on the indexed `public_latitude`/`public_longitude` (`ix_chargers_discovery`), then MySQL `ST_Distance_Sphere` for the radius, the returned distance and sorting; limit/offset paging (FR-SRCH-01..04, 07). A `POINT SRID 4326` column with a spatial index is the upgrade if data grows by orders of magnitude. |
| Availability filter | Applied in Java (`AvailabilityService.filterBookable`, same rules as §7.5) to every listing that passed the SQL filters, before paging, so totals and pages are correct. Listings without a window on that weekday are dropped in SQL first. |

---

## 12. Frontend–backend communication

| Aspect | Convention |
|---|---|
| Protocol | HTTPS, REST, JSON (`application/json; charset=utf-8`); multipart only for photo upload. |
| Base path | `/api/v1` on the same origin as the SPA (Nginx in prod, Vite proxy in dev). |
| Auth | `Authorization: Bearer <accessToken>`; refresh cookie only on `/api/v1/auth/*`. |
| Client | `api/client.ts`: adds auth header and `X-Request-Id`, transparently refreshes once on `401`, parses the standard error body into `ApiError`, generates `Idempotency-Key` for create-booking/payment calls. |
| Contract | Springdoc OpenAPI generates `/api/v1/openapi.json` (enabled in dev, disabled or admin-protected in prod) (NFR-25). TypeScript DTO types are written by hand in each feature `api.ts` and kept in step with the OpenAPI document; code generation can be added later if drift becomes a problem. |
| Real-time | None in MVP. The booking page polls `GET /bookings/{ref}` every 3 s (max 2 min) after checkout until `CONFIRMED`; no WebSockets. |
| Full details | [api-conventions.md](api-conventions.md): versioning, URL design, pagination, money/time formats, error format, status codes, idempotency, rate limits. |

---

## 13. Scheduled jobs

Spring `@Scheduled` in the backend process (no external scheduler). Every job is idempotent and uses conditional updates (`UPDATE … WHERE status = 'X' AND …`) so a restart or double run is harmless (NFR-15, E32).

| Job | Interval | Action | Rule |
|---|---|---|---|
| `BookingJobs.expireHolds` (**implemented**) | 30 s | `PENDING_PAYMENT` whose unreleased hold has `expires_at <= now` → `EXPIRED` (hold released with reason `EXPIRED`) | FR-BOOK-04 |
| `BookingJobs.retryUnsentRefunds` (**implemented**) | 1 min | Refunds recorded but not yet sent are sent again with the same idempotency key | BR-REF-03 |
| `BookingJobs.completeEnded` (**implemented**) | 5 min | `CONFIRMED` with `end_at <= now` → `COMPLETED` (there is no check-in yet); the hold period of the earnings starts | FR-SESS-05 |
| `AutoCompleteJob` | 5 min | `IN_PROGRESS` with `end_at + 60 min <= now` → `COMPLETED` | FR-SESS-04 |
| `HostEarnings` release job (**implemented**) | 1 h | `PENDING` entries past hold period with no open issue → `AVAILABLE` | BR-EARN-03 |
| `PaymentReconciliation` (**implemented**) | 15 min | Ask the provider about unpaid orders and unfinished refunds, compare captured and refunded amounts, check that payments, refunds, earnings, payouts and ledger agree; differences become `reconciliation_issues` for an admin | §8.3 |
| `NotificationSenderJob` | 30 s | Send outbox emails | §10 |
| `TokenCleanupJob` | daily | Delete expired refresh / verification / reset tokens | – |
| `OrphanFileCleanupJob` | weekly | Delete photo files without DB rows | §9 |

Single instance in the MVP, so no distributed job lock. If a second instance is ever added, add ShedLock (JDBC provider) – recorded as a known scaling step, not built now.

---

## 14. Environment configuration

### 14.1 Mechanism

- **Backend:** `application.yml` contains only non-secret defaults and `${ENV_VAR:default}` placeholders. Values come from real environment variables; for local convenience the backend also imports a `.env` file at the repository root via `spring.config.import=optional:file:../.env[.properties]` (built-in Spring Boot feature, no library; works on all OSes). Profile selected by `SPRING_PROFILES_ACTIVE` (`dev`, `test`, `prod`).
- **Frontend:** Vite's built-in `.env` loading, pointed at the same repository-root `.env` (`envDir`). Only variables prefixed `VITE_` reach the browser and they are **public by definition** – never secrets.
- **Production:** variables in a root-owned `/etc/evshare/evshare.env` read by the systemd unit (`EnvironmentFile=`), outside the repo.
- `.env` and `.env.*` are git-ignored; `.env.example` (placeholders only) is committed with the first code (NFR-05).
- The backend **fails fast at startup** in `prod` if a required secret is missing or a dev-only value (e.g. `PAYMENT_PROVIDER=fake`) is set.

### 14.2 Variables (planned `.env.example` content)

| Variable | Used by | Example / default (dev) | Secret |
|---|---|---|---|
| `SPRING_PROFILES_ACTIVE` | backend | `dev` | no |
| `SERVER_PORT` | backend | `8080` | no |
| `APP_BASE_URL` | backend (links in emails, allowed `Origin`) | `http://localhost:5173` | no |
| `DB_URL` | backend | `jdbc:mysql://localhost:3306/evshare?connectionTimeZone=UTC` | no |
| `DB_USERNAME` / `DB_PASSWORD` | backend | `evshare` / – | password yes |
| `JWT_SECRET` | backend | base64, ≥ 32 bytes | yes |
| `ACCESS_TOKEN_TTL_MINUTES` / `REFRESH_TOKEN_TTL_DAYS` | backend | `15` / `14` | no |
| `DATA_ENCRYPTION_KEY` | backend (AES-256-GCM for payout account numbers and verification documents, NFR-08; implemented in Prompt 10, replaces the planned `PAYOUT_ENCRYPTION_KEY`) | base64, 32 bytes | yes |
| `HOST_AGREEMENT_VERSION` | backend | `2026-12-01` | no |
| `PLATFORM_CURRENCY` | backend | `INR` | no |
| `DEFAULT_TIME_ZONE` | backend | `Asia/Kolkata` | no |
| `PAYMENT_PROVIDER` | backend | `fake` (dev default), `none` (default elsewhere), `razorpay` | no |
| `PAYMENT_KEY_ID` / `PAYMENT_KEY_SECRET` | backend, required with `razorpay`; `rzp_live_` only in prod | – | secret yes |
| `PAYMENT_WEBHOOK_SECRET` | backend, required with `razorpay`, ≥ 16 characters | – | yes |
| `MAIL_ENABLED` | backend | `false` | no |
| `SMTP_HOST` / `SMTP_PORT` / `SMTP_USERNAME` / `SMTP_PASSWORD` / `MAIL_FROM` | backend | – | password yes |
| `STORAGE_DIR` | backend | `./data/uploads` | no |
| `GEOCODING_BASE_URL` / `GEOCODING_API_KEY` / `GEOCODING_USER_AGENT` | backend | Nominatim-compatible URL | key yes |
| `ADMIN_BOOTSTRAP_EMAIL` | backend (creates first Admin once if none exists, BR-ACC-09) | – | no |
| `VITE_API_BASE_URL` | frontend | `/api/v1` | no (public) |
| `VITE_MAP_TILE_URL` / `VITE_MAP_ATTRIBUTION` | frontend | OSM tile URL / "© OpenStreetMap contributors" | no (public) |

Business-tunable values (commission %, refund thresholds, hold minutes, radius limits) are **not** environment variables: they live in `platform_settings` and are edited by Admins (FR-ADM-08).

---

## 15. Development and production environments

### 15.1 Environments

| | Development | Test (automated) | Production |
|---|---|---|---|
| OS | Windows, macOS or Linux | Same as dev / CI | Ubuntu LTS server |
| Frontend | Vite dev server `:5173`, proxy `/api` → `:8080` | Vitest + jsdom | Static `dist/` served by Nginx |
| Backend | `mvnw spring-boot:run` (Maven Wrapper; `mvnw.cmd` on Windows), profile `dev` | `mvnw verify`, profile `test` | `java -jar evshare.jar`, profile `prod`, systemd service, bound to `127.0.0.1:8080` |
| Database | Local MySQL 8 install **or** optional Docker Compose file with MySQL only | MySQL 8 in Testcontainers | MySQL 8 on the same host (MVP) or a managed MySQL |
| Payments | `fake` gateway, or Razorpay **test mode** keys | `fake` gateway | Provider live keys |
| Email | Logging sender (`MAIL_ENABLED=false`) | Logging sender | SMTP provider |
| Maps | Public OSM tiles, public Nominatim (low volume) | Geocoding stubbed | Commercial OSM-based tile + Nominatim-compatible geocoding service (e.g. LocationIQ) |
| Files | `./data/uploads` | Temp directory | `/var/lib/evshare/uploads` |
| TLS | none (localhost) | – | Nginx + Let's Encrypt, HSTS (NFR-02) |

The optional `compose.yaml` (MySQL only) is a convenience; the application itself never requires Docker. Integration tests require Docker for Testcontainers (all three OSes supported by Docker Desktop / Docker Engine).

### 15.2 Production topology (MVP)

```mermaid
flowchart LR
    U["Users"] -- "HTTPS 443" --> N
    P["Payment provider"] -- "HTTPS webhooks" --> N
    subgraph VM["Ubuntu VM (2 vCPU / 4 GB)"]
        N["Nginx<br/>TLS (Let's Encrypt), HSTS,<br/>gzip, rate limits,<br/>/ → frontend dist<br/>/api/ → 127.0.0.1:8080"]
        S["systemd: evshare.service<br/>java -jar evshare.jar<br/>EnvironmentFile=/etc/evshare/evshare.env"]
        D[("MySQL 8<br/>localhost only")]
        F[["/var/lib/evshare/uploads"]]
        BK["cron: nightly mysqldump +<br/>uploads archive, 14-day retention<br/>(NFR-16), copied off-host"]
    end
    N --> S
    S --> D
    S --> F
    BK --> D
    BK --> F
```

- Deployment scripts live in `scripts/deploy/` (Ubuntu only, isolated from application code): build artifacts, upload JAR + `dist/`, run Flyway on startup, restart service, health check `GET /api/v1/health` (Spring Boot Actuator `health` only, other actuator endpoints not exposed).
- Logs: JSON lines to stdout (journald), request id included, no secrets or personal data (NFR-22).
- Firewall: only 22 (restricted), 80 (redirect) and 443 open; MySQL and 8080 bound to localhost.

---

## 16. Testing architecture

| Level | Tools | Scope |
|---|---|---|
| Backend unit | JUnit 5, Mockito, AssertJ (all via `spring-boot-starter-test`) | Pricing, refunds, commission, state machine, slot expansion incl. DST, validation |
| Backend web slice | `@WebMvcTest` + Spring Security test | Request validation, error format, URL-level security per role |
| Backend integration | `@SpringBootTest` + **Testcontainers MySQL** + Flyway | Repositories, transactions, booking concurrency (NFR-11), webhook idempotency, privacy contract tests (E29). Real MySQL is required because H2 does not reproduce InnoDB locking. |
| Frontend unit/component | Vitest + React Testing Library + jsdom; `fetch` mocked in tests | Forms, guards, error display, money/time formatting |
| End-to-end | Manual test matrix for MVP (NFR-17); Playwright may be added later if needed | Critical journeys |

---

## 17. Technology and dependency list

Exact versions are pinned when each project is scaffolded (latest stable at that time); the lines below are the intended majors as of December 2026.

**Backend (Maven)**

| Dependency | Purpose |
|---|---|
| Java 21 (LTS) | Runtime |
| Spring Boot 4.1.x parent | Dependency management |
| `spring-boot-starter-web` | REST API |
| `spring-boot-starter-validation` | Bean Validation |
| `spring-boot-starter-security`, `spring-boot-starter-oauth2-resource-server` | Auth, JWT encode/decode (Nimbus) |
| `spring-boot-starter-data-jpa` (Hibernate) | Persistence |
| `mysql-connector-j` | JDBC driver |
| `flyway-core`, `flyway-mysql` | Migrations |
| `spring-boot-starter-mail`, `spring-boot-starter-thymeleaf` | Email sending and templates |
| `spring-boot-starter-actuator` | Health endpoint only |
| `springdoc-openapi-starter-webmvc-ui` | OpenAPI document (NFR-25) |
| `com.twelvemonkeys.imageio:imageio-webp` | WebP decoding for uploads |
| Test: `spring-boot-starter-test`, `spring-security-test`, `testcontainers` (`mysql`, `junit-jupiter`) | Tests |

Not used: Lombok, MapStruct, Redis, Kafka/RabbitMQ, Elasticsearch, provider SDKs (unless the payment phase justifies one), Spring Cloud.

**Frontend (npm, exact versions in `package-lock.json`)**

| Dependency | Purpose |
|---|---|
| `react`, `react-dom` (19.x) | UI |
| `react-router` | Routing |
| `leaflet` | Map |
| Dev: `vite` (8.x), `@vitejs/plugin-react`, `typescript`, `vitest`, `@testing-library/react`, `@testing-library/user-event`, `@testing-library/jest-dom`, `jsdom`, `eslint` + `typescript-eslint` | Build, types, tests, lint |

Not used: UI component frameworks, CSS frameworks, Redux, React Query, Axios, moment/date-fns, react-leaflet.

---

## 18. Architecture decisions and open items

| # | Decision | Status |
|---|---|---|
| AD-01 | Modular monolith, package-by-module, package-private repositories | Decided |
| AD-02 | MySQL as the only stateful infrastructure (outbox, idempotency, locks) | Decided |
| AD-03 | JWT access token (15 min, memory) + rotating HttpOnly refresh cookie; per-request user lookup | Decided |
| AD-04 | Booking overlap prevention by `SELECT … FOR UPDATE` on the charger row, `READ COMMITTED`, hold expiry evaluated in the query | Decided |
| AD-05 | Flyway migrations, Hibernate `validate` | Decided |
| AD-06 | Local file storage behind `FileStorage`, images re-encoded to JPEG | Decided |
| AD-07 | Leaflet + configurable OSM-compatible tiles; backend-proxied Nominatim-compatible geocoding | Decided (resolves Q5). Production: a commercial OSM-based tile and Nominatim-compatible geocoding service (e.g. LocationIQ), configured by env, so the vendor can change without code changes |
| AD-08 | Razorpay as payment provider, behind `PaymentGateway` | Decided (resolves Q2) |
| AD-09 | Launch market India; single platform currency INR from config | Decided (resolves Q1) |
| AD-10 | Taxes out of MVP; all amounts tax-inclusive | Decided for MVP (Q4); GST treatment to be reviewed with an accountant before public launch |

Phase 0 business defaults are **final** for the MVP (the user delegated these decisions, 2026-12-06): instant booking, 12% commission deducted from the Host share, Driver refunds 100/50/0% at ≥24 h/≥2 h/<2 h, manual Admin payouts, 30-minute slots, 10-minute payment hold. Commission and refund values remain Admin-editable platform settings.
