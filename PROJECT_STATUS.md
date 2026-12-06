# EVShare – Project Status

_Last updated: 2026-12-06_

## Current phase

**Phase 2 – Project scaffolding: complete.** Frontend and backend skeletons build, test and run; no business modules yet.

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

## Outstanding work / open questions

- GST treatment of commission/bookings to be reviewed with an accountant before public launch (not blocking development).
- Production map tile / geocoding account to be opened at deployment time (config only).
- No `main` branch yet (user's choice); work lives on `claude/*` branches.
- Windows and macOS runs not yet verified on real machines (only Linux).
- ESLint not yet configured.

## Next prompt

> Read the EVShare project instructions, PROJECT_STATUS.md, project_details.md, docs/architecture.md (§4, §5, §6) and docs/api-conventions.md. Phase 3: authentication and user accounts only. Add the first Flyway migration (`users`, `user_roles`, `refresh_tokens`), the `user` and `auth` modules: register (driver by default, BR-ACC), email verification token (logged in dev, `MAIL_ENABLED=false`), login with BCrypt and lockout, 15-minute JWT access token (`spring-boot-starter-oauth2-resource-server`, `JWT_SECRET`), rotating refresh token in an `HttpOnly; SameSite=Strict` cookie with family revocation, logout, `GET /api/v1/me`, password reset, `ADMIN_BOOTSTRAP_EMAIL`; frontend AuthContext with in-memory access token and silent refresh, login/register/verify/reset pages, route guards. Include unit tests, `@WebMvcTest` security tests and Testcontainers integration tests. Update `.env.example`, project_details.md and PROJECT_STATUS.md and commit.
