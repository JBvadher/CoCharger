# EVShare – Project Status

_Last updated: 2026-12-06_

## Current phase

**Phase 0 – Business analysis and requirements: complete.** No application code has been written.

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

**Key decisions taken (assumptions – confirm or change)**
1. Instant booking in MVP (no Host accept/decline).
2. Commission default 12%, deducted from Host share; Driver pays listed price only.
3. Driver cancellation refunds: 100% ≥ 24 h, 50% ≥ 2 h, 0% < 2 h; Host/Admin-initiated cancellations refund 100%.
4. Payment hold 10 min; booking lead time 30 min; horizon 30 days; durations 30 min–12 h.
5. Earnings available 7 days after completion; payouts recorded manually by Admin in MVP.
6. Default currency INR (configurable).

## Outstanding work / open questions

- Q1 launch country/currency, Q2 payment provider (Stripe vs Razorpay), Q4 tax handling, Q5 map/geocoding provider (see docs/business-requirements.md §7).
- `.env.example` will be created with the first code that needs configuration.

## Next prompt

> Read the EVShare project instructions, PROJECT_STATUS.md, project_details.md and the docs/ folder. Phase 1: design the technical architecture and data model only. Produce docs/architecture.md (backend/frontend module structure, authentication approach, payment integration approach, scheduled jobs, map/geocoding choice), docs/database-schema.md (MySQL 8 tables, columns, types incl. DECIMAL money columns, indexes, constraints, and the overlap-prevention strategy) and docs/api-spec.md (REST endpoints under /api/v1 mapped to FR IDs, request/response shapes, error codes). Resolve or record open questions Q1–Q7. Do not write application code. Update project_details.md and PROJECT_STATUS.md and commit.
