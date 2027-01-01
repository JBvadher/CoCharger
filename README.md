# EVShare

Peer-to-peer EV charger sharing and booking marketplace: EV Drivers find and book Hosts' chargers; Admins manage the platform.

**Status:** Backend foundation, authentication/authorization and user and profile management (accounts, profile, mobile number, photo reference, addresses, roles, host capability) and EV vehicle management (vehicles, default vehicle, connector types and compatibility), host onboarding (verification, admin review API) and charger listing management (draft → review → published listings, photos, pricing, admin moderation API) and charger availability management (weekly schedule, custom intervals, booking rules, blocked dates, holidays, temporary closure, time zone per listing, interval validation) and public charger discovery (search, details, bookable times) and the booking engine (price quote, 10-minute hold, booking, cancellation with refund policy, history, host view, expiry) are implemented in the backend. Payments: a Razorpay adapter with verified checkout signatures and webhooks, refunds, a double-entry ledger, platform commission, host earnings, manual payouts and reconciliation (backend APIs); a simulated provider is the development default. **The Razorpay adapter is tested against a local stand-in, not yet against the real sandbox, and the web page cannot open Razorpay Checkout yet.** The frontend has the public website (landing, find chargers, become a host, how it works, about, contact, FAQ) with live charger search (list, map, filters, charger preview), and registration, login, profile, address and password pages connected to the APIs. Hosts can verify themselves, create and edit charger listings (photos, price, opening hours), submit them for approval and manage them. Drivers have vehicle, booking and cancellation pages. There are no earnings, payout or admin pages yet; host and listing reviews are done through the admin API. See [PROJECT_STATUS.md](PROJECT_STATUS.md).

## Repository layout

| Folder | Content |
|---|---|
| `frontend/` | React 19 + TypeScript + Vite 8 single-page app |
| `backend/` | Java 21 + Spring Boot 4.1 API (Maven Wrapper) |
| `database/` | Optional local MySQL (Docker Compose) and manual setup SQL. Schema migrations live in `backend/src/main/resources/db/migration` |
| `scripts/` | Cross-platform helper scripts |
| `docs/` | Requirements, business rules, user journeys, architecture, API conventions, database design |

## Prerequisites

Works the same on Windows, macOS and Linux.

| Tool | Version | Notes |
|---|---|---|
| JDK | 21 (LTS) | e.g. Eclipse Temurin 21. `java -version` must print 21 or newer. Maven itself is **not** needed: the Maven Wrapper downloads Maven 3.9.16. |
| Node.js | 22.12 or newer (includes npm) | Required by Vite 8 |
| MySQL | 8.0 or newer | Local install, **or** Docker Desktop / Docker Engine to run `database/compose.yaml` |
| Git | any recent | |
| Docker | optional | Only for the Docker MySQL option and for backend integration tests (Testcontainers) |

Check your machine from the repository root:

```
node scripts/check-prerequisites.mjs
```

## Environment configuration

1. Copy `.env.example` (repository root) to `.env` in the same folder.
2. Set `DB_PASSWORD` (and `MYSQL_ROOT_PASSWORD` if you use Docker). Other defaults work for local development.

Backend settings you may want to change (all optional in development; full list with comments in `.env.example`):

| Variable | Default | Purpose |
|---|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | local `evshare` database | MySQL connection (required in `prod`, no defaults) |
| `DB_POOL_MAX_SIZE`, `DB_POOL_MIN_IDLE`, `DB_CONNECTION_TIMEOUT_MS` | 10, 2, 10000 | Connection pool |
| `CORS_ALLOWED_ORIGINS` | empty | Comma-separated exact origins allowed to call the API from another origin. Leave empty when the SPA is served from the same origin (normal case). Wildcards are rejected at startup. |
| `OPENAPI_ENABLED` | `true` in dev, `false` in prod | Serves `/api/v1/openapi.json` and Swagger UI at `/api/v1/docs` |
| `LOG_LEVEL_ROOT`, `LOG_LEVEL_APP` | INFO, DEBUG in dev / INFO in prod | Log levels (`LOG_LEVEL_APP` = `com.evshare`) |
| `LOG_FORMAT` | `logstash` in prod | JSON log format in prod (`logstash`, `ecs` or `gelf`); dev logs are plain text |
| `JWT_SECRET` | empty in dev (random key per run) | Base64 key of at least 32 random bytes for signing access tokens. **Required in prod.** Generate one with `node -e "console.log(require('crypto').randomBytes(32).toString('base64'))"` |
| `ACCESS_TOKEN_TTL_MINUTES`, `REFRESH_TOKEN_TTL_DAYS` | 15, 14 | Access token and refresh cookie lifetimes |
| `AUTH_COOKIE_SECURE` | `false` in dev, always `true` in prod | `Secure` flag of the refresh cookie (dev runs on plain HTTP) |
| `AUTH_LOG_TOKEN_LINKS` | `true` in dev, never in prod | Writes email verification / password reset links to the log while email sending is not built |
| `AUTH_RATE_LIMIT_PER_MINUTE` | 10 | Requests per client IP per minute on login, register, verification and reset endpoints |
| `ADMIN_BOOTSTRAP_EMAIL` | empty | At startup, if no admin exists, grants ADMIN to the registered account with this email |
| `DATA_ENCRYPTION_KEY` | empty in dev (random key per run) | Base64 key of exactly 32 random bytes (AES-256-GCM) for payout account numbers and host verification documents. **Required in prod; keep it safe and backed up: losing it makes that data unreadable.** Set it in dev too if you want uploaded documents to stay readable after a restart. Generate with the same `node -e` command as `JWT_SECRET` |
| `STORAGE_DIR` | `./data/uploads` (relative to the backend folder) | File storage (encrypted verification documents, charger listing photos). Use an absolute path in prod, outside any web root, and include it in backups |
| `PAYMENT_PROVIDER` | `fake` in dev, `none` elsewhere | `fake` = simulated payments (refused in prod), `none` = no bookings, `razorpay` = Razorpay |
| `PAYMENT_KEY_ID`, `PAYMENT_KEY_SECRET`, `PAYMENT_WEBHOOK_SECRET` | empty | Required with `razorpay`, see [Razorpay sandbox](#razorpay-sandbox). Secrets: only in `.env` or the server environment |
| `HOST_AGREEMENT_VERSION` | `2026-12-01` | Current Host Agreement version hosts must accept before submitting onboarding |
| `VITE_SUPPORT_EMAIL` | empty | Public support address on the Contact page (compiled into the frontend, so set it before `npm run build`). While empty the page says the inbox is not open yet |
| `VITE_MAP_TILE_URL`, `VITE_MAP_ATTRIBUTION` | public OpenStreetMap tiles and credit | Map background: any OpenStreetMap-compatible tile URL (`{z}/{x}/{y}`) and its credit line (HTML). The public OpenStreetMap server is for development and light use only; **use a tile provider whose terms allow your traffic in production**. Compiled into the frontend, so a key in the URL is public: restrict it to your domain |

The single root `.env` is read by both the backend (Spring Boot `spring.config.import`) and the frontend dev server (Vite). Real environment variables override it. `.env` is git-ignored; never commit it. `VITE_*` variables are compiled into browser code and must never hold secrets.

## Development setup and run

All commands run from the repository root unless stated otherwise. On Windows use `mvnw.cmd` where this guide says `./mvnw` (PowerShell: `.\mvnw.cmd`).

### 1. Start MySQL

Option A – Docker:

```
docker compose --env-file .env -f database/compose.yaml up -d
```

Option B – local MySQL: create the database and user once (edit the password in the file to match `DB_PASSWORD` first):

```
mysql -u root -p < database/create-database.sql
```

Tables are created by Flyway migrations when the backend starts (migrations `V1`–`V19`, see [docs/database-design.md](docs/database-design.md)). The `dev` profile also loads development seed data with temporary logins listed in [database/README.md](database/README.md#development-seed-data). Details: [database/README.md](database/README.md).

### 2. Start the backend (port 8080)

```
cd backend
./mvnw spring-boot:run
```

The `dev` profile is used by default. If MySQL is unreachable the backend stops at startup (Flyway needs the database). Check it:

| URL | Expected |
|---|---|
| http://localhost:8080/api/v1/health | `{"groups":["liveness","readiness"],"status":"UP"}` |
| http://localhost:8080/api/v1/health/liveness | `{"status":"UP"}` (process is alive) |
| http://localhost:8080/api/v1/health/readiness | `{"status":"UP"}`; `503 {"status":"DOWN"}` if MySQL is unreachable |
| http://localhost:8080/api/v1/docs | Swagger UI (dev only) |
| http://localhost:8080/api/v1/openapi.json | OpenAPI 3.1 document (dev only) |

Profiles: `dev` (default; dev seed data, API docs on, DEBUG logs for `com.evshare`), `test` (automated tests; no seed data), `prod` (no defaults for DB credentials, API docs off, JSON logs, trusts `X-Forwarded-*` from Nginx). Select one with the real environment variable `SPRING_PROFILES_ACTIVE`.

### 3. Start the frontend (port 5173)

In a second terminal:

```
cd frontend
npm ci
npm run dev
```

Open http://localhost:5173. The other public pages work without the backend. To check that the backend is reachable through the dev proxy, open http://localhost:5173/api/v1/health.

`/chargers` is the charger search and needs the backend: try “Bengaluru”, “Koregaon Park, Pune” or a PIN code with the dev seed data, or **Use my location** (browsers offer it only on `localhost` or HTTPS). The map background needs internet access to the tile server.

Pages: `/`, `/chargers`, `/become-a-host`, `/how-it-works`, `/about`, `/contact`, `/faq`, `/login`, `/register`; `/chargers/{id}` (details and booking); signed in: `/dashboard`, `/bookings`, `/bookings/{reference}`, `/vehicles`, `/account/profile`, `/account/addresses`, `/account/password`, `/host/onboarding` (become a host); hosts: `/host`, `/host/chargers`, `/host/chargers/new`, `/host/chargers/{id}`. Open the site at the address in `APP_BASE_URL` (default `http://localhost:5173`), otherwise login is refused with `ORIGIN_NOT_ALLOWED`. The dev server proxies `/api` to `DEV_BACKEND_URL` (default `http://localhost:8080`), so no CORS setup is needed.

## Authentication in development

- Dev seed logins (dev profile only): `admin@evshare.test` / `EvShareDev-Admin-2026!`, `driver1@evshare.test` / `EvShareDev-Driver-2026!`, `host1@evshare.test` / `EvShareDev-Host-2026!` (more in `database/README.md`). `host1` holds both DRIVER and HOST.
- Swagger UI (`/api/v1/docs`): call `POST /api/v1/auth/login`, copy `accessToken`, press **Authorize** and paste it.
- Profile APIs (`/api/v1/users`, `/api/v1/profile`, `/api/v1/addresses`) are listed in Swagger UI under Users, Profile and Addresses; `admin@evshare.test` can call the admin user search `GET /api/v1/users`.
- Vehicle APIs (`/api/v1/vehicles`) are listed under Vehicles; the connector type list `GET /api/v1/public/connector-types` (Reference data) needs no login. `driver1@evshare.test` and `driver2@evshare.test` have seeded vehicles.
- Charger listing and availability APIs (`/api/v1/host/chargers`, `/api/v1/host/chargers/{id}/availability`) are listed under Host: charger listings and Host: charger availability; log in as `host1@evshare.test`. Availability times are `HH:mm` in the listing's time zone (default `Asia/Kolkata`); interval checks accept `2026-12-10T10:00` (listing time) or ISO instants with `Z`/offset.
- Charger discovery is public, no sign-in needed: try `GET /api/v1/chargers/nearby?latitude=12.9716&longitude=77.5946&connectorType=TYPE_2&sort=price` or `GET /api/v1/chargers/{id}/availability` with the dev seed data. All filters are in project_details.md §5. Locations are approximate (within 500 m).
- Booking in the browser, as `driver1@evshare.test`: open a charger from `/chargers`, choose a day, start and length, **Reserve and go to payment**, then **Pay**. With the simulated provider **Complete the test payment** confirms the booking; no money moves.
- Booking through the API, as `driver1@evshare.test` (Bookings in Swagger UI): `POST /api/v1/bookings/quote`, then `POST /api/v1/bookings` with an `Idempotency-Key` header (8–40 letters, digits, `-`, `_`), then `POST /api/v1/bookings/{reference}/payment`. With the simulated provider (`PAYMENT_PROVIDER=fake`, the dev default) the answer's `checkout` contains `testPaymentId` and `testSignature`; send them with `orderId` to `POST /api/v1/bookings/{reference}/payment/verify` to confirm. No money moves. Unpaid bookings expire after 10 minutes.
- New registrations: the verification link is printed in the backend log (`[dev mail] Email verification for …`); post the part after `#token=` to `POST /api/v1/auth/verify-email` as `{"token": "…"}`. Password reset links work the same way.

## Razorpay sandbox

No real money moves with test keys. No card, UPI or contact data reaches or is stored by EVShare.

1. Create a Razorpay account and switch the Dashboard to **Test Mode**.
2. Create test API keys (Account & Settings > API Keys). The key id starts with `rzp_test_`. The key secret is shown once.
3. Make the local backend reachable over public HTTPS, because Razorpay does not call `localhost`. Use a tunnel to port 8080; Razorpay's [webhook test page](https://razorpay.com/docs/webhooks/validate-test) names `zrok` and lists tunnel domains it refuses. Without a tunnel payments still work: the signed checkout result confirms them, and the reconciliation job (every 15 minutes) finds lost ones.
4. In Test Mode create a webhook (Account & Settings > Webhooks) with the URL `https://<your-tunnel>/api/v1/webhooks/razorpay`, a secret of your own (16 characters or more) and the events `payment.captured`, `payment.failed`, `order.paid`, `refund.processed`, `refund.failed`.
5. Put the values in `.env` (never commit it) and restart the backend:

   ```
   PAYMENT_PROVIDER=razorpay
   PAYMENT_KEY_ID=rzp_test_xxxxxxxxxxxxxx
   PAYMENT_KEY_SECRET=<key secret>
   PAYMENT_WEBHOOK_SECRET=<webhook secret>
   ```

6. `POST /api/v1/bookings/{reference}/payment` now returns a Razorpay `orderId` and `checkout.keyId` for Razorpay Checkout. The EVShare page does not open the checkout yet (next prompt), so a sandbox payment needs a small page of your own with [Standard Checkout](https://razorpay.com/docs/developer-tools/integrations/standard-checkout). Send its `razorpay_order_id`, `razorpay_payment_id` and `razorpay_signature` as `orderId`, `paymentId` and `signature` to `/payment/verify`.
7. In test mode Razorpay's mock bank page has **Success** and **Failure** buttons for netbanking; test cards are on [its test card page](https://razorpay.com/docs/payments/payments/test-card-details).

Startup fails with a clear message when a value is missing or when `rzp_live_` keys are used outside the prod profile. Use separate live keys and a separate live webhook in production.

Admins see payments, refunds, due payouts and reconciliation issues in Swagger UI (`/admin/payments`, `/admin/payouts`, `/admin/reconciliation`); hosts see theirs under `/host/earnings` and `/host/payouts`. Payouts are manual: transfer the money first, then record it with `POST /admin/payouts`.

Development databases that already hold payments made with the simulated provider before migration V19 report `LEDGER_MISMATCH` for them, because those payments have no ledger rows. Recreate the development database to get rid of them.

## Tests and builds

| Command (run inside the folder) | What it does |
|---|---|
| `backend`: `./mvnw test` | Unit and web-slice tests (no database needed) |
| `backend`: `./mvnw verify` | Above + integration tests against real MySQL 8.4 via Testcontainers (skipped automatically if Docker is not running) and builds `target/evshare.jar` |
| `frontend`: `npm test` | Vitest + React Testing Library |
| `frontend`: `npm run typecheck` | TypeScript strict check |
| `frontend`: `npm run build` | Type check + production build into `frontend/dist/` |

## Production deployment (summary)

Target: a single Ubuntu LTS server (docs/architecture.md §15). Deployment scripts will be added under `scripts/deploy/` in the deployment phase; until then the steps are:

1. Build: `./mvnw verify` in `backend/` (produces `backend/target/evshare.jar`) and `npm ci && npm run build` in `frontend/` (produces `frontend/dist/`).
2. Server: install Java 21, MySQL 8 (bound to localhost) and Nginx; create the database and user with `database/create-database.sql` using a strong password.
3. Put production variables (see `.env.example`, plus `SPRING_PROFILES_ACTIVE=prod`) in a root-owned `/etc/evshare/evshare.env`, outside the repository. `JWT_SECRET` (≥ 32 random bytes, base64) and `DATA_ENCRYPTION_KEY` (exactly 32 random bytes, base64) are required, and `STORAGE_DIR` should be an absolute path (e.g. `/var/lib/evshare/uploads`, owned by the service user, included in backups); set `APP_BASE_URL` to the public HTTPS URL (used for email links and the `Origin` check). To create the first admin, register the account, set `ADMIN_BOOTSTRAP_EMAIL` to it and restart.
4. Keep `OPENAPI_ENABLED` unset (off) and `CORS_ALLOWED_ORIGINS` empty unless another origin really needs the API. Logs are JSON lines on stdout (journald), each with `requestId`.
5. Run `java -jar evshare.jar` as a systemd service with `EnvironmentFile=/etc/evshare/evshare.env`, bound to `127.0.0.1:8080`. Flyway migrates the schema on startup.
6. Nginx: TLS (Let's Encrypt), serve `frontend/dist/` at `/`, proxy `/api/` to `127.0.0.1:8080`, fall back to `index.html` for client-side routes.
7. Verify `GET https://<your-domain>/api/v1/health/readiness` returns `{"status":"UP"}` (use `/api/v1/health/liveness` for process monitoring).

For payments set the live `PAYMENT_*` values (see [Razorpay sandbox](#razorpay-sandbox)) and create the live webhook for `https://<your-domain>/api/v1/webhooks/razorpay`.

## Documentation

- [Business requirements](docs/business-requirements.md)
- [User journeys](docs/user-journeys.md)
- [Business rules and edge cases](docs/business-rules.md)
- [Architecture](docs/architecture.md)
- [Database design and ER diagram](docs/database-design.md)
- [API conventions](docs/api-conventions.md)
- [Project details](project_details.md)
- [Project status](PROJECT_STATUS.md)
