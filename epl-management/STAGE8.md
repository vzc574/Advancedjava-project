# Stage 8 – Commercial contracts, budget, reports, user management

## 1. Install
```bash
cd ~/epl-manager/epl-management
mysql -u root -p epl_management < db/migration_v5.sql
./mvnw test                  # needs schema.sql + migrations v2-v5
./mvnw spring-boot:run
```
New libraries (pom.xml): **OpenPDF 3.0.7** (PDF) and **Apache POI 5.5.1** (Excel). The newer majors (OpenPDF 4.0.0,
POI 6.0.0) were only days/weeks old, so the mature 3.0.x / 5.5.x lines are used.

## 2. Database additions beyond the task (each one enforces a rule of the task)
| Addition | Why |
|---|---|
| `tv_distributions` (UNIQUE payment_id + club_id) | "a TV payment can be distributed only once" – also enforced by MySQL |
| `commercial_payments.is_cancelled`, `distributed_at`, UNIQUE(`income_id`) | ending a contract cancels its later payments; TV payments are marked distributed; one income per payment |
| `sponsorship_contracts.ended_on`, `end_reason` | contracts are never deleted, only ended early with a reason |
| `ad_spaces.income_id` | the payment of each sale is recorded once |

## 3. Rules and decisions
- **Payment schedule**: due dates = start date, then every 1/3/12 months while before the end date (ONCE = one payment
  on the start date). Each payment = value / n rounded down to the cent, the last payment gets the rest.
- **Income source** when a payment is received: SHIRT/STADIUM → SPONSOR, KIT_SUPPLIER → MERCHANDISE, ADVERTISING → ADVERTISING.
- **TV distribution** (`app.tv.*`): 70% equal; 30% by league position – with n clubs the leader gets n points, the last
  1 point (before any match is played, everybody gets 1 point). Shares are rounded down; the few leftover cents go to
  the leader, so the total is exact. League TV money only becomes club income when it is distributed.
- **Budget colours** are now green < 80%, yellow 80–100%, red > 100% (also on the director dashboard).
  Forecast = actual + (actual per month so far × months left in the season).
- **Reports** are built for a `clubId` (reusable in Stage 11); the director always gets his own club. Files are streamed,
  never stored. Excel: bold frozen header, auto-filter, numbers with `#,##0.00`, SUM formulas, `'` before text that starts
  with `= + - @`. PDF: landscape when wide, header row repeated, "Page X of Y".
- **Users**: a director can create only PLAYER and MANAGER accounts of his club; the admin any role. A 12-character
  temporary password is shown once; the user must change it at the first login (every page redirects to /profile until
  then). Deactivating or resetting a password ends the user's open sessions. Passwords never go in the audit log.
- Shared security beans moved to `config/SecurityBeans.java` (PasswordEncoder, SessionRegistry) to avoid a circular dependency.

## 4. Testing step by step
1. **director1 → Commercial → Sponsorship**: new contract "Example Airline", Stadium, 1,000,000, MONTHLY, 01/07/2026 – 30/06/2028
   → 24 payments, past ones shown **OVERDUE**.
   ```sql
   SELECT COUNT(*), SUM(amount) FROM commercial_payments cp JOIN sponsorship_contracts sc ON sc.id = cp.contract_id
   WHERE sc.sponsor_name = 'Example Airline';                                   -- 24, 1000000.00
   ```
2. Record the first payment (reference CBE-AIR-1) → green "Received". Try again → the button is gone; a second POST is refused.
   ```sql
   SELECT cp.id, cp.received_date, cp.income_id, i.source, i.amount FROM commercial_payments cp
   JOIN incomes i ON i.id = cp.income_id WHERE cp.reference = 'CBE-AIR-1';     -- one row, SPONSOR, 41666.66
   ```
3. End the contract early with a reason → later payments "Cancelled".
4. **Advertising**: add an ad space, Sell it, Record payment (→ ADVERTISING income). Selling again before the end date is refused.
5. **admin → TV Rights**: new contract (ONCE, e.g. 15,000,000.01) → Record payment → Distribute → preview → confirm.
   ```sql
   SELECT club_id, league_position, equal_share, performance_share, amount FROM tv_distributions ORDER BY league_position;
   SELECT SUM(amount) FROM tv_distributions WHERE payment_id = <id>;            -- exactly the payment amount
   ```
   Distribute again → "already been distributed". director1 → Commercial → TV shows the club's share.
6. **Budget**: change HOTEL to 1,750,000 → audit log shows old 1500000 and new 1750000.
7. **Reports**: download Income as PDF and Excel for season 2026/27. Check the total:
   ```sql
   SELECT SUM(CASE WHEN is_reversal THEN -amount ELSE amount END) FROM incomes
   WHERE club_id = 1 AND date >= '2026-09-01' AND date < '2027-07-01';
   ```
   In Excel click the total cell: it is a `=SUM(...)` formula; the header stays when scrolling; the filter arrows work.
   Audit log → Action EXPORT shows each download.
8. **Staff & Users**: create a MANAGER → copy the temporary password → log out → log in with it → you land on
   My Profile and every other page sends you back → change the password → the system opens. As director1, deactivate
   that user while he is logged in → his next click goes to `/login?expired`. Try to create a DIRECTOR → refused.
9. **admin → Users**: filter by club / role / status; create a DIRECTOR for a club.
