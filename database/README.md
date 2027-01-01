# Database

EVShare uses **MySQL 8+** (InnoDB, `utf8mb4`, UTC, `READ COMMITTED`). See `docs/architecture.md` §4.

| Path | Purpose |
|---|---|
| `compose.yaml` | Optional local MySQL 8.4 container for development (Docker only needed if you choose this option) |
| `create-database.sql` | One-time database + user creation for a locally installed MySQL |
| `../backend/src/main/resources/db/migration/` | Flyway migrations: the **only** place schema changes are made. Applied automatically at backend startup. |

The schema (43 tables, migrations `V1`–`V19`; V19 adds the payment events, ledger and reconciliation tables, V12 adds the authentication tables, V13 the profile city column, V14 the vehicle management columns, V15 the host onboarding columns, V16 the charger listing workflow and fields, V17 availability rules, V18 the booking statuses) is described in [docs/database-design.md](../docs/database-design.md) with an ER diagram. Migrations are additive only; never edit one that has been applied, add a new `V<n>__description.sql` instead. Hibernate runs with `ddl-auto: validate`, so it never changes the schema itself.

## Option A – Docker (any OS with Docker Desktop / Docker Engine)

From the repository root, after creating `.env` from `.env.example`:

```
docker compose --env-file .env -f database/compose.yaml up -d
```

Stop with `docker compose --env-file .env -f database/compose.yaml down` (data is kept in the `evshare-mysql` volume).

## Option B – Local MySQL installation

1. Install MySQL 8.0 or newer (Windows/macOS installer, or your Linux package manager).
2. Edit the password in `create-database.sql` to match `DB_PASSWORD` in `.env`.
3. Run it as an administrative user: `mysql -u root -p < database/create-database.sql`
4. Set the server time zone to UTC if possible (`default-time-zone='+00:00'`); the JDBC URL also forces UTC per session.

## Development seed data

With the default `dev` profile, Flyway also loads `backend/src/main/resources/db/dev-seed/R__dev_seed_data.sql`: one administrator, two drivers, two hosts, vehicles, four sample chargers with connectors, amenities, prices and weekly availability. It never runs with the `prod` or `test` profiles, and re-running it only adds missing rows.

Temporary development logins (fictional, local only, never use in a deployed environment):

| Email | Password |
|---|---|
| `admin@evshare.test` | `EvShareDev-Admin-2026!` |
| `driver1@evshare.test`, `driver2@evshare.test` | `EvShareDev-Driver-2026!` |
| `host1@evshare.test`, `host2@evshare.test` | `EvShareDev-Host-2026!` |

Skip the seed with the environment variable `SPRING_FLYWAY_LOCATIONS=classpath:db/migration`. Reset by dropping and recreating the development database. Details: [docs/database-design.md §13](../docs/database-design.md#13-development-seed-data).
