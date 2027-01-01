# EVShare – Business Requirements

| Item | Value |
|---|---|
| Document status | Draft v1.0 (Phase 0 – business analysis) |
| Date | 2026-12-06 |
| Related documents | [user-journeys.md](user-journeys.md), [business-rules.md](business-rules.md), [../project_details.md](../project_details.md) |

Requirement IDs (`FR-…`, `NFR-…`) are stable and must be referenced by implementation tasks and tests. Business rule IDs (`BR-…`) live in [business-rules.md](business-rules.md).

---

## 1. Product summary

EVShare is a peer-to-peer marketplace where people who own an EV charger (**Hosts**) rent time on it to people who need somewhere to charge (**EV Drivers**). The platform handles discovery, booking, payment, and trust. **Administrators** run the marketplace.

The experience combines:

- **Airbnb-style discovery**: map and list search, listing pages with photos, amenities, ratings and an approximate location.
- **BookMyShow-style booking**: pick a date, see the available time slots, choose one, pay, and get an instant confirmation.
- **Host monetisation**: list a charger, set availability and price, receive bookings and track earnings.
- **Admin management**: approve listings, manage users, oversee bookings, refunds, reviews and platform settings.

## 2. Reference business model (co-charger.com)

Findings from https://co-charger.com/ and its FAQ (https://co-charger.com/faq/), checked 2026-12-06:

| Reference behaviour | EVShare decision |
|---|---|
| Neighbours share home chargers. Hosts do not need to own an EV. | Same. Any verified user can become a Host. |
| Platform fee of 12% (10% + VAT) is taken from the Host's price, not added on top. | Commission is a configurable percentage (default 12%) deducted from the Host's share. The driver pays the displayed price only. |
| Hosts set an hourly rate and a minimum price per session. | MVP: hourly rate plus optional minimum booking price. |
| Price is based on estimated charging time, not hardware readings. | MVP: price is based on the **reserved time slot** only. Energy (kWh) based pricing is a future enhancement and kept separate. |
| Hosts accept or decline each request. | MVP: **instant booking** (BookMyShow-style) inside Host-defined availability. Request-to-book is a future enhancement. |
| Single sessions and recurring weekly bookings. | MVP: single bookings. Recurring bookings are future. |
| Reminder 1 hour before a session. Session can be started from 1 hour before. Auto-ended 1 hour after the booking end. | MVP: check-in window opens 15 minutes before start. Auto-completion 1 hour after end. Reminders are future (email notifications for booking events are MVP). |
| Public map shows approximate location. Exact details only for verified users. | Exact address and access instructions are shown only to a Driver with a **confirmed** booking (stricter than reference). |
| Payment card verified before booking. Payment details stored by the provider (Stripe). | Payment via a hosted provider checkout. EVShare never stores card data. Booking is confirmed only after a verified provider response or signed webhook. |
| Hosts paid about a week after the session. | Earnings become payable after a hold period (default 7 days) after completion. MVP payouts are recorded by Admin; automated payouts are future. |
| No published review or refund system. | EVShare adds reviews and a defined cancellation/refund policy. |
| Damage protection up to £2M under the EULA. | Out of scope for MVP. Terms and conditions acceptance is captured. |

## 3. Stakeholders and roles

| Role | Description | How obtained |
|---|---|---|
| Visitor | Not signed in. Can browse approved chargers on the map with approximate locations. Cannot book. | – |
| EV Driver | Registered user who searches, books and pays for charging time. | Every registered user is a Driver by default. |
| Charger Host | Registered user who lists one or more chargers and earns from bookings. | Any Driver completes Host onboarding (BR-ACC-04). One account can be both Driver and Host. |
| Admin | Platform operator. Approves chargers, manages users, bookings, refunds, reviews and settings. | Cannot self-register. Created by seed configuration or by another Admin. |

## 4. Scope

### 4.1 MVP (in scope)

1. Account registration, email verification, login, logout, password reset.
2. Driver profile and vehicle management.
3. Host onboarding (host profile, payout details, host terms).
4. Charger registration with photos, specifications, location, price and availability.
5. Admin approval workflow for chargers.
6. Charger discovery: list and map search with filters.
7. Charger details page with approximate location, specs, price, rules, rating and reviews.
8. Availability management: weekly schedule plus blocked dates.
9. Time-based booking with backend price calculation and transactional overlap prevention.
10. Online payment through one payment provider with signed webhook verification.
11. Cancellation by Driver, Host or Admin with policy-based refunds.
12. Charging session check-in and completion (manual, no smart hardware).
13. Reviews and ratings by Drivers for completed bookings.
14. Host earnings ledger and dashboard; Admin-recorded payouts.
15. Admin console: dashboard, users, chargers, bookings, refunds, reviews, settings, audit log.
16. Transactional email notifications for key events.
17. Issue reporting on a booking and Admin resolution.

### 4.2 Future enhancements (out of MVP)

| ID | Enhancement |
|---|---|
| FE-01 | Request-to-book mode (Host accepts/declines). |
| FE-02 | Recurring weekly bookings. |
| FE-03 | Energy-based (per kWh) pricing using meter readings or smart charger / OCPP integration. Must remain separate from time-based booking. |
| FE-04 | Automated Host payouts through the payment provider's connected accounts (e.g. Stripe Connect / Razorpay Route). |
| FE-05 | Host identity verification (KYC) through a provider. |
| FE-06 | In-app messaging between Driver and Host. |
| FE-07 | Push/SMS notifications and booking reminders. |
| FE-08 | Hosts rating Drivers; Host replies to reviews. |
| FE-09 | Social login (Google/Apple) and two-factor authentication. |
| FE-10 | Dynamic/peak pricing, discounts, coupons, and gift credits. |
| FE-11 | Fleet, business car park, and communal parking accounts. |
| FE-12 | Mobile native apps. |
| FE-13 | Multi-currency and multi-language support. |
| FE-14 | Damage protection / insurance products. |
| FE-15 | Tax invoices and tax reporting for Hosts. |
| FE-16 | Waitlist / "notify me when a charger is listed nearby". |
| FE-17 | Buffer time between bookings configurable by Host. |
| FE-18 | Advanced analytics and reporting exports. |

## 5. Functional requirements (MVP)

Priority: **M** = must for MVP, **S** = should for MVP (can slip to the next release without breaking the core flow).

### 5.1 Registration and authentication (AUTH)

| ID | Requirement | Pri | Acceptance criteria |
|---|---|---|---|
| FR-AUTH-01 | A visitor can register with full name, email, password, and acceptance of the Terms and Privacy Policy. | M | Account created with status `PENDING_VERIFICATION`; password stored only as a strong hash; duplicate email (case-insensitive) rejected with a clear error. |
| FR-AUTH-02 | The system sends an email verification link. | M | Token single-use, expires after 24 h; clicking it sets status `ACTIVE`; user can request a new link (max 5 per hour). |
| FR-AUTH-03 | A user can log in with email and password. | M | Valid credentials return an authenticated session; invalid credentials return a generic error that does not reveal whether the email exists. |
| FR-AUTH-04 | Login is throttled. | M | 5 consecutive failed attempts lock login for that account for 15 minutes (BR-ACC-06). |
| FR-AUTH-05 | A user can log out. | M | Session/token is invalidated server-side or expires; protected API calls then return 401. |
| FR-AUTH-06 | A user can reset a forgotten password via email. | M | Reset token single-use, valid 30 minutes; response is identical whether the email exists or not; all existing sessions are invalidated after reset. |
| FR-AUTH-07 | A logged-in user can change their password. | M | Requires current password; new password must satisfy policy BR-ACC-02. |
| FR-AUTH-08 | Unverified users can log in but cannot book, list chargers or write reviews. | M | These actions return 403 with reason `EMAIL_NOT_VERIFIED`. |
| FR-AUTH-09 | Suspended users cannot log in. | M | Login returns 403 `ACCOUNT_SUSPENDED`; existing sessions are rejected. |
| FR-AUTH-10 | Role-based access control for Driver, Host and Admin capabilities. | M | Every API endpoint enforces the role/ownership rules in BR-ACC-*; tests cover forbidden access for each role. |

### 5.2 Driver profile and vehicles (PROF, VEH)

| ID | Requirement | Pri | Acceptance criteria |
|---|---|---|---|
| FR-PROF-01 | A user can view and edit their profile: full name, phone number, profile photo, city. | M | Email is read-only in MVP; phone validated in E.164 format. |
| FR-PROF-02 | Phone number is required before the first booking or before Host onboarding. | M | Booking/onboarding API returns 422 `PHONE_REQUIRED` when missing. |
| FR-PROF-03 | A user can request account deletion. | S | Allowed only when no booking is `PENDING_PAYMENT`, `CONFIRMED` or `IN_PROGRESS` and no unpaid earnings exist (BR-ACC-08); personal data anonymised; financial records retained. |
| FR-VEH-01 | A Driver can add a vehicle: make, model, year (optional), connector type(s), battery capacity kWh (optional), registration/plate number (optional), nickname. | M | Connector types from the enumeration in BR-CHG-03; at least one connector required. |
| FR-VEH-02 | A Driver can edit and delete their vehicles and mark one as default. | M | Deleting a vehicle referenced by a future booking is blocked; past bookings keep a snapshot. |
| FR-VEH-03 | A Driver can hold up to 10 vehicles. | S | 11th returns 422. |
| FR-VEH-04 | The vehicle plate number is visible to a Host only for a confirmed booking on their charger. | M | Not present in any public or pre-booking API response. |

### 5.3 Host onboarding (HOST)

| ID | Requirement | Pri | Acceptance criteria |
|---|---|---|---|
| FR-HOST-01 | A verified user can start Host onboarding from their account. | M | Requires `ACTIVE` status and phone number. |
| FR-HOST-02 | Onboarding collects: display name for hosting, short bio (optional), payout account details (account holder name, bank name, account number, bank routing code), and acceptance of Host Terms. | M | Payout account number stored encrypted at rest and shown masked (last 4 digits) everywhere. |
| FR-HOST-03 | On completion the user gains the Host capability and can create chargers. | M | `hostProfile.status = ACTIVE`; the user keeps Driver capability. *Implemented (Prompt 10) as statuses DRAFT → SUBMITTED → UNDER_REVIEW → VERIFIED/REJECTED (+ SUSPENDED); the HOST role is added when onboarding starts and listing chargers requires VERIFIED.* |
| FR-HOST-04 | A Host can update host profile and payout details. | M | Change of payout details is recorded in the audit log and triggers an email notification. |
| FR-HOST-05 | Admin can suspend Host capability without suspending the user's Driver capability. | S | Suspended Host's chargers become non-discoverable (BR-CHG-08). |

### 5.4 Charger registration (CHG)

| ID | Requirement | Pri | Acceptance criteria |
|---|---|---|---|
| FR-CHG-01 | A Host can create a charger listing as a draft. | M | Status `DRAFT`; not visible to anyone except the Host and Admin. |
| FR-CHG-02 | Listing fields: title (5–100 chars), description (≤ 2000 chars), charger type (AC/DC), connector type(s), max power kW (0.1–350), tethered cable yes/no, parking type (driveway, garage, street, car park), access instructions (≤ 1000 chars, private), house rules (≤ 1000 chars), amenities (from a fixed list). | M | Field validation enforced in the backend with field-level errors. |
| FR-CHG-03 | Location: full address (line 1, line 2, city, state/region, postal code, country) and latitude/longitude. Host confirms the pin on a map. | M | Coordinates in valid range; exact address is private (BR-PRIV-*). |
| FR-CHG-04 | Pricing: hourly rate and optional minimum booking price in the platform currency. | M | Hourly rate 0.01–100000.00 with 2 decimals; stored as DECIMAL; BR-PAY-01. |
| FR-CHG-05 | Photos: 1 to 8 images, JPEG/PNG/WebP, ≤ 5 MB each. At least 1 photo required to submit. | M | File type validated by content, not only extension; stored outside the web root; EXIF location stripped. |
| FR-CHG-06 | A Host can submit a draft for approval. | M | Requires all mandatory fields, ≥ 1 photo and ≥ 1 weekly availability window; status → `SUBMITTED`. |
| FR-CHG-07 | A Host can edit a listing. Edits to material fields of an approved listing require re-approval (BR-CHG-05). | M | Non-material edits apply immediately. |
| FR-CHG-08 | A Host can unpublish (pause) and republish an approved listing. | M | Unpublished listings are not discoverable; existing confirmed bookings are not affected. |
| FR-CHG-09 | A Host can delete a listing that has no future active bookings. | M | Soft delete; historical bookings and reviews remain. |
| FR-CHG-10 | A Host can view all their listings with status and rejection reason. | M | – |

### 5.5 Charger approval (APPR)

| ID | Requirement | Pri | Acceptance criteria |
|---|---|---|---|
| FR-APPR-01 | Admin sees a queue of `SUBMITTED` / `UNDER_REVIEW` chargers, oldest first. | M | Paginated; shows host, location, submission time. |
| FR-APPR-02 | Admin can view the full listing including private address and photos. | M | – |
| FR-APPR-03 | Admin can approve a listing. | M | Status → `APPROVED`, `published = true`; Host notified by email; audit log entry. |
| FR-APPR-04 | Admin can reject a listing with a mandatory reason (10–1000 chars). | M | Status → `REJECTED`; Host notified with reason; Host can edit and resubmit. |
| FR-APPR-05 | Admin can suspend an approved listing with a reason. | M | Status → `SUSPENDED`; not discoverable; Admin decides whether future bookings are cancelled (with full refunds) or kept. |
| FR-APPR-06 | Admin can reinstate a suspended listing. | S | Status → `APPROVED`. |

### 5.6 Discovery and map search (SRCH)

| ID | Requirement | Pri | Acceptance criteria |
|---|---|---|---|
| FR-SRCH-01 | Anyone (including visitors) can search chargers by location. Location input: browser geolocation, or a typed place/address that is geocoded, or panning the map. | M | Only discoverable chargers (BR-CHG-07) are returned. |
| FR-SRCH-02 | Search radius default 10 km, configurable 1–50 km. | M | Results outside the radius are excluded; distance in km to 1 decimal is returned. |
| FR-SRCH-03 | Filters: connector type, minimum power kW, AC/DC, maximum hourly rate, minimum rating, amenities, and availability for a date + start time + duration. | M | Availability filter returns only chargers with that slot free (same validation as booking). |
| FR-SRCH-04 | Sort by distance (default), price ascending, rating descending. | M | – |
| FR-SRCH-05 | Results shown both as a list and as map markers; selecting a marker highlights the card and vice versa. | M | Markers use approximate coordinates (BR-PRIV-02). |
| FR-SRCH-06 | Map viewport search: searching within the visible map bounds when the user pans/zooms and clicks "Search this area". | M | Bounding box query; maximum 200 results per request. |
| FR-SRCH-07 | Results are paginated (default 20 per page). | M | – |
| FR-SRCH-08 | Logged-in Drivers can filter by "compatible with my vehicle". | S | Uses the connector types of the selected vehicle. |

### 5.7 Charger details (DET)

| ID | Requirement | Pri | Acceptance criteria |
|---|---|---|---|
| FR-DET-01 | Details page shows title, photos, description, charger type, connectors, power, tethered cable, parking type, amenities, house rules, hourly rate, minimum price, average rating, review count, host display name and host "member since". | M | Never shows exact address, access instructions, house number or host phone before confirmation. |
| FR-DET-02 | Shows approximate location on a map (area circle) and locality (city / neighbourhood / postal district). | M | BR-PRIV-02. |
| FR-DET-03 | Shows an availability calendar: user picks a date and sees bookable start times in 30-minute steps for the next 30 days. | M | Slots computed by backend. |
| FR-DET-04 | Shows a live price quote for the selected slot, calculated by the backend. | M | Quote = BR-PAY-02; frontend never computes the payable amount. |
| FR-DET-05 | Shows the cancellation policy summary. | M | Text reflects current configured thresholds. |
| FR-DET-06 | Shows the latest reviews (paginated, 10 per page). | M | Hidden reviews excluded. |
| FR-DET-07 | Non-discoverable listings return 404 to the public (Host and Admin can still view their own / all). | M | – |

### 5.8 Availability management (AVL)

| ID | Requirement | Pri | Acceptance criteria |
|---|---|---|---|
| FR-AVL-01 | A Host defines a weekly schedule per charger: for each day of week, zero or more time windows (start–end, 30-minute granularity). | M | Windows on the same day must not overlap; end > start; "00:00–24:00" allowed for all day. |
| FR-AVL-02 | A Host can block date-time ranges (holidays, maintenance). | M | Blocks cannot overlap confirmed bookings unless the Host cancels those bookings first (BR-AVL-05). |
| FR-AVL-03 | Each charger has a time zone (default Asia/Kolkata; editable by the Host and by an Admin). All availability is interpreted in that time zone. | M | Stored as IANA zone id; bookings stored in UTC. |
| FR-AVL-04 | The Host sees a calendar of bookings and blocks per charger. | M | – |
| FR-AVL-05 | Changing the weekly schedule never cancels existing bookings. | M | Existing bookings outside the new schedule stay valid and are flagged to the Host. |

### 5.9 Booking (BOOK)

| ID | Requirement | Pri | Acceptance criteria |
|---|---|---|---|
| FR-BOOK-01 | A verified Driver selects charger, vehicle, date, start time and duration, and requests a quote. | M | Duration 30 min to 12 h in 30-minute steps (BR-BOOK-02). |
| FR-BOOK-02 | Backend validates: charger discoverable; Driver ≠ Host of the charger; vehicle belongs to Driver and has a compatible connector; slot inside availability, not blocked, not overlapping any active booking; start ≥ now + 30 min; start ≤ now + 30 days. | M | Each failure returns a specific error code (see business-rules §Booking). |
| FR-BOOK-03 | On "Book and pay", the backend creates the booking in `PENDING_PAYMENT`, locks the price, and holds the slot for 10 minutes. | M | Overlapping concurrent requests: exactly one succeeds; others get 409 `SLOT_UNAVAILABLE` (BR-BOOK-05). |
| FR-BOOK-04 | Unpaid holds expire automatically after 10 minutes. | M | Status → `EXPIRED`; slot freed; a scheduled job runs at least every minute. |
| FR-BOOK-05 | After verified payment the booking becomes `CONFIRMED`; Driver and Host receive confirmation emails. | M | Confirmation includes booking reference, exact address and access instructions (Driver only). |
| FR-BOOK-06 | A Driver can view upcoming, past and cancelled bookings. | M | – |
| FR-BOOK-07 | A Host can view bookings for their chargers, filtered by charger and status. | M | Host sees Driver first name, phone (confirmed bookings only), vehicle make/model/plate. |
| FR-BOOK-08 | Each booking has a unique human-readable reference, e.g. `EVS-7K3Q9P`. | M | Unique, non-sequential. |
| FR-BOOK-09 | A Driver may have at most 3 bookings in `PENDING_PAYMENT` at once. | S | Prevents slot hoarding. |

### 5.10 Payment (PAY)

| ID | Requirement | Pri | Acceptance criteria |
|---|---|---|---|
| FR-PAY-01 | Payment is taken through one hosted payment provider (selected in the payment phase; Stripe or Razorpay). Card/UPI data never touches EVShare servers. | M | No PAN/CVV stored or logged. |
| FR-PAY-02 | The payable amount is the booking's locked total calculated by the backend. | M | Provider order/intent amount equals the stored booking total; any mismatch is rejected. |
| FR-PAY-03 | Booking is confirmed only after (a) server-side verification of the provider's payment signature/response, or (b) a signed webhook whose signature is verified. | M | A redirect/query parameter alone never confirms a booking. |
| FR-PAY-04 | Webhook processing is idempotent. | M | The same event id processed twice produces one state change and one ledger entry. |
| FR-PAY-05 | If payment succeeds after the hold expired: confirm if the slot is still free; otherwise refund in full automatically and notify the Driver. | M | BR-PAY-07. |
| FR-PAY-06 | Every money movement creates a `payment_transaction` record (type PAYMENT, REFUND; status; provider reference; amount; currency; timestamps). | M | Ledger sums reconcile with booking totals. |
| FR-PAY-07 | Payment failure leaves the booking `PENDING_PAYMENT` until expiry; the Driver can retry within the hold. | M | – |
| FR-PAY-08 | The Driver gets a receipt (in app and by email) showing amount, date, booking reference, and payment reference. | M | – |

### 5.11 Cancellation and refunds (CANC, REF)

| ID | Requirement | Pri | Acceptance criteria |
|---|---|---|---|
| FR-CANC-01 | A Driver can cancel a `CONFIRMED` booking before its start time. | M | Refund per BR-CANC-01; status `CANCELLED`, then `REFUND_PENDING` / `REFUNDED` when money is returned. |
| FR-CANC-02 | A Driver can cancel a `PENDING_PAYMENT` booking at any time. | M | Status `CANCELLED`; no charge. |
| FR-CANC-03 | A Host can cancel a `CONFIRMED` booking before its start time with a reason. | M | Full refund (BR-CANC-03); status `CANCELLED` (by host), then `REFUND_PENDING` / `REFUNDED`; Host cancellation counter incremented. |
| FR-CANC-04 | Admin can cancel any non-final booking with a reason and choose full or partial refund. | M | Status `CANCELLED` (by admin); audit log. |
| FR-CANC-05 | Before confirming a cancellation, the user sees the exact refund amount calculated by the backend. | M | Preview endpoint; amount equals what is refunded. |
| FR-REF-01 | Refunds are issued through the payment provider to the original payment method. | M | Refund transaction recorded `PENDING` → `SUCCEEDED`/`FAILED` from verified provider response or webhook. |
| FR-REF-02 | Failed refunds are visible to Admin for retry. | M | Admin "retry refund" action; idempotency key prevents duplicate refunds. |
| FR-REF-03 | Total refunded for a booking can never exceed the amount paid. | M | Enforced in the service and checked in tests. |

### 5.12 Charging session completion (SESS)

| ID | Requirement | Pri | Acceptance criteria |
|---|---|---|---|
| FR-SESS-01 | A Driver can check in from 15 minutes before start until the booking end time. | M | Status `CONFIRMED` → `IN_PROGRESS`; check-in time recorded. |
| FR-SESS-02 | A Host can also mark the Driver as arrived (check in on their behalf). | S | Same transition; actor recorded. |
| FR-SESS-03 | Driver or Host can mark the session complete. | M | Status → `COMPLETED`; completion time recorded. Early completion does not change the price. |
| FR-SESS-04 | Sessions still `IN_PROGRESS` are auto-completed 60 minutes after the booking end. | M | Scheduled job. |
| FR-SESS-05 | Bookings still `CONFIRMED` (no check-in) at the booking end time become `COMPLETED` without a check-in (no-show). | M | No refund (BR-CANC-05); Host earns as if completed. |
| FR-SESS-06 | Optional: Driver may record start/end battery % and Host may record meter kWh for information only. | S | Informational; never used for pricing in MVP. |
| FR-SESS-07 | Driver can report an issue (charger not working, access blocked, other) from check-in window start until 48 h after booking end. | M | Creates an issue in `OPEN`; earnings for that booking are frozen until resolved (BR-EARN-04). |

### 5.13 Reviews (REV)

| ID | Requirement | Pri | Acceptance criteria |
|---|---|---|---|
| FR-REV-01 | A Driver can review a charger for a `COMPLETED` booking within 14 days after completion. | M | One review per booking; rating 1–5 integer; comment 0–1000 chars. |
| FR-REV-02 | A Driver can edit their review within 48 h of posting. | S | – |
| FR-REV-03 | Charger average rating and count are updated when a review is created, edited or hidden. | M | Average to 1 decimal place; hidden reviews excluded. |
| FR-REV-04 | Users can report a review as inappropriate. | S | Appears in Admin moderation queue. |
| FR-REV-05 | Admin can hide/unhide a review with a reason. | M | Audit log. |

### 5.14 Host earnings (EARN)

| ID | Requirement | Pri | Acceptance criteria |
|---|---|---|---|
| FR-EARN-01 | For each confirmed booking an earnings entry is created from the verified payment: gross, commission (rate snapshot), net. | M | Calculated with BigDecimal per BR-EARN-01. |
| FR-EARN-02 | Earnings states: `PENDING` (booking not finished) → `AVAILABLE` (hold period passed after completion/no-show, no open issue) → `PAID_OUT`; or `REVERSED` (fully refunded) / `ADJUSTED` (partial refund). | M | Transitions only via booking/refund events or Admin payout. |
| FR-EARN-03 | Host earnings dashboard: totals for pending, available, paid out; per-booking list; date-range filter; per-charger breakdown. | M | Totals equal the sum of entries. |
| FR-EARN-04 | Admin records a payout to a Host for a set of `AVAILABLE` entries with payout reference and date. | M | Entries → `PAID_OUT`; Host notified; audit log. |
| FR-EARN-05 | Host can export their earnings list as CSV. | S | – |

### 5.15 Admin management (ADM)

| ID | Requirement | Pri | Acceptance criteria |
|---|---|---|---|
| FR-ADM-01 | Dashboard: counts of users, hosts, chargers by status, bookings by status, GMV and platform commission for a date range. | M | Figures derived from database, not cached constants. |
| FR-ADM-02 | User management: search, view, suspend (with reason), reactivate, view a user's bookings and listings. | M | Suspension cancels the user's future bookings as Driver with full refund and per BR-ACC-07 as Host. |
| FR-ADM-03 | Charger management: approval queue (FR-APPR), search all chargers, suspend/reinstate. | M | – |
| FR-ADM-04 | Booking management: search by reference/user/charger/status/date, view details and payment history, cancel with full/partial refund. | M | – |
| FR-ADM-05 | Issue management: list open issues, resolve with outcome (no action, partial refund, full refund) and note. | M | Refund uses FR-REF flow; earnings adjusted. |
| FR-ADM-06 | Review moderation (FR-REV-05). | M | – |
| FR-ADM-07 | Payout management (FR-EARN-04) and list of failed refunds (FR-REF-02). | M | – |
| FR-ADM-08 | Platform settings: commission %, cancellation thresholds and percentages, hold period days, booking hold minutes, search radius limits. | M | Changes apply to new bookings only; previous values are snapshotted on existing bookings. |
| FR-ADM-09 | Admin user management: an Admin can create another Admin account. | S | – |
| FR-ADM-10 | Audit log of all Admin actions and sensitive user actions (payout detail changes, role changes). | M | Who, what, when, target, before/after summary; read-only. |

### 5.16 Notifications (NOTIF)

| ID | Requirement | Pri | Acceptance criteria |
|---|---|---|---|
| FR-NOTIF-01 | Transactional emails: verification, password reset, booking confirmed (Driver, Host), booking cancelled (both), refund issued, charger approved/rejected/suspended, payout recorded, issue resolved. | M | Sent asynchronously; failure to send never rolls back the business transaction. |
| FR-NOTIF-02 | In-app notification list. | S | – |

## 6. Non-functional requirements

| ID | Category | Requirement | Measure / test |
|---|---|---|---|
| NFR-01 | Security | Passwords hashed with BCrypt (cost ≥ 10) or Argon2. | Unit test on hashing config. |
| NFR-02 | Security | All traffic over HTTPS in production; HSTS enabled. | Deployment checklist. |
| NFR-03 | Security | Protection against OWASP Top 10: parameterised queries (JPA), output encoding, CSRF protection or stateless tokens with SameSite cookies, strict CORS allow-list. | Security tests; dependency scan. |
| NFR-04 | Security | Authorisation checked server-side on every request, including object ownership (no IDOR). | Integration tests per role. |
| NFR-05 | Security | Secrets (DB password, JWT secret, payment keys, webhook secrets, SMTP) only from environment variables; `.env` never committed. | Repo scan; `.env.example` contains placeholders only. |
| NFR-06 | Security | Rate limiting on auth endpoints (login, register, reset) and quote endpoint. | Exceeding limit returns 429. |
| NFR-07 | Privacy | Exact addresses, access instructions, phone numbers and plate numbers exposed only per BR-PRIV rules. | API contract tests check absence of fields. |
| NFR-08 | Privacy | Payout account numbers encrypted at rest (AES-256-GCM) with key from environment. | Unit test; DB inspection shows ciphertext. |
| NFR-09 | Privacy | Personal data can be exported and anonymised on deletion; financial records retained for the legal period (configurable, default 8 years). | – |
| NFR-10 | Data integrity | All money as `BigDecimal` (Java) and `DECIMAL(12,2)` (MySQL); rounding `HALF_UP` to 2 decimals; percentages `DECIMAL(5,2)`. | Unit tests on calculation edge values. |
| NFR-11 | Data integrity | Overlapping bookings impossible under concurrency. | Concurrency integration test with ≥ 10 parallel requests for the same slot: exactly 1 succeeds. |
| NFR-12 | Data integrity | All timestamps stored in UTC; displayed in the charger's time zone with the zone shown. | DST transition tests. |
| NFR-13 | Performance | Search API p95 < 800 ms and booking create p95 < 500 ms with 10,000 chargers and 100 concurrent users on a 2 vCPU / 4 GB server. | Load test before launch. |
| NFR-14 | Performance | Frontend initial load (gzipped JS) < 300 KB excluding map tiles; Lighthouse performance ≥ 80 on mobile. | Build report. |
| NFR-15 | Availability | Target 99.5% monthly uptime for MVP. Scheduled jobs are safe to run again after a restart (idempotent). | – |
| NFR-16 | Reliability | Daily database backups retained 14 days; restore procedure documented and tested. | – |
| NFR-17 | Usability | Responsive UI from 360 px to 1920 px width; core flows usable on mobile browsers. | Manual test matrix. |
| NFR-18 | Accessibility | WCAG 2.1 AA for core flows (search, details, booking, payment, cancellation). | Automated axe checks + manual keyboard test. |
| NFR-19 | Portability | Application runs on Windows, Linux and macOS without code changes (Java/Node cross-platform APIs, Maven Wrapper, npm lockfile, `.env` config). | CI or manual run on at least two OSes. |
| NFR-20 | Maintainability | Backend layered (controller → service → repository); DB schema changes through versioned migrations; dependency versions pinned. | Code review. |
| NFR-21 | Testability | Backend service layer unit-test coverage ≥ 80% for booking, payment, cancellation, earnings; integration tests for every API endpoint's happy path and main error paths. | Coverage report. |
| NFR-22 | Observability | Structured logs with request id; no secrets, tokens, card data or full addresses in logs; health endpoint. | Log review. |
| NFR-23 | Localisation | Single platform currency configured by environment (default INR; ISO 4217 code), dates/times formatted per browser locale. Multi-currency is future (FE-13). | – |
| NFR-24 | Compliance | Terms, Privacy Policy and Host Terms versions accepted are recorded with timestamp. | – |
| NFR-25 | API | REST JSON API, versioned under `/api/v1`, consistent error body `{code, message, fieldErrors[]}`; OpenAPI documentation generated. | – |

## 7. Assumptions and open questions

| # | Item | Current assumption |
|---|---|---|
| Q1 | Launch country and currency | **Decided:** India, INR (configurable). See architecture AD-09. |
| Q2 | Payment provider | **Decided:** Razorpay, behind a provider-neutral interface. See architecture AD-08. |
| Q3 | Commission on top or deducted | Deducted from Host price (as on reference site). Driver pays the listed price. |
| Q4 | Taxes (GST/VAT) on commission or bookings | **Decided for MVP:** out of scope, amounts tax-inclusive. Review with an accountant before public launch. |
| Q5 | Map and geocoding provider | **Decided:** Leaflet + configurable OSM-compatible tiles; backend-proxied Nominatim-compatible geocoding. See architecture AD-07. |
| Q6 | Host identity verification | Manual Admin review of listings in MVP; KYC future (FE-05). |
| Q7 | Booking mode | Instant booking only in MVP. |
