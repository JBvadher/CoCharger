# Database

EVShare uses **MySQL 8+** (InnoDB, `utf8mb4`, UTC, `READ COMMITTED`). See `docs/architecture.md` §4.

| Path | Purpose |
|---|---|
| `compose.yaml` | Optional local MySQL 8.4 container for development (Docker only needed if you choose this option) |
| `create-database.sql` | One-time database + user creation for a locally installed MySQL |
| `../backend/src/main/resources/db/migration/` | Flyway migrations: the **only** place schema changes are made. Applied automatically at backend startup. |

The initial schema (33 tables, migrations `V1`–`V10`) is described in [docs/database-design.md](../docs/database-design.md) with an ER diagram. Migrations are additive only; never edit one that has been applied, add a new `V<n>__description.sql` instead. Hibernate runs with `ddl-auto: validate`, so it never changes the schema itself.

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
