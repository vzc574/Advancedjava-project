# Stage 6 (dashboards) and Stage 7 (public pages)

## 1. Install
```bash
cd ~/epl-manager/epl-management
mysql -u root -p epl_management < db/migration_v4.sql    # news table + 3 news + 4 SAMPLE future fixtures (weeks 3-4)
./mvnw test                                               # 82 tests (needs schema.sql + migrations v2, v3, v4)
./mvnw spring-boot:run                                    # http://localhost:8080/
```
The 4 sample future fixtures exist only so "next match" / "next fixtures" show something. Remove them when you load
real fixtures: `DELETE FROM fixtures WHERE season='2026/27' AND week IN (3,4) AND status='SCHEDULED';`

## 2. What changed for you
- **Dates are now dd/MM/yyyy everywhere** (also on the Stage 5 pages), times dd/MM/yyyy HH:mm.
- **Season period** comes from `app.season-start` / `app.season-end` (1 Sep - 30 Jun). Incomes and expenses are
  counted by their date inside that period; government funding by `budget_year`. The sample incomes of 15 July 2026
  (e.g. the 25,000,000 GOVERNMENT income) are therefore NOT in "Total income" of 2026/27 - the funding card still
  shows the 25,000,000 because it uses the budget year. Change the dates in application.properties if your season starts earlier.
- `app.risk.*` replaces `epl.risk.*` (same values).
- `/` is now the public home page (before it redirected to login / dashboard).
- **Stage 4 was never built**, so basic real-data `/clubs` and `/club/{id}` pages are included (the fixtures and
  standings pages link to them). Replace or extend them when you do Stage 4.
- `v_unpaid_wages` counts every wage row not fully paid - including the current month as soon as the payroll has
  created it. "Unpaid 2+ months" can therefore include the month that is still running. Tell me if you want only
  finished months counted (a small change to the view).

## 3. Testing the dashboards against the database
Use a fresh database (schema.sql + v2 + v3 + v4) for the numbers in the "expected" column.

### player1 → /player/dashboard
| Card | SQL | Expected |
|---|---|---|
| Wages owed / months | `SELECT SUM(amount_owed), SUM(months_unpaid) FROM v_unpaid_wages WHERE player_id = 1;` | 180,000 / 2 |
| Contract ends | `SELECT end_date, DATEDIFF(end_date, CURDATE()) FROM contracts WHERE player_id = 1 AND status = 'ACTIVE';` | 30/06/2027 |
| Appearances, goals, assists, minutes, rating | `SELECT SUM(s.minutes_played > 0), SUM(s.goals), SUM(s.assists), SUM(s.minutes_played), ROUND(AVG(COALESCE(s.adjusted_rating, s.calculated_rating)), 2) FROM player_match_stats s JOIN fixtures f ON f.id = s.fixture_id WHERE s.player_id = 1 AND f.season = '2026/27';` | 2, 4, 1, 180, 9.40 |
| Form | `SELECT form_rating, matches FROM v_player_form WHERE id = 1;` | 9.40 (2) |
| Next match | `SELECT * FROM fixtures WHERE status = 'SCHEDULED' AND match_date >= NOW() AND 1 IN (home_club_id, away_club_id) ORDER BY match_date LIMIT 1;` | at Ethiopian Coffee, 13/12/2026 |

### manager1 → /manager/dashboard (club 1)
| Card | SQL | Expected |
|---|---|---|
| Squad by position / status | `SELECT position, status, COUNT(*) FROM players WHERE club_id = 1 AND status IN ('ACTIVE','INJURED','SUSPENDED') GROUP BY position, status;` | 4 players: 3 available, 1 injured |
| League position | `SELECT * FROM v_standings WHERE season = '2026/27' ORDER BY points DESC, goal_difference DESC, goals_for DESC;` | 1st, 6 pts |
| My requests | `SELECT status, COUNT(*) FROM expenses WHERE requested_by = 5 GROUP BY status;` | 1 approved, 1 rejected |
| Low stock | `SELECT * FROM inventory_items WHERE club_id = 1 AND quantity < min_quantity;` | none |

### director1 → /director/dashboard (club 1, season 2026/27)
| Card | SQL | Expected |
|---|---|---|
| Government funding | `SELECT SUM(amount) FROM government_funding WHERE club_id = 1 AND budget_year = '2026/27';` | 25,000,000 |
| Total income | `SELECT SUM(CASE WHEN is_reversal THEN -amount ELSE amount END) FROM incomes WHERE club_id = 1 AND date >= '2026-09-01' AND date < '2027-07-01';` | 3,250,000 |
| Total expenses | `SELECT SUM(amount) FROM expenses WHERE club_id = 1 AND status IN ('APPROVED','PAID') AND request_date >= '2026-09-01' AND request_date < '2027-07-01';` | 275,000 |
| Balance | income - expenses | 2,975,000 |
| Pending approvals | `SELECT COUNT(*) FROM expenses WHERE club_id = 1 AND status = 'PENDING';` | 1 |
| Unpaid wages | `SELECT SUM(amount_owed), COUNT(DISTINCT player_id) FROM v_unpaid_wages WHERE club_id = 1;` | 270,000 / 2 players |
| High-risk expenses | `SELECT COUNT(*) FROM expenses WHERE club_id = 1 AND status <> 'REJECTED' AND request_date >= '2026-09-01' AND request_date < '2027-07-01' AND (amount >= 500000 OR (payment_method = 'CASH' AND amount >= 50000));` | 0 |
| Budget usage | `SELECT b.category, b.planned_amount, (SELECT COALESCE(SUM(e.amount),0) FROM expenses e WHERE e.club_id = 1 AND e.category = b.category AND e.status IN ('APPROVED','PAID')) FROM budgets b WHERE b.club_id = 1 AND b.season = '2026/27';` | HOTEL 180,000 of 1,500,000 (12%) |
| Overdue sponsors | `SELECT * FROM commercial_payments cp JOIN sponsorship_contracts sc ON sc.id = cp.contract_id WHERE sc.club_id = 1 AND cp.received_date IS NULL AND cp.due_date < CURDATE();` | 2,000,000 due 01/12/2026 |

### admin → /admin/dashboard
```sql
SELECT (SELECT COUNT(*) FROM clubs)                                          AS clubs,                -- 5
       (SELECT COUNT(*) FROM players WHERE status = 'ACTIVE')                 AS active_players,       -- 5
       (SELECT COUNT(*) FROM players WHERE status = 'PENDING')                AS pending_players,      -- 1
       (SELECT COUNT(*) FROM transfers WHERE status = 'PENDING')              AS pending_transfers,    -- 0
       (SELECT COUNT(*) FROM complaints WHERE status IN ('OPEN','IN_REVIEW')) AS open_complaints,      -- 0
       (SELECT SUM(amount_owed) FROM v_unpaid_wages)                          AS unpaid_wages;         -- 270,000
SELECT licence_status, COUNT(*) FROM clubs GROUP BY licence_status;                                     -- 3 licensed, 2 pending
```

### gov → /government/dashboard
```sql
SELECT SUM(amount) FROM government_funding WHERE budget_year = '2026/27';                               -- 77,000,000
SELECT club_id, COUNT(*) FROM v_unpaid_wages WHERE months_unpaid >= 2 GROUP BY club_id;                -- club 1: 1 player
```
Expected: Saint George first with **YELLOW** ("1 player unpaid for 2+ months", 1% of funding spent); the other 4 clubs GREEN.
Club names open `/government/club-finance/{id}` ("coming soon").

## 4. Testing the public pages (log out first)
1. **/** – hero with season 2026/27, latest results (week 2), next fixtures (week 3), table top 6, top scorers, 3 news cards,
   "ETB 77,000,000" in the transparency box. Header shows **Login**; after logging in it shows your name.
2. **/fixtures** opens week 3 (the next week). Previous/next buttons change the week; try `/fixtures?season=abc&week=x`
   → message "a filter was not valid" and all weeks of 2026/27, no error page. Club names open `/club/{id}`.
3. **/standings** – check against SQL:
   ```sql
   SELECT c.name, COALESCE(s.played,0) P, COALESCE(s.won,0) W, COALESCE(s.drawn,0) D, COALESCE(s.lost,0) L,
          COALESCE(s.goals_for,0) GF, COALESCE(s.goals_against,0) GA, COALESCE(s.goal_difference,0) GD, COALESCE(s.points,0) Pts
   FROM clubs c LEFT JOIN v_standings s ON s.club_id = c.id AND s.season = '2026/27'
   ORDER BY Pts DESC, GD DESC, GF DESC, c.name;
   ```
   Expected: Saint George 6 pts (form W W), Bahir Dar Kenema 1, Fasil Kenema 1, Hawassa City 0 (played 0), Ethiopian Coffee 0.
   Green bar on 1st, red bars on the bottom 2.
4. **/transparency** – check the league totals:
   ```sql
   SELECT (SELECT SUM(amount) FROM government_funding WHERE budget_year = '2026/27')                            AS gov,      -- 77,000,000
          (SELECT SUM(CASE WHEN is_reversal THEN -amount ELSE amount END) FROM incomes
            WHERE date >= '2026-09-01' AND date < '2027-07-01')                                                AS income,   -- 3,250,000
          (SELECT SUM(amount) FROM expenses WHERE status IN ('APPROVED','PAID')
            AND request_date >= '2026-09-01' AND request_date < '2027-07-01')                                  AS expenses, -- 275,000
          (SELECT SUM(amount_paid) FROM wage_payments WHERE month >= '2026-09-01' AND month < '2027-07-01')    AS wages_paid,   -- 270,000
          (SELECT SUM(amount_due - amount_paid) FROM wage_payments WHERE month >= '2026-09-01' AND month < '2027-07-01') AS unpaid; -- 270,000
   ```
   Saint George "wages on time" = 20% (1 of the 5 finished wage months was paid in full on time).
   **Download CSV** – it contains club rows only (no player or user names).
5. **admin** → News → Write news (title, summary, text with a line `<b>test</b>`, a photo) → Publish →
   the card is on the home page; the detail page shows `<b>test</b>` as text. Unpublish → gone from the home page.
   Delete → gone. All actions are in the audit log (table `news`).
6. Visitor opening **/admin/news** → login page; **player1** → 403.

## 5. Add to your project summary
```
Stage 6 done: 5 dashboards with real data. One service + one DTO per role (et.epl.dto.dashboard), SQL aggregates in
  et.epl.repository.DashboardQueries / LeagueQueries (NamedParameterJdbcTemplate). AppProperties (app.current-season,
  app.season-start/end, app.timezone, app.risk.*). RiskCalculator (RED/YELLOW/GREEN) and BudgetUsage (green/yellow/red).
  /government/club-finance/{id} = coming soon (Stage 11).
Stage 7 done: public /, /fixtures, /standings, /transparency (+ .csv), /news/{id}, basic /clubs and /club/{id}.
  migration_v4.sql: news (DRAFT/PUBLISHED). /admin/news (create/edit/publish/unpublish/delete, audited, photo upload).
  Spring Cache (standings, topScorers, transparency) cleared every 5 min, on news changes, and by
  PublicCacheService.evictResults() (call it when results are entered in Stage 11).
  Transparency shows club totals only. Dates shown dd/MM/yyyy.
Stage 4 (full club pages) not done yet: /clubs and /club/{id} are a basic version.
```
