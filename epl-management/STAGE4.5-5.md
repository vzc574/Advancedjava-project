# Stage 4.5 and Stage 5

> Stage 4 (public pages: home, clubs, fixtures, standings, transparency) is **not built yet**.
> Stages 4.5 and 5 do not depend on it.

## 1. Run the migrations (once, in this order)
```bash
cd ~/epl-manager/epl-management
mysql -u root -p epl_management < db/migration_v2.sql     # Stage 4.5: stats, ratings, trophies, images
mysql -u root -p epl_management < db/migration_v3.sql     # Stage 5: reversals, expense payment, complaint resolution
```
- Nothing is dropped; existing data stays.
- Running a file twice is harmless: it stops at the first statement with a "Duplicate ..." error and changes nothing.
- Check: `mysql -u root -p -e "SELECT * FROM epl_management.v_top_scorers"` shows Abel Tesfaye with 4 goals.

## 2. Check the app still starts (ddl-auto=validate)
```bash
./mvnw test              # 62 tests; needs MySQL with schema.sql + both migrations
./mvnw spring-boot:run   # then open http://localhost:8080/login
```
If the database is missing a migration, the app refuses to start with
`Schema-validation: missing column [...]` – run the missing migration file.

Uploaded files are saved in `uploads/` next to where the app is started (`app.upload-dir`).

---

## 3. What to add to your project summary file
Copy this into the summary, under section 2 (Database) and 3 (Backend):

```
### Database additions
migration_v2.sql (Stage 4.5):
- players: + photo_url, height_cm, weight_kg, preferred_foot ENUM('LEFT','RIGHT','BOTH'),
  injury_description, expected_return_date.   stadiums: + photo_url.
- player_match_stats: one row per player per match (fixture_id, player_id, club_id, started, minutes_played 0-120,
  goals, assists, shots_on_target, saves, own_goals, yellow_cards 0-2, red_card, clean_sheet,
  calculated_rating, adjusted_rating, adjustment_reason, entered_by, entered_at). UNIQUE(fixture_id, player_id).
  After insert ONLY adjusted_rating + adjustment_reason may change (column-level GRANT; entity uses updatable=false).
  Reports use COALESCE(adjusted_rating, calculated_rating). An adjustment needs a reason (CHECK).
- match_goals (club_id = the club the goal counts for; an OWN_GOAL counts for the opponent).
- trophies, club_trophies UNIQUE(trophy_id, season), player_awards (month only for PLAYER_OF_THE_MONTH),
  player_club_history (to_date NULL = still at the club).
- Views: v_player_season_stats, v_player_career_stats, v_player_form (last 10 rated matches), v_top_scorers (position = rank).
- Corrections in match_goals / player_awards / club_trophies = DELETE + new INSERT. audit_log still insert-only.
migration_v3.sql (Stage 5):
- incomes: + is_reversal, reverses_income_id (FK, UNIQUE: reversed once), reversal_reason.
  A wrong income is cancelled by a reversal row; totals = normal minus reversals (v_club_finance too).
- expenses: + receipt_url (private file key), rejection_reason, payment_reference, paid_date.
- complaints: + resolution_note, resolved_at.

### Rating formula (RatingCalculator)
6.0 base; +1.0 goal; +0.6 assist; +0.2 shot on target; GK/DEF +1.0 clean sheet (60+ min); GK +0.3 save;
-0.5 yellow; -2.0 red; -1.0 own goal; win +0.3, loss -0.3; under 20 minutes -> no rating; 1.0-10.0, one decimal.

### Backend additions
- Entities: PlayerMatchStat, MatchGoal, Trophy, ClubTrophy, PlayerAward, PlayerClubHistory;
  read-only view entities in et.epl.entity.view (@Immutable) with ReadOnlyRepository (no save/delete).
- ImageStorageService: uploads/public (images JPG/PNG/WEBP max 2 MB, served at /uploads/**) and
  uploads/private (receipts JPG/PNG/PDF max 5 MB, only via GET /expenses/{id}/receipt with access check).
  File type checked by content (magic bytes), random UUID names.
- Stage 5 services: WagePaymentService, PayrollScheduler (01:00 on the 1st, Africa/Addis_Ababa), IncomeService,
  ExpenseService, ComplaintService, AuditQueryService. Rules only in services; BusinessRuleException = user message.
- Status changes use conditional UPDATE ... WHERE status = expected (no double approval).
- Money shown with @fmt.money(x) -> "ETB 25,000". Dates with @fmt.date / @fmt.dateTime / @fmt.month.
- High-risk expense: amount >= epl.risk.large-expense (500,000) or CASH >= epl.risk.large-cash (50,000).

### Pages done with real data (no data.js)
login, profile, player/payments, player/complaint, director/wages, director/income, director/expenses,
manager/expense-requests, admin/complaints, admin/audit-log.  (Dashboards still use data.js.)

### Stage status
Stage 1 database, Stage 2 setup, Stage 3 login/security, Stage 4.5 stats/images, Stage 5 finance: DONE.
Stage 4 public pages: NOT DONE YET.
```

---

## 4. Stage 5 pages
| URL | Who | What |
|---|---|---|
| `/director/wages?month=2026-12&unpaid=true` | DIRECTOR | monthly payroll, totals, "Generate payroll", "Record payment" |
| `/director/wages/{id}/pay` | DIRECTOR | payment form (amount, date, method, reference) |
| `/director/income?source=&from=&to=` | DIRECTOR | income list, totals per source, add income |
| `/director/income/{id}/reverse` | DIRECTOR | reverse a wrong income (reason required) |
| `/director/expenses?tab=pending\|approved\|rejected\|paid` | DIRECTOR | approve / reject / mark paid, own requests |
| `/manager/expense-requests` | MANAGER | own requests and their status |
| `/expenses/{id}/receipt` | director of the club, requester, ADMIN, GOVERNMENT | the receipt file |
| `/player/payments`, `/player/complaint` | PLAYER | own wages only, complaints |
| `/admin/complaints`, `/admin/complaints/{id}` | ADMIN | review and resolve, with wage history |
| `/admin/audit-log`, `/admin/audit-log/export.csv` | ADMIN | filters, 50 per page, CSV |

Decisions to know:
- A complaint can only be resolved after "Start review" (OPEN → IN_REVIEW → RESOLVED).
- The payroll takes ACTIVE contracts that run during the month (a contract that ended in June gets no December row).
- A wage row keeps the date, method and reference of its LATEST payment; every single payment is in the audit log.
- Receipts are private files, not under /uploads.
- A file over the upload limit is refused in the browser at once; if that check is bypassed the server shows "413 – File too big".

## 5. Test list (manual; the same steps run automatically in Stage5FlowTest)
1. **director1** → Wages → **Generate payroll for this month** twice → first "4 wage row(s) created", then "0 created, 4 already existed".
2. Wages → month **2026-11** → Dawit Bekele → Record payment: 40,000 BANK ref CBE-1 → **Partial**.
   Again 999,999 → "Too much: only ETB 50,000 is still owed". Method TELEBIRR with empty reference → "A reference is required".
   50,000 TELEBIRR ref TB-1 → **Late** (finished after 30 November; finishing inside the month gives **Paid**).
3. **player1** → My Payments: owed total and months unpaid, red warning (2+ months), "Report unpaid wages".
   Report Unpaid Wages: amount is pre-filled → send. The Send button is now disabled; a second POST is refused.
4. **admin** → Complaints → Open → **Start review** → write a note → **Resolve**. player1 sees the note in "My complaints".
5. **manager1** → Expense Requests → new request with a PDF receipt → PENDING.
   **director1** → Expenses → Approve → tab Approved → Mark as paid (reference, date) → tab Paid.
6. **director1** → Expenses → new request (e.g. 600,000 CASH) → "Needs approval by another director", no Approve button,
   **High risk** badge. (A forged approve request is refused by the service and by MySQL's CHECK.)
7. **director1** → Income → add 75,000 MERCHANDISE ref SHOP-77 → total goes up → Reverse (reason) → total back,
   row crossed out "Reversed", reversal row has no Reverse button; opening /director/income/{reversalId}/reverse → error.
8. **admin** → Audit Log: everything above is listed; filter Action = APPROVE; **Export CSV** downloads only those rows.
9. **manager1** opening `/director/expenses` → **403**.
