# EVShare

Peer-to-peer EV charger sharing and booking marketplace: EV Drivers find and book Hosts' chargers; Admins manage the platform.

**Status:** Phase 2 (project scaffolding) complete. The frontend and backend start and talk to each other; no business features exist yet. See [PROJECT_STATUS.md](PROJECT_STATUS.md).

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

Tables are created by Flyway migrations when the backend starts (initial schema `V1`–`V11`, see [docs/database-design.md](docs/database-design.md)). The `dev` profile also loads development seed data with temporary logins listed in [database/README.md](database/README.md#development-seed-data). Details: [database/README.md](database/README.md).

### 2. Start the backend (port 8080)

```
cd backend
./mvnw spring-boot:run
```

The `dev` profile is used by default. Check it: open http://localhost:8080/api/v1/health → `{"status":"UP"}`.

### 3. Start the frontend (port 5173)

In a second terminal:

```
cd frontend
npm ci
npm run dev
```

Open http://localhost:5173. The home page shows "Backend: UP" when the backend is reachable. The dev server proxies `/api` to `DEV_BACKEND_URL` (default `http://localhost:8080`), so no CORS setup is needed.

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
3. Put production variables (see `.env.example`, plus `SPRING_PROFILES_ACTIVE=prod`) in a root-owned `/etc/evshare/evshare.env`, outside the repository.
4. Run `java -jar evshare.jar` as a systemd service with `EnvironmentFile=/etc/evshare/evshare.env`, bound to `127.0.0.1:8080`. Flyway migrates the schema on startup.
5. Nginx: TLS (Let's Encrypt), serve `frontend/dist/` at `/`, proxy `/api/` to `127.0.0.1:8080`, fall back to `index.html` for client-side routes.
6. Verify `GET https://<your-domain>/api/v1/health` returns `{"status":"UP"}`.

## Documentation

- [Business requirements](docs/business-requirements.md)
- [User journeys](docs/user-journeys.md)
- [Business rules and edge cases](docs/business-rules.md)
- [Architecture](docs/architecture.md)
- [Database design and ER diagram](docs/database-design.md)
- [API conventions](docs/api-conventions.md)
- [Project details](project_details.md)
- [Project status](PROJECT_STATUS.md)
