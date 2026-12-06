# EVShare – Project Details

EVShare is a peer-to-peer EV charger sharing and booking marketplace connecting **EV Drivers**, **Charger Hosts** and **Admins** (reference model: https://co-charger.com/).

> **Current state (2026-12-06):** Phase 0 – business analysis only. **No application code exists yet.** Sections marked *Planned* describe the agreed target and must be updated as code is written. Nothing here should be read as implemented until the "Implemented functionality" section says so.

## 1. Requirements documents

| Document | Content |
|---|---|
| [docs/business-requirements.md](docs/business-requirements.md) | Business model, roles, MVP vs future scope, functional requirements (`FR-*`) with acceptance criteria, non-functional requirements (`NFR-*`), open questions |
| [docs/user-journeys.md](docs/user-journeys.md) | Journeys J01–J21 for Visitor, Driver, Host and Admin; booking and charger lifecycles |
| [docs/business-rules.md](docs/business-rules.md) | Business rules (`BR-*`), status machines, calculations, error codes, edge cases E01–E35 |

## 2. Architecture (Planned)

- **Frontend:** React + TypeScript + Vite single-page app, lightweight CSS, minimal dependencies. Map rendering library to be chosen in the search phase (open-source preferred).
- **Backend:** Java + Spring Boot (Maven Wrapper), Spring Security, Spring Data JPA / Hibernate. REST JSON API under `/api/v1`. Layered: controller → service → repository.
- **Database:** MySQL 8+, versioned schema migrations.
- **Payments:** one hosted payment provider (Stripe or Razorpay – decision pending), confirmation only via verified responses or signed webhooks.
- **Email:** SMTP via environment configuration.
- **Configuration:** `.env` files / environment variables; cross-platform (Windows, Linux, macOS).

## 3. Folder structure

Current:

```
CoCharger/
├── docs/
│   ├── business-requirements.md
│   ├── business-rules.md
│   └── user-journeys.md
├── .gitignore
├── PROJECT_STATUS.md
├── project_details.md
└── README.md
```

Planned additions: `backend/` (Spring Boot), `frontend/` (Vite React), `.env.example`, `deploy/` (Ubuntu production scripts, isolated from application code).

## 4. Domain entities (Planned, conceptual)

| Entity | Key attributes | Notes |
|---|---|---|
| User | id, email, passwordHash, fullName, phone, status, emailVerifiedAt, roles | One user can be Driver and Host (BR-ACC-04) |
| HostProfile | userId, displayName, bio, payout account (encrypted), status, termsAcceptedAt | Host capability |
| Vehicle | id, userId, make, model, year, connectorTypes, batteryKwh, plate, isDefault | |
| Charger | id, hostId, title, description, chargerType, connectorTypes, powerKw, tethered, parkingType, address fields, exact lat/lng, public lat/lng, locality, timeZone, hourlyRate DECIMAL(12,2), minimumPrice DECIMAL(12,2), status, published, avgRating, reviewCount | Exact location private (BR-PRIV) |
| ChargerPhoto | id, chargerId, storagePath, sortOrder | |
| AvailabilityWindow | id, chargerId, dayOfWeek, startTime, endTime | Local time of charger |
| AvailabilityBlock | id, chargerId, startUtc, endUtc, reason | |
| Booking | id, reference, chargerId, driverId, vehicleSnapshot, startUtc, endUtc, durationMinutes, totalAmount DECIMAL(12,2), currency, commissionRate DECIMAL(5,2), cancellation policy snapshot, status, holdExpiresAt, checkInAt, completedAt | BR-BOOK |
| PaymentTransaction | id, bookingId, type (PAYMENT/REFUND), status, amount DECIMAL(12,2), currency, provider, providerRef, idempotencyKey | |
| WebhookEvent | providerEventId (unique), type, receivedAt, processedAt | Idempotency (BR-PAY-06) |
| EarningEntry | id, hostId, bookingId, gross, commission, net (all DECIMAL(12,2)), status, availableAt, payoutId | BR-EARN |
| Payout | id, hostId, amount DECIMAL(12,2), externalReference, paidAt, recordedBy | |
| Review | id, bookingId (unique), chargerId, driverId, rating, comment, hidden, hiddenReason | |
| Issue | id, bookingId, reporterId, type, description, status, resolution, refundAmount | |
| PlatformSetting | key, value, updatedBy, updatedAt | FR-ADM-08 |
| AuditLog | id, actorId, action, targetType, targetId, details, createdAt | |

Detailed table definitions will be added here when the schema is implemented.

## 5. API endpoints

None implemented yet. API conventions agreed: REST under `/api/v1`, error body `{code, message, fieldErrors[]}` (NFR-25), error codes listed in docs/business-rules.md §5.

## 6. Key business rules (summary)

- Only `APPROVED` + published chargers of active Hosts are discoverable (BR-CHG-07).
- Exact address visible only after booking confirmation (BR-PRIV-01).
- Time-based booking, 30-minute steps, 30 min–12 h, overlaps prevented transactionally (BR-BOOK-05).
- Price = max(hourly rate × hours, minimum price), calculated by backend, BigDecimal / DECIMAL(12,2), HALF_UP (BR-PAY-01/02).
- Booking confirmed only by verified payment response or signed webhook (BR-PAY-05).
- Default commission 12% deducted from Host share (BR-EARN-01); Driver refund 100% / 50% / 0% at ≥24 h / ≥2 h / <2 h (BR-CANC-01).
- Host earnings derived only from verified transactions (BR-EARN-02).

## 7. Dependencies

None yet (no application code).

## 8. Implemented functionality

- Business analysis and requirements documentation (Phase 0). No application features implemented.
