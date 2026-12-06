# EVShare – Project Status

_Last updated: 2026-12-06_

## Current phase

**Phase 1 – Architecture design: complete.** No application code has been written.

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

## Outstanding work / open questions

- GST treatment of commission/bookings to be reviewed with an accountant before public launch (not blocking development).
- Production map tile / geocoding account to be opened at deployment time (config only).
- No `main` branch yet (user's choice); work lives on `claude/*` branches.
- `.env.example` will be created with the first code that needs configuration.

## Next prompt

> Read the EVShare project instructions, PROJECT_STATUS.md, project_details.md, docs/architecture.md and docs/api-conventions.md. Phase 2: project scaffolding only. Create `backend/` (Spring Boot 4.1.x, Java 21, Maven Wrapper, pinned dependencies from architecture §17, package skeleton `com.evshare.common`/`security`, `application.yml` with env placeholders and `.env` import, Flyway configured with an empty baseline, global error handler producing the api-conventions §5 error body, request-id filter, `/api/v1/health`) and `frontend/` (Vite + React + TypeScript strict, react-router, `api/client.ts` with error parsing, CSS tokens, Vitest + React Testing Library set up, dev proxy to the backend). Add `.env.example`, update `.gitignore`, and write real install/run commands in README.md for Windows, macOS and Linux. Include tests for the error handler and API client. No business features. Update project_details.md and PROJECT_STATUS.md and commit.
