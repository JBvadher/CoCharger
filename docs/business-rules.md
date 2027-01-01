# EVShare – Business Rules and Edge Cases

| Item | Value |
|---|---|
| Document status | Draft v1.0 (Phase 0 – business analysis) |
| Date | 2026-12-06 |
| Related | [business-requirements.md](business-requirements.md), [user-journeys.md](user-journeys.md) |

Values marked **(setting)** are platform settings an Admin can change (FR-ADM-08). Defaults are listed. A booking stores a snapshot of every setting that affects its money (commission %, cancellation thresholds), so later changes never alter existing bookings.

---

## 1. Accounts and roles (BR-ACC)

| ID | Rule |
|---|---|
| BR-ACC-01 | Email is unique, compared case-insensitively and stored lowercase/trimmed. |
| BR-ACC-02 | Password: 8–72 characters and at most 72 bytes in UTF-8 (the BCrypt input limit; changed from 128 in the authentication phase so no part of a password is silently ignored), at least one letter and one digit, not equal to the email. |
| BR-ACC-03 | Account statuses: `PENDING_VERIFICATION` → `ACTIVE` → `SUSPENDED` ↔ `ACTIVE`; `DELETED` (anonymised, terminal). |
| BR-ACC-04 | Every user has the Driver capability. Host capability is added by completing Host onboarding. Admin capability is never self-assigned. One account may be Driver and Host at the same time. |
| BR-ACC-05 | Only `ACTIVE` users with a verified email may book, onboard as Host, create listings, or review. |
| BR-ACC-06 | 5 consecutive failed logins → login locked 15 minutes (setting). Counter resets on successful login. |
| BR-ACC-07 | When a Host is suspended: their chargers become non-discoverable; Admin chooses whether to cancel their future confirmed bookings (full refund to Drivers) or keep them. |
| BR-ACC-08 | Account deletion is blocked while the user has bookings in `PENDING_PAYMENT`, `CONFIRMED` or `IN_PROGRESS` (as Driver or on their chargers) or earnings not `PAID_OUT`/`REVERSED`. |
| BR-ACC-09 | An Admin cannot suspend or delete their own account. At least one active Admin must always exist. |

## 2. Chargers and approval (BR-CHG)

| ID | Rule |
|---|---|
| BR-CHG-01 | Charger statuses (changed in Prompt 11): `DRAFT` → `SUBMITTED` → `UNDER_REVIEW` → `APPROVED` or `REJECTED`; `REJECTED` → (edit) → `SUBMITTED`; `APPROVED` → `PUBLISHED` ⇄ `PAUSED` (Host); `APPROVED`/`PUBLISHED`/`PAUSED` → `SUSPENDED` (Admin) → `APPROVED`; any → `ARCHIVED` (final, Host or Admin, only with no active bookings that have not ended). |
| BR-CHG-02 | After approval the Host publishes the listing (`APPROVED` → `PUBLISHED`) and may pause and resume it (`PUBLISHED` ⇄ `PAUSED`). The `published` column mirrors `status = PUBLISHED`. |
| BR-CHG-03 | Connector types (MVP enumeration): `TYPE_1`, `TYPE_2`, `CCS1`, `CCS2`, `CHADEMO`, `GB_T`, `NACS`, `DOMESTIC_SOCKET`. Charger type: `AC` or `DC`. |
| BR-CHG-04 | Submission requires: all mandatory fields, ≥ 1 photo, ≥ 1 weekly availability window, hourly rate set, Host onboarding complete. |
| BR-CHG-05 | **Material fields**: address, coordinates, connector types, charger type, power kW. Editing any of these on an `APPROVED`, `PUBLISHED` or `PAUSED` charger sets status `SUBMITTED` and hides it from discovery until re-approved. Existing confirmed bookings stay valid. All other fields (title, description, photos, price, rules, amenities, availability) apply immediately. |
| BR-CHG-06 | Price changes apply only to bookings created after the change. |
| BR-CHG-07 | **Discoverable** = status `PUBLISHED` AND Host account `ACTIVE` AND Host capability not suspended AND not deleted. Only discoverable chargers appear in search, details pages and can be booked. |
| BR-CHG-08 | A Host may own up to 20 chargers (setting). |
| BR-CHG-09 | Two chargers of the same Host may share an address (e.g. two units on one driveway); each is booked independently. |

## 3. Privacy and address protection (BR-PRIV)

| ID | Rule |
|---|---|
| BR-PRIV-01 | Exact address, access instructions, exact coordinates and Host phone number are visible only to: the Host, Admins, and a Driver whose booking for that charger is `CONFIRMED` or `IN_PROGRESS` (and for 24 h after it ends). |
| BR-PRIV-02 | Public location = coordinates obfuscated by a fixed, per-charger random offset of 200–500 m (generated once and stored, so repeated requests cannot be averaged), plus locality (city, neighbourhood, postal district). Public map shows an area circle, not a pin. |
| BR-PRIV-03 | Distance in search results is calculated from the public (obfuscated) coordinates. |
| BR-PRIV-04 | Driver phone number and vehicle plate are visible to the Host only for `CONFIRMED`/`IN_PROGRESS` bookings on their charger and for 24 h after. |
| BR-PRIV-05 | Photos have EXIF/GPS metadata stripped on upload. Hosts are warned not to show house numbers. |
| BR-PRIV-06 | Logs must not contain full addresses, phone numbers, tokens, or payment data. |

## 4. Availability (BR-AVL)

| ID | Rule |
|---|---|
| BR-AVL-01 | Time granularity is 30 minutes. Window and booking times are on :00 or :30. |
| BR-AVL-02 | Weekly windows are defined in the charger's local time zone. A window may end at 24:00. Windows on the same day must not overlap. A booking may span two adjacent windows (e.g. Mon 20:00–24:00 and Tue 00:00–06:00) if continuous. |
| BR-AVL-03 | A slot is bookable only if: entirely inside availability windows; not inside any block; not overlapping any booking in `PENDING_PAYMENT` (unexpired), `CONFIRMED` or `IN_PROGRESS`; start ≥ now + 30 min (setting: minimum lead time); start ≤ now + 30 days (setting: booking horizon); not during a temporary closure. Each listing may narrow these limits (longer minimum notice, shorter advance window, longer minimum or shorter maximum duration) but never widen them (Prompt 12). |
| BR-AVL-04 | Two bookings overlap when `newStart < existingEnd AND newEnd > existingStart`. Back-to-back bookings (end = next start) are allowed. |
| BR-AVL-05 | A Host cannot create a block or temporary closure that overlaps a booking in `CONFIRMED`, `IN_PROGRESS` or unexpired `PENDING_PAYMENT`; they must cancel the booking first (Host-cancellation rules apply). |
| BR-AVL-06 | On DST changes, local wall-clock windows are kept; a non-existent local time (spring forward) is not offered; a repeated local hour (fall back) is offered once, using the first occurrence (a booking may run through it but not start at its second occurrence). |
| BR-AVL-07 | Blocks are `BLOCKED` (host-blocked dates or times) or `HOLIDAY`. Whole-day blocks follow their local dates if the listing's time zone changes; time-range blocks keep their instants. A temporary closure has a start and an optional end (open until the host reopens). |

## 5. Booking (BR-BOOK)

| ID | Rule |
|---|---|
| BR-BOOK-01 | Booking statuses: `PENDING_PAYMENT`, `CONFIRMED`, `CANCELLED`, `IN_PROGRESS`, `COMPLETED`, `EXPIRED`, `REFUND_PENDING`, `REFUNDED`, `DISPUTED`. Who cancelled is stored separately (`cancelledBy`: DRIVER, HOST, ADMIN). A **no-show** is a `COMPLETED` booking without a check-in. |
| BR-BOOK-02 | Duration: minimum 30 minutes, maximum 12 hours (settings), in 30-minute steps. |
| BR-BOOK-03 | A Host cannot book their own charger. |
| BR-BOOK-04 | The selected vehicle must belong to the Driver and share at least one connector type with the charger. Exception: if the charger has a tethered cable the connector must match the cable; DOMESTIC_SOCKET requires the vehicle to list DOMESTIC_SOCKET (portable cable). |
| BR-BOOK-05 | Overlap prevention is transactional: booking creation locks the charger row (`SELECT … FOR UPDATE`) inside the transaction, re-checks overlaps, then inserts. Exactly one of any set of concurrent overlapping requests succeeds; others receive `SLOT_UNAVAILABLE`. |
| BR-BOOK-06 | Payment hold: a `PENDING_PAYMENT` booking reserves the slot for 10 minutes (setting). After that it becomes `EXPIRED` and stops blocking the slot. |
| BR-BOOK-07 | A Driver may have at most 3 `PENDING_PAYMENT` bookings and at most 2 overlapping `CONFIRMED` bookings (different chargers) at a time. |
| BR-BOOK-08 | Price, commission rate and cancellation policy are snapshotted on the booking at creation. |
| BR-BOOK-09 | Booking reference format `EVS-` + 6 characters from an unambiguous alphabet (no 0/O/1/I), random, unique. |
| BR-BOOK-10 | Allowed transitions only: `PENDING_PAYMENT` → `CONFIRMED` / `EXPIRED` / `CANCELLED`; `CONFIRMED` → `IN_PROGRESS` / `COMPLETED` (no-show) / `CANCELLED`; `IN_PROGRESS` → `COMPLETED` / `DISPUTED`; `COMPLETED` → `DISPUTED`; `DISPUTED` → `COMPLETED` / `REFUND_PENDING`; `CANCELLED` → `REFUND_PENDING`; `EXPIRED` → `CONFIRMED` / `REFUND_PENDING` (late payment, BR-PAY-07); `REFUND_PENDING` → `REFUNDED`. Any other transition is rejected with `INVALID_BOOKING_STATE`. Every change is recorded in the status history. |

Booking validation error codes (API contract): `CHARGER_NOT_AVAILABLE` (not discoverable), `OWN_CHARGER`, `VEHICLE_NOT_FOUND`, `VEHICLE_INCOMPATIBLE`, `OUTSIDE_AVAILABILITY`, `SLOT_BLOCKED`, `SLOT_UNAVAILABLE`, `LEAD_TIME_TOO_SHORT`, `BEYOND_BOOKING_HORIZON`, `INVALID_DURATION`, `INVALID_TIME_STEP`, `TEMPORARILY_CLOSED`, `TOO_MANY_PENDING`, `TOO_MANY_OVERLAPPING`, `EMAIL_NOT_VERIFIED`, `PHONE_REQUIRED`, `IDEMPOTENCY_KEY_REUSED`. Later steps: `INVALID_BOOKING_STATE`, `BOOKING_HOLD_EXPIRED`, `CANCELLATION_NOT_ALLOWED`, `PAYMENT_VERIFICATION_FAILED`, `PAYMENT_AMOUNT_MISMATCH`, `PAYMENTS_UNAVAILABLE`, `PROVIDER_ERROR`.

Intervals are `[start, end)`: a booking ending at 11:00 and one starting at 11:00 do not overlap.

## 6. Pricing and payment (BR-PAY)

| ID | Rule |
|---|---|
| BR-PAY-01 | All money: `BigDecimal` in Java, `DECIMAL(12,2)` in MySQL; percentages `DECIMAL(5,2)`. Rounding `HALF_UP` to 2 decimal places, applied once at the end of each calculation. Never `double`/`float`. |
| BR-PAY-02 | **Booking total** = max(hourlyRate × durationMinutes / 60, minimumPrice if set), rounded to 2 dp. Example: ₹80.00/h × 90 min = ₹120.00; with minimum ₹150.00 → ₹150.00. |
| BR-PAY-03 | The Driver pays exactly the booking total. No Driver service fee in MVP. Amounts are tax-inclusive (see open question Q4). |
| BR-PAY-04 | Prices are calculated only by the backend. Any amount sent by the client is ignored. |
| BR-PAY-05 | A booking becomes `CONFIRMED` only after the backend verifies the provider's payment signature/status via server-side API call or a signature-verified webhook. Amount and currency in the provider response must equal the booking total; otherwise the payment is flagged for Admin and the booking is not confirmed. |
| BR-PAY-06 | Webhooks are idempotent: each provider event id is stored; duplicates are acknowledged and ignored. Out-of-order events must not move a booking backwards. A failed attempt never undoes a captured payment; the same order can be paid again after a failed attempt. |
| BR-PAY-07 | Payment success received for an `EXPIRED` or cancelled booking: if the slot is still free and the booking was only `EXPIRED`, confirm it; otherwise issue an automatic full refund and notify the Driver. |
| BR-PAY-08 | Platform currency is a single ISO 4217 code from configuration (default `INR`). |

## 7. Cancellation and refunds (BR-CANC, BR-REF)

Default Driver policy (all thresholds and percentages are settings, snapshotted per booking):

| ID | Rule |
|---|---|
| BR-CANC-01 | Driver cancels a `CONFIRMED` booking: ≥ 24 h before start → 100% refund; ≥ 2 h and < 24 h → 50% refund; < 2 h before start → 0% refund. Driver cannot cancel after start. |
| BR-CANC-02 | Driver cancels `PENDING_PAYMENT` → no charge; if a payment succeeds later, BR-PAY-07 refunds it in full. |
| BR-CANC-03 | Host cancels → Driver always gets 100% refund. Host earns nothing. Host cancellations in the last 90 days are counted; at 3 the Host gets a warning email; at 5 Admin is alerted to review the Host. |
| BR-CANC-04 | Admin cancels → Admin chooses refund amount from 0 to the remaining refundable amount (default 100%), reason mandatory. |
| BR-CANC-05 | No-show → no refund unless an Admin resolves an issue with a refund. |
| BR-CANC-06 | Charger suspended/deleted, or Host suspended, with future confirmed bookings → if those bookings are cancelled, Drivers get 100% refund. |
| BR-REF-01 | Refund amount = round(paidAmount × refundPercent / 100, 2 dp, HALF_UP). |
| BR-REF-02 | Sum of successful + pending refunds for a booking ≤ amount paid. |
| BR-REF-03 | Refunds go to the original payment method through the provider, with an idempotency key per refund. Refund status is updated only from verified provider responses/webhooks. |
| BR-REF-04 | Retained amount (paid − refunded) is split between Host and platform using the booking's commission snapshot (Host gets the net share of the retained amount). |

## 8. Session completion (BR-SESS)

| ID | Rule |
|---|---|
| BR-SESS-01 | Check-in allowed from 15 min before start until booking end (settings). |
| BR-SESS-02 | `IN_PROGRESS` sessions not completed are auto-completed 60 min after booking end. |
| BR-SESS-03 | `CONFIRMED` bookings with no check-in at booking end → `COMPLETED` without a check-in (no-show). |
| BR-SESS-04 | Completing early or arriving late does not change the price. Staying beyond the booked end is a house-rule matter; overstays can be reported as an issue. |
| BR-SESS-05 | Energy readings (battery %, kWh) are informational only and never used for pricing in the MVP (kept separate for FE-03). |

## 9. Reviews (BR-REV)

| ID | Rule |
|---|---|
| BR-REV-01 | Only the Driver of a `COMPLETED` booking can review, once per booking, within 14 days of completion. No-shows (no check-in) and cancelled bookings cannot be reviewed. |
| BR-REV-02 | Rating integer 1–5; comment ≤ 1000 chars, plain text (HTML stripped/escaped). |
| BR-REV-03 | Editable for 48 h after posting. Not deletable by the author after that; Admin can hide. |
| BR-REV-04 | Charger rating = average of visible reviews, 1 decimal place; shown as "New" until 3 visible reviews exist. |
| BR-REV-05 | A Host cannot review their own charger (follows from BR-BOOK-03). |

## 10. Host earnings and payouts (BR-EARN)

| ID | Rule |
|---|---|
| BR-EARN-01 | gross = amount paid; commission = round(gross × commissionRate / 100, 2, HALF_UP); net = gross − commission. Commission rate default 12.00% (setting, snapshotted). |
| BR-EARN-02 | Earnings entries are created only from verified `PAYMENT` transactions and adjusted only from verified `REFUND` transactions. Never from client data or unverified redirects. |
| BR-EARN-03 | Entry is `PENDING` until the booking is `COMPLETED` (including no-shows); becomes `AVAILABLE` 7 days later (setting: hold period) if no open issue exists. For a cancelled booking where the Driver did not get everything back, the hold period starts at the booked end time. |
| BR-EARN-04 | An open issue freezes the entry; on resolution with a refund the entry is recalculated per BR-REF-04 (`ADJUSTED`), or `REVERSED` if fully refunded. |
| BR-EARN-05 | Payout is recorded by Admin for `AVAILABLE` entries only, with external reference and date; entries become `PAID_OUT` and are immutable. Refunds after payout create a negative adjustment entry deducted from the next payout. Implemented as: a full refund before the payout makes the entry `REVERSED`; every other refund adds a negative entry. The adjustment is made only when the provider has completed the refund. The recorded amount must equal the sum of the chosen entries, and an admin cannot record a payout to themselves. |
| BR-EARN-06 | Host totals shown in the dashboard are computed from entries; they are never edited directly. |

## 11. Admin (BR-ADM)

| ID | Rule |
|---|---|
| BR-ADM-01 | Every Admin write action requires a reason where stated and is written to the immutable audit log. |
| BR-ADM-02 | Setting changes affect only bookings created afterwards. |
| BR-ADM-03 | Admins cannot change booking prices or edit payment transactions; corrections are made through refunds or adjustments. |

---

## 12. Edge cases and expected behaviour

| # | Scenario | Expected behaviour |
|---|---|---|
| E01 | Two Drivers click "Book and pay" for the same slot at the same moment. | One `PENDING_PAYMENT` booking created; other gets 409 `SLOT_UNAVAILABLE` (BR-BOOK-05). |
| E02 | Partially overlapping requests (10:00–12:00 vs 11:00–13:00). | Same as E01. Back-to-back (10–12 and 12–14) both succeed. |
| E03 | Driver opens payment page, hold expires, then pays. | BR-PAY-07: confirm if still free, else auto full refund. |
| E04 | Webhook arrives before the browser redirect, or twice, or out of order. | Idempotent handling; booking confirmed once; earnings entry created once (BR-PAY-06). |
| E05 | Provider says paid but amount differs from booking total. | Not confirmed; flagged for Admin; refund handled by Admin. |
| E06 | Driver closes browser after paying. | Webhook confirms the booking; email sent. |
| E07 | Host edits the price after a booking was made. | Existing booking keeps its snapshot price. |
| E08 | Host changes weekly schedule so an existing booking falls outside it. | Booking remains valid; Host sees a warning (FR-AVL-05). |
| E09 | Host tries to block dates covering a confirmed booking. | Rejected with `BLOCK_OVERLAPS_BOOKING`; Host must cancel booking first. |
| E10 | Charger edited (material fields) while bookings exist. | Charger hidden pending re-approval; existing bookings stay; if Admin rejects the edit, Admin decides on cancelling future bookings (full refund). |
| E11 | Host or charger suspended with future bookings. | BR-ACC-07 / BR-CANC-06. |
| E12 | Driver tries to book their own charger. | 422 `OWN_CHARGER`. |
| E13 | Vehicle deleted after booking. | Deletion blocked while referenced by future bookings; past bookings keep a vehicle snapshot. |
| E14 | Booking across midnight / two availability windows. | Allowed if windows are continuous (BR-AVL-02). |
| E15 | Booking across a DST change. | Duration computed in real elapsed minutes from UTC instants; price uses actual minutes (BR-AVL-06). |
| E16 | Driver cancels exactly 24 h before start. | 100% refund (threshold inclusive: "≥ 24 h"). Time measured server-side in UTC. |
| E17 | Refund fails at the provider. | Refund stays `FAILED`; booking remains cancelled; Admin can retry it: a new refund row with its own idempotency key that points to the failed one (the provider would answer the old key with the old failure). A refund whose outcome is unknown is sent again with the same key. |
| E18 | Admin requests a refund greater than remaining refundable amount. | Rejected (BR-REF-02). |
| E19 | Charger not working on arrival. | Driver checks in and reports an issue; Admin resolves (typically full refund); earnings frozen meanwhile. |
| E20 | Driver never checks in. | `COMPLETED` without check-in (no-show) at booking end; no refund; Host earns. Driver may report an issue within 48 h if the reason was the Host's fault. |
| E21 | Driver checks in but forgets to complete. | Auto-complete at end + 60 min. |
| E22 | Driver overstays and blocks the next booking. | Next Driver reports issue; Admin may refund next Driver; repeated overstays → Admin warns/suspends the Driver. |
| E23 | Review posted after 14 days or for a cancelled booking. | Rejected `REVIEW_NOT_ALLOWED`. |
| E24 | Refund after the Host was already paid out. | Negative adjustment entry deducted from next payout (BR-EARN-05). |
| E25 | Commission rate changed by Admin. | Applies to new bookings only. |
| E26 | User requests account deletion with active bookings or unpaid earnings. | Blocked with list of blocking items (BR-ACC-08). |
| E27 | Suspended user has a confirmed booking as Driver. | Cancelled with full refund on suspension (FR-ADM-02). |
| E28 | Search with no location permission. | User types a location or pans the map; default map centre from configuration. |
| E29 | Visitor tries to get exact address via API. | Public endpoints never return exact address fields; contract test enforces. |
| E30 | Repeated search queries to triangulate a Host's location. | Obfuscation offset is fixed per charger (BR-PRIV-02), so averaging gives no more precision. |
| E31 | Host's email changes / Host unreachable before a booking. | Driver can contact support via issue report; Admin can cancel with full refund. |
| E32 | Server restarts during scheduled jobs. | Jobs are idempotent and resume on next run (NFR-15). |
| E33 | Slot shown free on details page but taken before Driver clicks book. | Booking creation re-validates; Driver sees `SLOT_UNAVAILABLE` and refreshed slots. |
| E34 | Unverified email user attempts to book. | 403 `EMAIL_NOT_VERIFIED`. |
| E35 | Duplicate booking submission (double click / retry). | Client idempotency key on create; same key returns the same booking. |
