# Stage 15A – Digital ticketing

Fans buy tickets online without logging in, pay (mock Telebirr in dev, manual confirmation by the club in prod),
get QR tickets on the order page and as PDF, and gate staff scan them with a phone. After the match the director
settles the revenue: one TICKETS income and a PENDING stadium-share expense.

## 1. Database (Flyway `V11__ticketing.sql`)
| Change | Notes |
|---|---|
| `users.role` + `GATE` | gate staff of a club |
| `fixtures.ticket_sales_open` | open / close the sale per home fixture |
| `ticket_categories` | price, capacity, sold; `CHECK sold <= capacity`, `UNIQUE(fixture_id, name)` |
| `ticket_orders` | random 16-character order code; `PENDING_PAYMENT / PAID / EXPIRED / CANCELLED / REFUNDED`; expires after 15 min; also `category_id` (needed to give seats back) and `confirmed_by` (for alert d) |
| `tickets` | `ticket_code` = 128 random bits (32 hex); `VALID / USED / CANCELLED`; scanned_at, scanned_by, gate |
| `ticket_settlements` | once per fixture (`UNIQUE`), `CHECK net = gross - share`, INSERT ONLY |
| settings | `ticket_max_per_order` = 6, `ticket_max_per_phone` = 10 (admin/settings) |

Rights of the application user (`afterMigrateApplied.sql`):
* `ticket_categories`: UPDATE and DELETE.
* `ticket_orders`: UPDATE only on status and payment columns.
* `tickets`: UPDATE only on status, scanned_at, scanned_by and gate.
* `ticket_settlements`: insert only.
* Checked by `GrantsTest`.

Demo data `db/demo/V11_1`: `gate1` (Saint George) and `gate2` (Ethiopian Coffee), password `1234`.

## 2. How it works
* **Never oversold:** inside the order transaction, `UPDATE ticket_categories SET sold = sold + q WHERE id = ? AND sold + q <= capacity`.
  * The fixture row is also locked, so the per-phone limit cannot be beaten by sending two orders at the same moment.
  * The MySQL CHECK is the last guard.
* **Expiry:** `TicketExpiryScheduler` runs every minute and releases the seats of unpaid orders whose 15 minutes are over.
  * Each order changes with `... WHERE status = 'PENDING_PAYMENT' AND expires_at <= now`, so a second run, or two runs at once, release nothing twice.
  * An expired order cannot be paid.
* **Payment** goes through the existing `PaymentGateways`.
  * New interface `OnlineCheckout`.
  * `MockTelebirrGateway` and its test page `/tickets/mock-telebirr/{txn}` exist **only in the dev profile**.
    * The callback asks the gateway again: COMPLETED only for a succeeded transaction with the same amount.
    * It does not take over wages or expenses (`supports()` = false); tickets call it by name.
  * **Prod:** the fan pays outside the system. The director confirms with method and reference (*Orders waiting for payment*), through `ManualPaymentGateway`.
* **QR:**
  * Content: `EPLT1.<ticket code>.<HMAC-SHA256 signature, 16 bytes, base64url>`.
  * The secret comes from **`TICKET_QR_SECRET`**, at least 32 characters. The app does not start without it. Dev has a fixed default.
  * Forged or edited codes are rejected without a database query.
  * PNG is made by ZXing (`/tickets/order/{code}/ticket/{id}/qr.png`, `no-store`). The PDF uses OpenPDF, one A6 page per ticket. PDF texts are English because the built-in PDF fonts have no Ethiopic letters.
* **Scanning (`gate/scan`, role GATE):**
  * Check order: signature → ticket exists → home fixture of the gate's club → match is today → VALID.
  * `UPDATE tickets ... WHERE status = 'VALID'`: of two gates at the same moment, exactly one gets green.
  * Results: full-screen green "VALID – category", or red "Already used" (time and gate), wrong match, not today's match, cancelled, fake.
  * Camera: `static/js/vendor/jsQR.js` (jsQR 1.4.0, Apache-2.0, licence file next to it) plus `gate-scan.js`.
  * Manual code field as fallback.
  * The gate name is chosen at the start of the shift. There is a scanned counter.
  * `Permissions-Policy` is now `camera=(self)`.
* **Settlement** (after PLAYED, once, one transaction):
  * gross = PAID orders; share = gross × `stadiums.revenue_share_percent`.
  * Creates a TICKETS income (reference `TKT-FX-{id}`) through `IncomeService`, and a PENDING STADIUM expense through `ExpenseService`.
  * Saves `ticket_settlements` and sets `fixtures.attendance` = scanned tickets.
* **Postponed** (`FixtureService.postpone` → `FixturePostponedEvent`, same transaction):
  * Paid orders → REFUNDED and their tickets → CANCELLED.
  * Waiting orders → CANCELLED.
  * Seats are released and the sale is closed.
  * The refund list with name and phone is shown only on `director/ticketing/{id}`.
* **Rate limit:** `TicketRateLimiter`, in memory, 20 requests per minute per IP on buy, pay, find and order pages → 429.
* **Privacy:**
  * Buyer name and phone are never in the audit log or on public pages. The order page shows the phone masked.
  * Pending orders on the director page show the phone masked.
  * Full data appears only in the refund list.
  * Government and transparency pages show totals per fixture only.

## 3. Pages
* **Public:**
  * `/tickets` (on sale, price from–to, sold-out badge, *Find my tickets*)
  * `/tickets/fixture/{id}`
  * `/tickets/order/{code}` (QR codes, PDF)
* **Director:** `/director/ticketing`, `/director/ticketing/{fixtureId}`
  * Categories: total ≤ stadium capacity.
  * Open / close the sale.
  * Live sales, revenue, scanned count.
  * Manual confirmation, settlement, refunds.
  * Directors can now create GATE accounts on *Staff & Users*.
* **Gate:** `/gate/scan`.
* **Sidebar:** *Tickets* (everyone), *Ticketing* (director), *Scan Tickets* (gate).
* **Oversight:** *Ticket revenue per match* on `/transparency` and `/government/club-finance/{id}#tickets`.
* **Alerts (Stage 11 AlertService):**

| Code | Rule | Severity |
|---|---|---|
| TICKET_UNSETTLED | played more than 3 days ago, tickets sold, not settled | MEDIUM |
| TICKET_SCAN_OVERFLOW | scanned > sold | HIGH |
| TICKET_INCOME_MISMATCH | TICKETS income for `TKT-FX-{id}` (after reversals) ≠ settlement gross | MEDIUM |
| TICKET_MANUAL_CONFIRMATIONS | one user confirmed ≥ 10 payments within 30 minutes | MEDIUM |

The alert texts are English like the other twelve rules (they also go into the alert PDF). All 220 new UI texts are in both message files.

## 4. Tests (291 in total, all green with `mvn clean verify`)
* **`Stage15aTicketingTest` (MySQL):**
  * 20 threads buying the last 10 seats: exactly 10 succeed and sold = 10.
  * Stadium capacity limit and another club's 403.
  * Expiry, including two runs at once plus a third: released exactly once; expired orders cannot be paid.
  * Anti-scalping: 7 tickets in one order refused; 6 + 4 for one phone (+2519… = 09…) allowed, then 1 more refused; foreign number refused.
  * Scanning:
    * valid → USED; second scan shows time and gate;
    * two simultaneous scans → exactly one VALID;
    * edited signature, edited code, signed-but-unsold and garbage → FAKE;
    * other club's gate → WRONG_MATCH; future fixture → WRONG_DAY;
    * hand-typed grouped code works.
  * Settlement: 800 gross, 10 % share = 80, net 720, sold 3, scanned 1; income and PENDING STADIUM expense created; attendance set; only once; no alerts.
  * Postponement: REFUNDED / CANCELLED, tickets cancelled, seats 0, sale closed, refund list.
  * Unsettled played fixture → alert.
* **`TicketAlertRulesTest`:** each of the four rules fires and does not fire.
* **`TicketCodesTest`:** HMAC round-trip and tampering, random codes, secret required, phone numbers.
* **`AccessMatrixTest`:** now includes GATE (`gate1`); `/tickets/**` is public and `/gate/**` is GATE only.
* **`GrantsTest`:** ticket column rights; `ticket_settlements` is insert only.
* A browser run of the whole flow passed with no browser errors. Screenshots: `docs/screenshots/stage15a-*.png`.

## 5. Manual test (dev profile)
1. Start the app as usual. On the computer: `cloudflared tunnel --url http://localhost:8080`.
   * Open the printed `https://….trycloudflare.com` link on your phone.
   * HTTPS is needed for the camera.
2. **director1** → *Ticketing* → *Saint George – Bahir Dar Kenema* (20/12/2026) → *Manage*.
   * Add VIP 500 × 200, Covered 250 × 2000, Open 100 × 20000.
   * Try 20000 more seats: refused, over the 35,000 capacity.
   * Click *Open the sale*.
3. For scanning the match must be **today**: **admin** → *Fixtures* → reschedule that match to today, later than now.
4. **Phone** (tunnel link) → *Tickets* → *Buy tickets*.
   * Choose Covered, 2 tickets, your name, phone `09…`.
   * *Reserve and pay* → *Pay with Telebirr* → test page → *Payment succeeds* → order page with 2 QR codes → *Download PDF tickets*.
5. **Phone, private tab** → login **gate1 / 1234** → gate name "Gate 3" → *Start camera*.
   * Scan a QR code from the PDF on the computer screen: green "VALID – Covered", counter 1.
   * Scan the same one again: red "Already used", with time and gate.
   * Optional: type the code printed under the QR code.
6. **admin** → enter the result of the match (match sheet).
7. **director1** → *Ticketing* → the match → *Settle ticket revenue*. Then check:
   * *Income*: TICKETS ETB 500, reference `TKT-FX-…`.
   * *Expenses & Approvals → Pending*: STADIUM ETB 75 (15 % of Addis Ababa Stadium).
   * The match's attendance = scanned tickets.
8. **gov** → *Alerts & Reports*: no ticket alert for the settled match.
   * *Club Finance → Saint George → Ticket revenue per match* shows totals only.
   * The four new rules are in the rule filter.

Production needs `TICKET_QR_SECRET` (for example `openssl rand -hex 32`) in `.env`; see `.env.example`.
