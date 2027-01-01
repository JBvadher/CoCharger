# EVShare – API Conventions

| Item | Value |
|---|---|
| Document status | Draft v1.0 (Phase 1 – architecture design, no code yet) |
| Date | 2026-12-06 |
| Related | [architecture.md](architecture.md), [business-rules.md](business-rules.md) |

These conventions apply to every endpoint of the EVShare REST API. Individual endpoints are documented by the generated OpenAPI document once implemented and summarised in [project_details.md](../project_details.md). A change to these conventions requires updating this file in the same commit.

---

## 1. General

| Rule | Value |
|---|---|
| Style | Resource-oriented REST over HTTPS, JSON bodies |
| Media type | `application/json; charset=utf-8` (requests and responses); `multipart/form-data` only for photo uploads |
| Base path | `/api/v1` |
| Origin | Same origin as the SPA (no CORS in normal operation). If a separate origin is ever needed, CORS is an explicit allow-list from config, credentials allowed only for listed origins (NFR-03). |
| JSON field names | `camelCase` |
| Enum values | `UPPER_SNAKE_CASE` strings, e.g. `PENDING_PAYMENT`, `CCS2` |
| Null handling | Optional fields with no value are omitted from responses (`NON_NULL`); clients treat a missing field as null |
| Unknown request fields | Ignored (forward compatibility); but security-relevant client-supplied values such as prices are never read (BR-PAY-04) |
| Trailing slashes | Not used |

## 2. Versioning

- **URI versioning:** the major version is in the path, `/api/v1/...`. It is the only versioning mechanism (no header or media-type versioning).
- **Non-breaking changes stay in v1:** adding endpoints, adding optional request fields, adding response fields, adding enum values that clients may display generically, adding error codes.
- **Breaking changes require `/api/v2`** for the affected endpoints: removing or renaming fields, changing types or meaning, making an optional field required, changing status codes or error codes of an existing case.
- Because the SPA and backend are deployed together, a `v2` endpoint and its `v1` predecessor coexist only until the matching frontend is released; deprecated endpoints send `Deprecation: true` and a `Sunset` date header.
- Webhook endpoints follow the provider's versioning; their path is `/api/v1/webhooks/{provider}`.
- The OpenAPI document is served at `/api/v1/openapi.json` and Swagger UI at `/api/v1/docs` (on in dev, off in prod unless `OPENAPI_ENABLED=true`).

## 3. URL design

### 3.1 Audience prefixes

Paths are grouped by audience so URL-level security rules stay simple (see architecture §6.2):

| Prefix | Audience | Auth |
|---|---|---|
| `/api/v1/public/...` | Anyone, including visitors | none |
| `/api/v1/auth/...` | Registration, login, refresh, logout, verify, reset | none / refresh cookie |
| `/api/v1/me`, `/api/v1/users`, `/api/v1/profile`, `/api/v1/addresses`, `/api/v1/vehicles`, `/api/v1/bookings`, `/api/v1/reviews`, `/api/v1/issues`, `/api/v1/notifications` | Signed-in user acting as Driver / account owner | Bearer |
| `/api/v1/host/...` | Signed-in Host managing own listings, bookings, earnings | Bearer + `ROLE_HOST` (becoming a host is `POST /api/v1/users/me/host-capability`: Bearer only; host onboarding is `/api/v1/host/onboarding`) |
| `/api/v1/admin/...` | Admins | Bearer + `ROLE_ADMIN` |
| `/api/v1/webhooks/{provider}` | Payment provider | Signature verification |
| `/api/v1/health` | Load balancer / deploy script | none |

### 3.2 Naming

- Plural nouns, lowercase, hyphen-separated: `/host/chargers/{chargerId}/photos`.
- Path identifiers: numeric ids for most resources; **booking reference** for bookings (`/bookings/EVS-7K3Q9P`).
- Nesting at most two levels (`/host/chargers/{id}/photos/{photoId}`).
- Actions that are state transitions and not plain updates use a verb sub-resource with `POST`:
  `POST /bookings/{ref}/cancel`, `POST /bookings/{ref}/check-in`, `POST /bookings/{ref}/complete`, `POST /admin/chargers/{id}/approve`, `POST /host/chargers/{id}/submit`.
- Read-only previews use `POST …/…-preview` or `POST …/quote` when they need a body, or `GET` with query parameters when they do not: `GET /bookings/{ref}/cancellation-preview`, `POST /bookings/quote`.

### 3.3 Representative endpoint map

Illustrative only – the full list is produced per module during implementation.

| Method & path | Purpose | FR |
|---|---|---|
| `POST /auth/register`, `POST /auth/login`, `POST /auth/refresh`, `POST /auth/logout`, `POST /auth/logout-all` | Account and session | FR-AUTH-01..05 |
| `POST /auth/verify-email`, `POST /auth/verify-email/resend`, `POST /auth/password-reset/request`, `POST /auth/password-reset/confirm` | Tokens | FR-AUTH-02, 06 |
| `GET /users/me`, `GET /users/me/roles`, `POST /users/me/password`, `GET /users` (admin), `GET /users/{id}` (owner or admin) | Account | FR-AUTH-07, FR-ADM-02 |
| `GET/PUT /profile`, `PUT /profile/phone`, `PUT/DELETE /profile/photo` | Profile (implemented, Prompt 8) | FR-PROF-01 |
| `GET/POST /addresses`, `GET/PUT/DELETE /addresses/{id}` | Addresses (implemented, Prompt 8) | FR-PROF-01 |
| `GET/POST /users/me/host-capability` | Become a host on a driver account (implemented, Prompt 8; starts onboarding in DRAFT since Prompt 10) | FR-HOST-01/03 |
| `GET /host/onboarding`, `PUT /host/onboarding/profile`, `PUT /host/onboarding/business-details`, `POST /host/onboarding/documents` (multipart), `PUT /host/onboarding/payout`, `POST /host/onboarding/agreement`, `POST /host/onboarding/submit` | Host onboarding (implemented, Prompt 10) | FR-HOST-02/04 |
| `GET /admin/hosts`, `GET /admin/hosts/{id}`, `GET /admin/hosts/{id}/verifications/{vid}/document`, `POST /admin/hosts/{id}/start-review\|approve\|reject\|suspend\|reinstate` | Admin host verification (implemented, Prompt 10; API only) | FR-HOST-05, FR-ADM |
| `GET/POST /vehicles`, `GET/PUT/DELETE /vehicles/{id}`, `POST /vehicles/{id}/set-default` | Vehicles (implemented, Prompt 9; `PUT` = full replacement like addresses) | FR-VEH |
| `GET /public/connector-types` | Connector type reference list (implemented, Prompt 9) | FR-VEH-01, FR-CHG |
| `GET /chargers`, `GET /chargers/search`, `GET /chargers/nearby?latitude=&longitude=&radiusKm=&...` | Public search (implemented, Prompt 13) | FR-SRCH |
| `GET /chargers/{id}`, `GET /chargers/{id}/availability?from=&days=`, `GET /chargers/{id}/photos/{photoId}` | Public details, bookable starts (implemented, Prompt 13) and photos (Prompt 17) | FR-DET |
| `GET /public/chargers/{id}/reviews` | Reviews (planned) | FR-DET-06 |
| `GET /public/geo/search?q=` | Place search (backend-proxied geocoding) | FR-SRCH-01 |
| `POST /bookings/quote`, `POST /bookings`, `GET /bookings`, `GET /bookings/{ref}` | Booking | FR-BOOK |
| `POST /bookings/{ref}/payment`, `POST /bookings/{ref}/payment/verify` | Payment | FR-PAY |
| `GET /host/bookings`, `GET /host/bookings/{ref}`, `POST /host/bookings/{ref}/cancel` | Host bookings | FR-CANC-03 |
| `GET /bookings/{ref}/cancellation-preview`, `POST /bookings/{ref}/cancel` | Cancellation | FR-CANC |
| `GET/PATCH /host/profile`, payout details | Host onboarding (payouts) | FR-HOST-02/04 |
| `GET/POST /host/chargers`, `GET/PUT /host/chargers/{id}`, `POST /host/chargers/{id}/submit` / `pause` / `resume` / `archive`, `POST /host/chargers/{id}/photos`, `GET/DELETE /host/chargers/{id}/photos/{photoId}`, `POST …/photos/{photoId}/cover` | Listings (implemented, Prompt 11) | FR-CHG |
| `GET/POST/PUT /host/chargers/{id}/availability`, `GET …/availability/calendar`, `POST …/availability/validate`, `POST /host/chargers/{id}/availability/blocks`, `DELETE …/blocks/{blockId}`, `PUT/DELETE …/availability/closure`; `POST /chargers/{id}/availability/validate` (signed-in users); `GET/PUT /admin/chargers/{id}/availability` | Availability (implemented, Prompt 12; replaces the planned `availability-windows` / `blocks` paths) | FR-AVL |
| `GET /admin/chargers?status=SUBMITTED`, `GET/PUT /admin/chargers/{id}`, `POST /admin/chargers/{id}/start-review` / `approve` / `reject` / `suspend` / `reinstate` / `archive` | Approval (implemented as an API, Prompt 11) | FR-APPR |
| `POST /webhooks/razorpay` | Provider events (implemented, Prompt 20) | FR-PAY-03/04 |
| `GET /payments` | The driver's payments with refunds | FR-PAY |
| `GET /host/earnings/summary`, `GET /host/earnings`, `GET /host/payouts`, `GET /host/payouts/{id}` | Host financial dashboard | FR-EARN |
| `GET /admin/payments`, `GET /admin/payments/{id}`, `POST /admin/payments/{id}/refund`, `POST /admin/refunds/{id}/retry` | Payments and refunds | FR-PAY |
| `GET /admin/payouts/due`, `GET /admin/payouts/due/{hostProfileId}`, `GET/POST /admin/payouts`, `GET /admin/payouts/{id}` | Manual payouts | FR-EARN |
| `GET/POST /admin/reconciliation/runs`, `GET /admin/reconciliation/issues`, `POST …/issues/{id}/resolve` | Reconciliation | BR-PAY |

## 4. HTTP methods and status codes

| Method | Use | Success status |
|---|---|---|
| `GET` | Read; never changes state | `200` |
| `POST` (create) | Create resource | `201` + `Location` header + body |
| `POST` (action) | State transition, quote, verify | `200` with resulting resource, or `202` when work continues asynchronously (e.g. refund submitted) |
| `PATCH` | Partial update with JSON merge semantics (only sent fields change) | `200` with updated resource |
| `PUT` | Full replacement of a collection-like sub-resource, e.g. the weekly availability schedule | `200` |
| `DELETE` | Delete (soft where the domain says so) | `204` |

Error status codes:

| Status | When | Example `code` |
|---|---|---|
| `400` | Malformed JSON, wrong types, failed field validation, invalid emailed link | `VALIDATION_FAILED`, `MALFORMED_REQUEST`, `INVALID_OR_EXPIRED_TOKEN`, `WEBHOOK_REJECTED` |
| `401` | Missing/invalid/expired access token, bad credentials | `UNAUTHENTICATED`, `TOKEN_EXPIRED`, `INVALID_CREDENTIALS` |
| `403` | Authenticated but not allowed; cookie request from a foreign origin | `FORBIDDEN`, `EMAIL_NOT_VERIFIED`, `ACCOUNT_SUSPENDED`, `ORIGIN_NOT_ALLOWED` |
| `404` | Resource missing **or not owned by caller** (no existence leak) | `NOT_FOUND`, `CHARGER_NOT_AVAILABLE` |
| `409` | Conflicts with current state or a concurrent change | `SLOT_UNAVAILABLE`, `INVALID_BOOKING_STATE`, `CONCURRENT_MODIFICATION`, `EMAIL_ALREADY_REGISTERED`, `ACCOUNT_STATE_CONFLICT`, `REFUND_NOT_POSSIBLE`, `PAYOUT_MISMATCH`, `PAYOUT_REFERENCE_USED` |
| `413` | Upload too large | `FILE_TOO_LARGE` |
| `415` | Unsupported media / image type | `UNSUPPORTED_MEDIA_TYPE` |
| `422` | Well-formed and valid fields, but a business rule rejects it | `OWN_CHARGER`, `VEHICLE_INCOMPATIBLE`, `OUTSIDE_AVAILABILITY`, `LEAD_TIME_TOO_SHORT`, `TOO_MANY_PENDING`, `REFUND_EXCEEDS_PAID`, `SELF_ACTION_NOT_ALLOWED` |
| `423` | Login temporarily locked (BR-ACC-06) | `LOGIN_LOCKED` |
| `429` | Rate limit exceeded (NFR-06) | `RATE_LIMITED` |
| `500` | Unexpected server error | `INTERNAL_ERROR` |
| `502` | Payment / geocoding provider error | `PROVIDER_ERROR` |
| `503` | Temporary condition, retry is safe (lock timeout, maintenance) | `TRY_AGAIN` |

Rule of thumb: field-format problems → `400`; business-rule problems on valid input → `422`; state/concurrency → `409`.

## 5. Error response format

Every error response, from every layer (validation, security filter, controller, unexpected exception), has the same body (NFR-25):

```json
{
  "code": "VALIDATION_FAILED",
  "message": "Some fields are invalid.",
  "fieldErrors": [
    { "field": "durationMinutes", "code": "INVALID_DURATION", "message": "Duration must be between 30 minutes and 12 hours in 30-minute steps." },
    { "field": "vehicleId", "code": "REQUIRED", "message": "Vehicle is required." }
  ],
  "requestId": "3f2c9a1e6b7d4c58",
  "timestamp": "2026-12-06T10:30:00Z"
}
```

| Field | Type | Always present | Meaning |
|---|---|---|---|
| `code` | string | yes | Stable machine-readable error code. **The frontend switches on `code`, never on `message`.** |
| `message` | string | yes | Human-readable, safe to show to the user, English in MVP. Never contains stack traces, SQL, internal ids of other users, or whether an email exists. |
| `fieldErrors` | array | yes (may be empty) | One entry per invalid input field. `field` uses the JSON path of the request (`address.postalCode`, `windows[2].endTime`). |
| `requestId` | string | yes | Same value as the `X-Request-Id` response header and the server log line, for support. |
| `timestamp` | string | yes | UTC ISO-8601 instant. |
| `details` | object | no | Optional machine-readable extras for specific codes, e.g. `SLOT_UNAVAILABLE` → `{ "chargerId": 12 }`, `ACCOUNT_DELETION_BLOCKED` → `{ "blockingBookings": ["EVS-…"] }`. |

Implementation notes (for the build phase):

- One `@RestControllerAdvice` maps exceptions; one `AuthenticationEntryPoint` and `AccessDeniedHandler` produce the same body for security errors.
- Business errors are thrown as `ApiException(ErrorCode)`; each `ErrorCode` enum value carries its HTTP status and default message, so codes and statuses cannot drift.
- Unexpected exceptions are logged with stack trace and request id, and returned as `500 INTERNAL_ERROR` with a generic message.
- The error-code catalogue is the union of business-rules.md §5 (booking codes) and this document; new codes are added to `ErrorCode` and listed in project_details.md when implemented.

## 6. Data formats

### 6.1 Money

Money is always an object with a **decimal string** amount (never a JSON number, so no floating-point loss in JavaScript):

```json
"total": { "amount": "160.00", "currency": "INR" }
```

- `amount`: string matching `^-?\d{1,10}\.\d{2}$`, always two decimals.
- `currency`: ISO 4217 code (platform currency, BR-PAY-08).
- Backend: `BigDecimal` with scale 2, `RoundingMode.HALF_UP` (BR-PAY-01); serialised via a dedicated Jackson serializer.
- Requests that set prices (Host hourly rate, Admin refund amount) also send decimal strings; the backend rejects more than 2 decimals with `VALIDATION_FAILED`.
- Requests never contain payable amounts for bookings; any such field is ignored (BR-PAY-04).
- Percentages (commission, refund percent) are decimal strings with two decimals, e.g. `"12.00"`.

### 6.2 Date and time

| Kind | Format | Example |
|---|---|---|
| Instant (booking start/end, createdAt, …) | ISO-8601 UTC with `Z` | `"2026-12-06T13:30:00Z"` |
| Local date in charger zone (slot query) | `YYYY-MM-DD` | `"2026-12-07"` |
| Local time in charger zone (availability windows) | `HH:mm`, `24:00` allowed as window end | `"20:00"` |
| Time zone | IANA zone id | `"Asia/Kolkata"` |
| Duration | integer minutes, field name ends with `Minutes` | `"durationMinutes": 90` |

Responses that contain booking or slot times also contain the charger's `timeZone`, so the client can display local times without guessing (NFR-12). Booking creation sends `startAt` as the UTC instant returned by the slots endpoint plus `durationMinutes`.

### 6.3 Other formats

| Kind | Format |
|---|---|
| Ids | JSON numbers for internal ids (`"id": 42`); booking `reference` string |
| Coordinates | JSON numbers with up to 6 decimals: `{ "latitude": 19.076012, "longitude": 72.877655 }`. Public endpoints return only `approximateLocation` (obfuscated, with `radiusMeters`) – never exact coordinates (BR-PRIV) |
| Booleans | `true`/`false`, never strings |
| Email | Normalised to lowercase by the backend |
| Phone | E.164 string, e.g. `"+919812345678"` |

## 7. Pagination, sorting and filtering

- Offset pagination with query parameters `page` (0-based, default 0) and `size` (default 20, max 100; search max 200 per FR-SRCH-06).
- Sorting: `sort=field,asc|desc`; allowed fields are whitelisted per endpoint (unknown → `400 VALIDATION_FAILED`).
- Filters are plain query parameters named after fields: `status=CONFIRMED&chargerId=12&from=2026-12-01T00:00:00Z`. Multi-value: repeat the parameter (`connector=CCS2&connector=TYPE_2`).
- Paged response shape:

```json
{
  "items": [ { "...": "..." } ],
  "page": 0,
  "size": 20,
  "totalItems": 134,
  "totalPages": 7
}
```

## 8. Authentication headers and cookies

| Item | Convention |
|---|---|
| Access token | `Authorization: Bearer <jwt>` on every authenticated call |
| Expired token | `401` with `code: "TOKEN_EXPIRED"`; the client calls `POST /api/v1/auth/refresh` once and retries the original request once |
| Refresh token | Cookie `evs_refresh`, `HttpOnly; Secure; SameSite=Strict; Path=/api/v1/auth`; never readable by JavaScript |
| Login / refresh response | `{ "accessToken": "...", "tokenType": "Bearer", "expiresIn": 900, "user": { "id": 1, "email": "...", "status": "ACTIVE", "emailVerified": true, "roles": ["DRIVER","HOST"] } }` with `Cache-Control: no-store`. The refresh token is never in a body. |
| Refresh / logout failures | A failed refresh returns `401 UNAUTHENTICATED` (or `403 ACCOUNT_SUSPENDED`) and clears the cookie (`Max-Age=0`); the client then shows the login page. Two parallel refreshes with the same cookie count as token reuse and end the session, so the client must run one refresh at a time. |
| Cookie endpoints and CSRF | `login`, `refresh`, `logout` reject a foreign `Origin` (or `Referer`) with `403 ORIGIN_NOT_ALLOWED`. Bearer tokens are ignored on the public `/auth/*` endpoints. |
| Emailed links | `{APP_BASE_URL}/verify-email#token=…` and `{APP_BASE_URL}/reset-password#token=…` (token in the URL fragment, so it never reaches server logs or `Referer`); the SPA posts the token to the API. |

## 9. Idempotency and concurrency headers

| Header | Applies to | Behaviour |
|---|---|---|
| `Idempotency-Key` (client-generated per user action, a UUID is recommended; 8–40 characters `[A-Za-z0-9_-]`) | **Required** on `POST /bookings`, `POST /bookings/{ref}/payment`; optional on other non-idempotent `POST`s | Same key + same user never repeats side effects: `POST /bookings` answers `200` with the existing booking (first call `201`), in its current state. Keys do not expire. Same key with a different body → `422 IDEMPOTENCY_KEY_REUSED`. |
| `If-Match` / `ETag` | Not used in MVP | Concurrent edits are detected with the entity `version` and returned as `409 CONCURRENT_MODIFICATION`; responses of editable resources include `version`, and `PATCH` requests on listings, settings and host profile send it back. |

## 10. Request tracing and logging

- Every response carries `X-Request-Id`. If the client sends a valid `X-Request-Id` (≤ 64 chars, `[A-Za-z0-9-]`) it is reused, otherwise the server generates one.
- The request id is in every log line for that request and in error bodies.
- Logs never contain tokens, passwords, payment payloads, full addresses or phone numbers (BR-PRIV-06, NFR-22).

## 11. Rate limiting

| Endpoint group | Limit (MVP defaults) | Key |
|---|---|---|
| `POST /auth/login`, `/auth/register`, `/auth/password-reset/*`, `/auth/verify-email/resend` | 10 / min | client IP |
| `POST /bookings/quote`, `GET /public/geo/search` | 30 / min | user id or IP |
| Other endpoints | none at application level | – |

Enforced by a small in-memory fixed-window limiter in the backend (single instance) and by Nginx `limit_req` in production. Exceeding returns `429 RATE_LIMITED` with a `Retry-After` header (seconds).

## 12. Privacy rules for responses

- Public and Driver-facing charger representations **do not have** `addressLine1`, `addressLine2`, `pinCode`, exact `latitude`/`longitude`, `accessInstructions` or host phone fields at all; they are separate DTO classes, not null-filtered versions of one class.
- Exact location fields appear only in: Host's own charger responses, Admin responses, and `GET /bookings/{ref}` for the Driver when BR-PRIV-01 allows.
- Integration tests assert absence of these JSON keys for public and unauthorised callers (E29).

## 13. Webhooks

- Path: `POST /api/v1/webhooks/{provider}`; no bearer auth, CSRF not applicable.
- The raw request body is read and verified against the provider signature header with `PAYMENT_WEBHOOK_SECRET` before parsing.
- Invalid signature → `400 WEBHOOK_REJECTED`, nothing stored. Another provider than the configured one → `404`. Bodies over 256 KB are refused. Valid but already processed, or of no interest → `200`. Internal failure → `500`, so the provider sends it again.
- Processing is idempotent by provider event id (`X-Razorpay-Event-Id`, else the body's SHA-256), stored in `payment_webhook_events` (BR-PAY-06). The body itself is never stored or logged.
- Events may arrive in any order; a failed attempt never undoes a captured payment.

## 14. Health

`GET /api/v1/health` → `200 {"status":"UP"}` (Spring Boot Actuator health, details hidden). No other Actuator endpoints are exposed publicly.
