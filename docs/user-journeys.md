# EVShare – User Journeys

| Item | Value |
|---|---|
| Document status | Draft v1.0 (Phase 0 – business analysis) |
| Date | 2026-12-06 |
| Related | [business-requirements.md](business-requirements.md), [business-rules.md](business-rules.md) |

Each journey lists the actor, preconditions, main flow, alternative/error flows, and the end state. References in brackets point to functional requirements (`FR-…`) and business rules (`BR-…`). Every numbered step is intended to be testable as an end-to-end scenario.

## Roles at a glance

| Role | Goal | Key journeys |
|---|---|---|
| Visitor | See whether charging is available nearby before signing up. | J06, J07, J08 |
| EV Driver | Find a compatible charger near home/work, book a time, pay, charge, and review. | J01–J03, J06–J14 |
| Charger Host | Earn money from an idle home charger with control over when it is used. | J01, J04, J05, J09, J11–J13, J15 |
| Admin | Keep the marketplace safe and trustworthy; resolve problems; manage money flows. | J16–J21 |

---

## J01 – Registration and email verification (all users)

**Preconditions:** Visitor is not signed in.

1. Visitor clicks **Sign up**, enters full name, email, password, ticks Terms and Privacy Policy. [FR-AUTH-01]
2. System validates input (BR-ACC-01, BR-ACC-02), creates the account in `PENDING_VERIFICATION`, records accepted terms versions, sends a verification email. [FR-AUTH-02, NFR-24]
3. User sees "Check your email". They can browse but cannot book or list. [FR-AUTH-08]
4. User clicks the link → account `ACTIVE` → redirected to login or home with a success message.

**Alternative / error flows**
- A1 Email already registered → error "An account with this email already exists" with a link to login/reset.
- A2 Weak password → field-level error listing the rule.
- A3 Link expired (> 24 h) or already used → page offers "Resend verification email" (max 5/hour).

**End state:** Active user with Driver capability.

## J02 – Login, logout and password recovery

1. User enters email and password → authenticated; redirected to the page they came from. [FR-AUTH-03]
2. User clicks **Log out** → session invalidated. [FR-AUTH-05]

**Password recovery**
1. User clicks **Forgot password**, enters email → always sees "If an account exists, we sent a link". [FR-AUTH-06]
2. User opens link (valid 30 min), sets new password → all sessions invalidated → logs in.

**Alternative / error flows**
- A1 Wrong credentials → generic "Invalid email or password".
- A2 5 consecutive failures → "Too many attempts, try again in 15 minutes". [BR-ACC-06]
- A3 Suspended account → "Your account is suspended. Contact support." [FR-AUTH-09]

## J03 – Driver profile and vehicle management

**Preconditions:** Logged in.

1. Driver opens **Profile**, edits name, phone, city, photo; saves. [FR-PROF-01]
2. Driver opens **My vehicles** → **Add vehicle**: make, model, year, connector type(s), battery capacity, plate (optional), nickname. [FR-VEH-01]
3. Driver marks one vehicle as default. [FR-VEH-02]
4. Driver edits or deletes a vehicle.

**Alternative / error flows**
- A1 Delete a vehicle used by a future booking → blocked with message naming the booking. [E13]
- A2 Invalid phone format → field error.
- A3 More than 10 vehicles → error. [FR-VEH-03]

**End state:** Driver has ≥ 1 vehicle and a phone number, so they can book.

## J04 – Host onboarding

**Preconditions:** Active, verified user with phone number.

1. User clicks **Become a host** (header/menu). [FR-HOST-01]
2. Step 1 – Host profile: display name, short bio.
3. Step 2 – Payout details: account holder, bank name, account number, routing code (shown masked after save). [FR-HOST-02, NFR-08]
4. Step 3 – Read and accept Host Terms (responsibilities: safe, working, compliant charger; safe parking area; tax obligations).
5. System grants Host capability; user lands on **Host dashboard** with "Add your first charger". [FR-HOST-03]

**Alternative / error flows**
- A1 Phone missing → prompted to add phone first. [FR-PROF-02]
- A2 User leaves midway → progress saved; onboarding resumes at the incomplete step.

**End state:** User is both Driver and Host; can switch between "Driving" and "Hosting" views.

## J05 – Charger registration and submission for approval (Host)

**Preconditions:** Host onboarding complete.

1. Host clicks **Add charger** → listing wizard creates a `DRAFT`. [FR-CHG-01]
2. **Basics:** title, description, charger type (AC/DC), connectors, power kW, tethered cable, parking type. [FR-CHG-02]
3. **Location:** enters address; map shows a pin the Host can drag to the exact parking spot; Host enters access instructions (private). Info box explains that Drivers see only the approximate area until booking. [FR-CHG-03, BR-PRIV-01/02]
4. **Photos:** uploads 1–8 photos; warned not to show house numbers. [FR-CHG-05, BR-PRIV-05]
5. **Rules & amenities:** house rules, amenities checklist.
6. **Pricing:** hourly rate, optional minimum price. Preview shows example totals and the Host's estimated net after commission (e.g. "2 h booking: Driver pays ₹160.00, you earn ₹140.80"). [FR-CHG-04, BR-PAY-02, BR-EARN-01]
7. **Availability:** weekly schedule and optional blocked dates. [FR-AVL-01/02]
8. **Review & submit** → status `SUBMITTED` (admin moves it to `UNDER_REVIEW`); Host sees "Under review" and gets an email. [FR-CHG-06]

**Alternative / error flows**
- A1 Missing mandatory field/photo/availability → submit disabled; backend returns field errors if called. [BR-CHG-04]
- A2 Host saves and leaves → draft kept.
- A3 Listing limit reached (20) → error. [BR-CHG-08]

**End state:** Charger awaiting Admin approval.

## J06 – Charger discovery and map-based search (Visitor / Driver)

1. User opens **Find a charger**. Browser asks for location; if allowed, map centres on user; else default city centre. [FR-SRCH-01, E28]
2. User may type a place/address in the search bar → map recentres.
3. System shows discoverable chargers within 10 km as area markers and as a list with photo, title, locality, distance, connector icons, power, hourly price, rating. [FR-SRCH-02/05, BR-CHG-07]
4. User applies filters: connector, min power, AC/DC, max price, min rating, amenities, and "Available on [date] from [time] for [duration]". [FR-SRCH-03]
5. User changes sort (distance / price / rating). [FR-SRCH-04]
6. User pans/zooms → **Search this area** button → results for visible bounds. [FR-SRCH-06]
7. Hover/select a card highlights the marker and vice versa; clicking opens details (J07).

**Alternative / error flows**
- A1 No results → message with suggestions (increase radius, remove filters).
- A2 Logged-in Driver toggles "Compatible with my vehicle". [FR-SRCH-08]

## J07 – Charger details

1. Page shows gallery, title, locality, approximate-area map, specs, amenities, house rules, price, rating and reviews, host display name and "member since", cancellation policy summary. [FR-DET-01/02/05/06]
2. Driver selects a date (next 30 days) → backend returns available start times in 30-min steps. [FR-DET-03]
3. Driver selects start time and duration → backend returns the price quote. [FR-DET-04]
4. Driver clicks **Book** → J08.

**Alternative / error flows**
- A1 Listing not discoverable (paused, suspended, deleted) → 404 page with link back to search. [FR-DET-07]
- A2 Visitor clicks **Book** → login/sign-up, then returns to the same slot.
- A3 User is the Host of this charger → Book button replaced by "This is your charger – Manage listing". [BR-BOOK-03]

## J08 – Booking and payment (Driver)

**Preconditions:** Active, verified Driver with phone number and ≥ 1 compatible vehicle.

1. Booking summary page: charger, date, start–end in charger's local time (zone shown), duration, vehicle selector (default vehicle preselected, incompatible ones disabled), price breakdown, cancellation policy. [FR-BOOK-01, BR-BOOK-04]
2. Driver clicks **Book and pay**. Backend validates (BR-AVL-03, BR-BOOK-02..07), locks the charger, creates booking `PENDING_PAYMENT` with locked price, holds slot 10 minutes, creates a provider payment order for the exact total. [FR-BOOK-02/03, FR-PAY-02]
3. Driver sees a countdown and the provider's hosted checkout; pays.
4. Backend verifies payment (signature/server call or signed webhook), records `PAYMENT` transaction, sets booking `CONFIRMED`, creates Host earnings entry `PENDING`. [FR-PAY-03/06, BR-EARN-02]
5. Driver sees confirmation page with booking reference, **exact address, map pin, access instructions, Host phone**, check-in window, and receipt. Emails sent to Driver and Host. [FR-BOOK-05, FR-PAY-08, BR-PRIV-01]

**Alternative / error flows**
- A1 Slot taken meanwhile → `SLOT_UNAVAILABLE`, slots refreshed. [E01, E33]
- A2 Payment fails → error shown; Driver can retry within hold. [FR-PAY-07]
- A3 Hold expires → booking `EXPIRED`, Driver must start again; late payment handled by BR-PAY-07. [E03]
- A4 Driver closes window after paying → webhook confirms; email arrives. [E06]
- A5 Driver has 3 pending bookings → `TOO_MANY_PENDING`.
- A6 Double click → idempotency key returns same booking. [E35]

**End state:** `CONFIRMED` booking; Host sees it in their bookings calendar.

## J09 – Availability management (Host)

1. Host opens charger → **Availability**. Calendar shows weekly windows, blocks and bookings. [FR-AVL-04]
2. Host edits weekly windows (e.g. Mon–Fri 09:00–17:00, Sat 00:00–24:00). [FR-AVL-01]
3. Host adds a block (e.g. 20–27 Dec, holiday). [FR-AVL-02]
4. New windows/blocks affect slot results immediately.

**Alternative / error flows**
- A1 Overlapping windows on same day → validation error.
- A2 Block overlaps a confirmed booking → `BLOCK_OVERLAPS_BOOKING`, with a link to the booking to cancel it. [BR-AVL-05, E09]
- A3 New schedule excludes an existing booking → saved; warning lists affected bookings, which remain valid. [FR-AVL-05, E08]

## J10 – Cancellation by Driver

1. Driver opens booking → **Cancel booking**.
2. System shows refund preview from backend: e.g. "Cancelling now (30 h before start): refund ₹160.00 (100%)". [FR-CANC-05, BR-CANC-01]
3. Driver confirms with optional reason → booking `CANCELLED` (then `REFUND_PENDING` / `REFUNDED`); refund initiated; slot freed; emails to Driver and Host. [FR-CANC-01, FR-REF-01]
4. Refund status shown as Pending → Refunded when provider confirms. [BR-REF-03]

**Alternative / error flows**
- A1 After start time → Cancel not available; Driver may report an issue (J14).
- A2 `PENDING_PAYMENT` booking → cancelled with no charge. [FR-CANC-02]
- A3 Refund fails → shown as "Refund processing – our team is on it"; Admin queue. [E17]

## J11 – Cancellation by Host

1. Host opens booking → **Cancel booking**, must enter a reason.
2. Warning: "The driver will get a full refund. Cancellations affect your standing." [BR-CANC-03]
3. Confirm → `CANCELLED` (by host); 100% refund; Host earnings entry `REVERSED`; Driver notified with suggestion to search nearby chargers.

## J12 – Charging session check-in and completion (Driver & Host, no smart hardware)

1. From 15 minutes before start, the Driver's booking shows **I've arrived – start session**. [FR-SESS-01, BR-SESS-01]
2. Driver taps it (or Host taps **Driver arrived**) → `IN_PROGRESS`. [FR-SESS-02]
3. Optional: Driver enters starting battery %; Host may enter meter reading (informational). [FR-SESS-06, BR-SESS-05]
4. Driver (or Host) taps **End session** → `COMPLETED`. [FR-SESS-03]
5. Driver is prompted to leave a review (J13). Host earnings entry stays `PENDING` until hold period passes → `AVAILABLE`. [BR-EARN-03]

**Alternative / error flows**
- A1 Nobody ends session → auto-complete at end + 60 min. [FR-SESS-04, E21]
- A2 No check-in by booking end → `COMPLETED` without check-in (no-show); Driver notified; no refund. [FR-SESS-05, BR-CANC-05, E20]
- A3 Charger not working / access blocked → Driver reports issue (J14). [E19]

## J13 – Reviews

1. After completion, Driver sees **Rate your charging experience** on the booking and receives an email.
2. Driver gives 1–5 stars and optional comment → posted; charger rating recalculated. [FR-REV-01/03]
3. Driver can edit within 48 h. [FR-REV-02]
4. Other users see the review on the charger page; anyone logged in can **Report** it. [FR-REV-04]

**Alternative / error flows**
- A1 After 14 days, or booking was cancelled/no-show → review not allowed. [BR-REV-01, E23]

## J14 – Issue reporting and refund resolution

1. Driver opens booking → **Report a problem** (allowed from check-in window start until 48 h after end). Selects type: charger not working, could not access, host cancelled on arrival, overstay by previous driver, other; adds description. [FR-SESS-07]
2. Issue `OPEN`; Host notified; Host earnings for that booking frozen. [BR-EARN-04]
3. Admin resolves (J19); Driver and Host notified of outcome.

## J15 – Host earnings and payouts

1. Host opens **Earnings**: cards for Pending, Available, Paid out totals. [FR-EARN-03]
2. Table per booking: date, charger, reference, gross, commission, net, status; filters by date range and charger.
3. Host sees payout history with dates and references. [FR-EARN-04]
4. Host exports CSV. [FR-EARN-05]

**Example:** Booking total ₹160.00, commission 12% → commission ₹19.20, Host net ₹140.80. Driver cancels at 10 h before start → 50% refund ₹80.00 → retained ₹80.00 → Host net ₹70.40, commission ₹9.60. [BR-EARN-01, BR-REF-04]

## J16 – Admin login and dashboard

1. Admin logs in (same login page; Admin console visible only to Admins). [FR-AUTH-10]
2. Dashboard shows users, hosts, chargers by status, pending approvals count, bookings by status, GMV and commission for the selected date range, open issues, failed refunds. [FR-ADM-01]

## J17 – Charger approval (Admin)

1. Admin opens **Approvals** queue (oldest first). [FR-APPR-01]
2. Opens listing: all fields, exact address on map, photos, host info and history. [FR-APPR-02]
3. Checks: photos show a real charger, no house numbers visible, specs plausible, address matches pin, content appropriate.
4. **Approve** → charger `APPROVED`, published, discoverable; Host emailed. [FR-APPR-03]
5. Or **Reject** with reason → `REJECTED`; Host emailed; Host edits and resubmits (J05 step 8). [FR-APPR-04]
6. Later, Admin can **Suspend** an approved charger with reason, choosing whether to cancel future bookings with full refund. [FR-APPR-05, BR-CANC-06]

## J18 – User management (Admin)

1. Admin searches users by name/email/phone. [FR-ADM-02]
2. Views profile, roles, bookings, listings, cancellation counts, issues.
3. **Suspend** with reason → user cannot log in; Driver's future bookings cancelled with full refund; Host handling per BR-ACC-07. Audit logged.
4. **Reactivate** a suspended user.

## J19 – Booking, issue and refund management (Admin)

1. Admin searches bookings by reference, user, charger, status, date. [FR-ADM-04]
2. Views booking timeline (status changes, payments, refunds, check-in/out, issues).
3. Cancels a booking with reason and chosen refund amount (0–remaining). [FR-CANC-04, BR-REF-02]
4. Opens **Issues** queue → resolves with outcome: no action, partial refund, full refund, plus note. Earnings recalculated. [FR-ADM-05, BR-EARN-04]
5. Opens **Failed refunds** → retries. [FR-REF-02]

## J20 – Review moderation (Admin)

1. Admin opens reported reviews queue → hides or keeps with reason. [FR-REV-05]
2. Charger rating recalculated on hide/unhide.

## J21 – Payouts and platform settings (Admin)

1. Admin opens **Payouts**, filters Hosts with `AVAILABLE` earnings, selects entries, records payout (external reference, date) after paying the Host outside the system. [FR-EARN-04]
2. Entries → `PAID_OUT`; Host emailed.
3. Admin opens **Settings** → edits commission %, cancellation thresholds/percentages, hold period, payment hold minutes, search radius limits → saved with audit log; affects only new bookings. [FR-ADM-08, BR-ADM-02]

---

## Booking lifecycle (state diagram)

```
[create] → PENDING_PAYMENT ── hold expires ──► EXPIRED ── late payment, slot taken ──► REFUND_PENDING
                 │      │                         └────── late payment, slot free ───► CONFIRMED
                 │      └─ cancel (driver/admin) ─► CANCELLED
          verified payment
                 ▼
             CONFIRMED ── cancel before start ────► CANCELLED ── money to return ─► REFUND_PENDING → REFUNDED
                 │   └─── no check-in by end ─────► COMPLETED (no-show)
             check-in
                 ▼
            IN_PROGRESS ── end / auto-complete ───► COMPLETED
                 └──── problem reported ──► DISPUTED ◄──── COMPLETED
                                               └─► COMPLETED or REFUND_PENDING
```

## Charger lifecycle

```
DRAFT → SUBMITTED → UNDER_REVIEW → APPROVED → PUBLISHED ⇄ PAUSED   (Host publishes / pauses / resumes)
            ▲            │              │          │         │
            │            ▼              └──────────┴─────────┴──→ SUSPENDED (Admin) → APPROVED
          (edit)      REJECTED
APPROVED / PUBLISHED / PAUSED --material edit--> SUBMITTED
Any (no active bookings) → ARCHIVED (final)
```
