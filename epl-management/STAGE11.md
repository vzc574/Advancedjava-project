# Stage 11 – League operations and government oversight

## 1. Install
```bash
cd ~/epl-manager/epl-management
mysql -u root -p epl_management < db/migration_v8.sql     # run once; a second run stops at "Duplicate check constraint name"
./mvnw test                                                # needs schema.sql + migrations v2-v8 (215 tests)
./mvnw spring-boot:run
```

New settings (application.properties):
```
app.match.max-substitutes=7          app.match.edit-days=7          app.match.max-minute=130
app.discipline.yellows-per-ban=5     app.discipline.yellow-ban-matches=1
app.discipline.red-card-ban=1        app.discipline.second-yellow-ban=1
app.licence.min-players=20           app.licence.complaint-days=30  app.licence.alert-overdue-days=14
app.alerts.unpaid-months=2           app.alerts.unpaid-high-players=3
app.alerts.split-min-count=3         app.alerts.split-window-days=7 app.alerts.split-min-percent=80
app.alerts.commission-percent=5      app.alerts.overdue-days=30
app.alerts.reversal-max=3            app.alerts.reversal-window-days=30
app.alerts.inventory-lost-quantity=10 app.alerts.inventory-window-days=30
app.alerts.quick-approval-minutes=5
app.risk.red-high-alerts=2           app.risk.yellow-high-alerts=1
```

## 2. Database changes (migration_v8.sql)
| Change | Why |
|---|---|
| `fixtures`: `result_entered_by`, `result_entered_at`, `result_edit_reason`, `schedule_note`; CHECK scores ≥ 0; index (status, match_date) | who entered / edited a result, reschedule & postpone reasons, 7-day edit window |
| `discipline_records`: `card_type` nullable, `reason`, `is_manual`, `added_by`, `created_at`; CHECKs (a card or a manual row; manual rows need reason + admin) | manual bans and reductions (negative) |
| `clubs`: `licence_note`, `licence_updated_at` | licence decision with a note |
| `government_funding`: `corrects_funding_id`, `note`; CHECK (amount > 0, or negative with a corrected row); CHECK note on corrections | insert-only corrections |
| new `alert_reviews` (alert_key UNIQUE, club, reviewed_by, note, reviewed_at) | "mark as reviewed", insert only |
| `stadium_bookings`: UNIQUE(fixture_id) | one booking per fixture |
| sample squads: 74 players + ACTIVE contracts (club 1: 21 incl. 1 injured, club 2: 16, club 3: 15, clubs 4/5: 14) | 11 starters + subs per club; club 1 passes the 20-player licence check |
| GRANT DELETE on `match_goals`, `player_match_stats`; UPDATE, DELETE on `discipline_records`; SELECT, INSERT on `alert_reviews`; REVOKE DELETE on `clubs` | result edits replace a fixture's data; clubs are never deleted |

## 3. Pages
| URL | Role | What |
|---|---|---|
| /admin/clubs | ADMIN | create/edit clubs (unique name, logo), licensing panel with 6 automatic checks, status + note (warns, never blocks) |
| /admin/stadiums | ADMIN | create/edit stadiums (owner, capacity, rental fee, revenue share %, photo) |
| /admin/fixtures | ADMIN | filters (season, week, club, status), stadium conflicts, generate season (preview → save, once per season), new fixture, reschedule, postpone, "Enter result" |
| /admin/match-sheet/{id} | ADMIN | line-ups, goals, cards, edit with reason within 7 days, rating adjustment (1.0–10.0 + reason) |
| /admin/discipline | ADMIN | suspended players (+ reduce), yellow counts (warning at 4), history filters, manual ban |
| /government/club-finance/{id} | GOVERNMENT | read only: funding + reconciliation, incomes (reversals marked), expenses (requester, approver, receipt, high-risk badge), wage compliance, budget vs actual, commercial + overdue, trips, transfers, inventory losses, report downloads (audited EXPORT) |
| /government/funding | GOVERNMENT | record funding, correction (negative row), history + totals per club / budget year, reconciliation with "Mismatch" |
| /government/reports | GOVERNMENT | alerts (12 rules): filters, counts per severity, mark as reviewed (note), PDF |
| /government/audit-log | GOVERNMENT | the Stage 5 audit page, read only, CSV |

The government dashboard risk level also counts unreviewed HIGH alerts (1 → YELLOW, 2+ → RED).

## 4. Manual test (logins: admin / gov / director1, password 1234)

### 4.1 Generate a season
1. admin → Fixtures & Results → "Generate season": season `2027/28`, first match day, 7 days, `16:00,19:00`, all clubs → **Preview**.
   5 clubs → 10 weeks, 20 matches, one club rests each week. Clubs 1 and 2 share a stadium, so some weeks show "Conflict".
2. **Save 20 fixtures** → success. Preview `2027/28` again → "Season 2027/28 already has fixtures".
```sql
SELECT COUNT(*) fixtures, COUNT(DISTINCT week) weeks FROM fixtures WHERE season = '2027/28';          -- 20, 10
SELECT COUNT(*) FROM stadium_bookings b JOIN fixtures f ON f.id = b.fixture_id WHERE f.season = '2027/28';  -- 20
SELECT home_club_id, COUNT(*) FROM fixtures WHERE season = '2027/28' GROUP BY home_club_id;           -- 4 each
```

### 4.2 Enter a result (fixture 4: Ethiopian Coffee – Hawassa City)
1. Fixtures → filter status SCHEDULED → fixture #4 → **Enter result**.
2. Each club: 11 × Starter (90 min) and 1 × Substitute (20 min). The starter counter turns green at 11.
3. Score 2 – 1. Goals: 12' home forward (assist a home midfielder, NORMAL); 33' an **away** defender, type OWN_GOAL
   (counts for the home club); 61' an away forward (NORMAL).
4. Cards: 20' and 55' YELLOW for the same home defender (second yellow → red); 70' RED for an away player.
5. **Save result.** Try wrong data first to see the error list: score 3 – 1, scorer = assist, a goal after the scorer's red card.
```sql
SELECT status, home_score, away_score, result_entered_by FROM fixtures WHERE id = 4;          -- PLAYED 2 1 1
SELECT minute, scorer_id, club_id, type FROM match_goals WHERE fixture_id = 4 ORDER BY minute; -- own goal has club_id 2
SELECT player_id, card_type, minute, suspension_matches, reason FROM discipline_records WHERE fixture_id = 4;
                                     -- the 55' card is RED "Second yellow card", 1 match; the 70' RED "Direct red card", 1 match
SELECT id, status FROM players WHERE id IN (SELECT player_id FROM discipline_records WHERE fixture_id = 4 AND card_type = 'RED');
                                     -- SUSPENDED
```

### 4.3 Standings, top scorers, ratings, suspensions
- Public standings: Ethiopian Coffee +3 points. Top scorers: the home forward +1 (own goals are not counted).
- Match sheet → Player ratings: scorer 7.3 (6.0 + goal 1.0 + win 0.3), a losing outfield player with nothing 5.7,
  the own-goal scorer 4.7. Adjust one rating to 8.5 with a reason.
- admin → Discipline: both sent-off players under "Suspended players", 1 match left.
```sql
SELECT * FROM v_standings WHERE season = '2026/27' ORDER BY points DESC;
SELECT player_id, goals, own_goals, yellow_cards, red_card, calculated_rating, adjusted_rating
  FROM player_match_stats WHERE fixture_id = 4 AND (goals > 0 OR own_goals > 0 OR red_card OR adjusted_rating IS NOT NULL);
```

### 4.4 Edit the result
Open match sheet 4 again, delete the 70' red card (choose "-" as player), reason "Red card given to the wrong player" → **Save edited result**.
Without a reason the edit is refused.
```sql
SELECT result_edit_reason FROM fixtures WHERE id = 4;
SELECT COUNT(*) FROM discipline_records WHERE fixture_id = 4 AND card_type = 'RED';   -- 1 (the second yellow only)
SELECT status FROM players WHERE id = <the away player>;                               -- ACTIVE again
SELECT action, new_value FROM audit_log WHERE table_name = 'fixtures' AND record_id = 4 ORDER BY id DESC LIMIT 2;
```

### 4.5 Funding with a mismatch
gov → Government Funding → Record: Fasil Kenema, ETB 18,000,000, budget year 2026/27. The reconciliation shows
"Mismatch" (the club recorded no GOVERNMENT income). Then correct the row with -3,000,000 and a note; -16,000,000 more
is refused (the row would go below 0).
```sql
SELECT id, club_id, amount, corrects_funding_id, note FROM government_funding WHERE club_id = 4;
SELECT SUM(amount) FROM government_funding WHERE club_id = 4;                           -- 15000000.00
```

### 4.6 Trigger at least 4 alert rules and review one
Already firing with the sample data: **Players unpaid 2+ months** (club 1) and **Government funding mismatch** (4.5).
Add test expenses for Saint George (run as root):
```sql
INSERT INTO expenses (club_id, category, description, amount, payment_method, requested_by, approved_by, status, request_date, decision_date) VALUES
 (1, 'EQUIPMENT', 'Split test 1', 450000, 'BANK', 5, NULL, 'PENDING',  NOW() - INTERVAL 3 DAY, NULL),
 (1, 'EQUIPMENT', 'Split test 2', 420000, 'BANK', 5, NULL, 'PENDING',  NOW() - INTERVAL 2 DAY, NULL),
 (1, 'EQUIPMENT', 'Split test 3', 480000, 'BANK', 5, NULL, 'PENDING',  NOW() - INTERVAL 1 DAY, NULL),   -- rule 4 (HIGH)
 (1, 'MEDICAL',   'Cash clinic',  60000,  'CASH', 5, 3,    'APPROVED', NOW() - INTERVAL 1 HOUR, NOW() - INTERVAL 58 MINUTE);
                                   -- rule 2 (cash >= 50,000, HIGH), rule 3 (cash, no receipt), rule 12 (approved after 2 minutes, LOW)
```
gov → Alerts & Reports: counts per severity, filter by club / rule. Open the "Funding mismatch" row → **Mark as reviewed**
with a note → it disappears (choose "Reviewed" to see it). **Export PDF.** The government dashboard shows Saint George RED
(2+ unreviewed HIGH alerts).
```sql
SELECT alert_key, club_id, reviewed_by, note, reviewed_at FROM alert_reviews;
SELECT action, table_name, new_value FROM audit_log WHERE table_name = 'alert_reviews' ORDER BY id DESC LIMIT 3;  -- CREATE + EXPORT
```

### 4.7 Licence and audit
admin → Clubs → Licence of Fasil Kenema: ✗ for "At least 20 players" (14) and the budget → set LICENSED with a note
→ saved with a warning. gov → Audit Log shows it (read only, CSV export).

## 5. Tests (215, all passing)
New: `FixtureGeneratorServiceTest` (16/15/4/5 clubs: every pair twice, home once, no club twice a week, weeks, mirrored halves),
`MatchSheetValidationTest` (score mismatch, own goal for the other side, scorer not on the sheet, scorer = assist, goal after red,
second yellow → red, 3 yellows, suspended rejected, 11 starters, ratings with the win/loss bonus),
`SuspensionCalculatorTest` (5th yellow, reds, serving, manual ban / reduction, recalculation after an edit),
`AlertRulesTest` (each of the 12 rules fires once and does not fire once, sorting, a failing rule is skipped),
`FundingServiceTest` (totals with corrections, a correction never below 0, correction of a correction refused),
`Stage11FlowTest` (result → edit → suspension recalculated, suspended player refused, manual ban + reduction, funding
mismatch alert + review + PDF, role separation, unique club name, licence warning).
Updated for the migration_v8 sample squads: `DashboardQueriesTest` (79 active players, club 1 squad 21, 4 goalkeepers) and
`Stage9FlowTest` (nutrition 7 × 400 × 21 = ETB 58,800).
