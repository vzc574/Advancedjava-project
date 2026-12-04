# Stage 9 – Travel, per diems, nutrition, inventory

## 1. Install
```bash
cd ~/epl-manager/epl-management
mysql -u root -p epl_management < db/migration_v6.sql
./mvnw test                  # needs schema.sql + migrations v2-v6
./mvnw spring-boot:run
```
Settings (application.properties): `app.per-diem.player=500`, `app.per-diem.staff=700`, `app.trip.over-budget-percent=10`.

## 2. Database changes (migration_v6.sql)
| Change | Why |
|---|---|
| `hotel_bookings` / `transport_bookings`: `is_selected`, `quote_note`, `actual_cost`, `receipt_url` | a booking row is now a **quote**; one per kind is selected; real cost + receipt after the trip |
| `trips`: `selection_justification`, `rejection_reason`, `planned_total`, `actual_total`, `travelling_count`, `completion_note`, CHECK return ≥ departure | anti-corruption justification, totals, over-budget explanation |
| `per_diems.player_id` (+ `user_id` nullable, CHECK exactly one of them, UNIQUE trip+player) | per diems for players **and** staff |
| `stock_movements`: `issued_to_player_id`, `reason`, `expense_id`, CHECK quantity > 0 | items issued to players, LOST reason, link to the paid purchase |
| `expenses.trip_id` | the 3 expenses of an approved trip point to it |
| 5 sample inventory items for club 1 | so the inventory page has data |

## 3. Rules
- **Trip request** (manager): an upcoming AWAY match of the club; destination = the stadium's city; dates pre-filled
  (day before / day after the match). Only ACTIVE players can travel (injured / suspended are greyed out).
  At least 2 hotel and 2 transport quotes; if a selected quote is not the cheapest, a justification is required.
- **Per diem** days = return − departure + 1; one row per traveller (player rate or staff rate).
  Planned total = selected hotel + selected transport + all per diems. "Show breakdown" shows it before submitting.
- **Approval** (a director, never the requester – checked in the service and by the MySQL CHECK) in ONE transaction:
  trip APPROVED, selected quotes BOOKED, the others CANCELLED, 3 APPROVED expenses (HOTEL, TRANSPORT, TRAVEL = per diems)
  with `requested_by` = manager, `approved_by` = director, `trip_id` set. A conditional UPDATE (`WHERE status = 'PENDING'`)
  means two directors clicking at once cannot approve twice. Reject needs a reason (all quotes CANCELLED).
- Marking a trip's HOTEL / TRANSPORT expense **paid** (Expenses & Approvals) sets the booking to PAID.
- **Completion**: actual hotel + transport cost and both receipts. Actual total = both + per diems. More than 10% above
  the plan = **Over budget** (red), an explanation is required, and a link opens a pre-filled expense request for the extra.
- **Nutrition**: weekly cost = Σ cost per player per day × (ACTIVE + INJURED players). Past weeks are read-only.
  "Copy last week" fills an empty week. The food budget (PENDING NUTRITION expense via ExpenseService) can be
  requested once per week (again only if the first request was rejected).
- **Inventory**: `stock_movements` is insert-only, the quantity changes in the same transaction. ISSUED and LOST use
  `UPDATE … SET quantity = quantity - ? WHERE id = ? AND quantity >= ?` (stock never below 0). RETURNED ≤ what the person
  holds (issued − returned). Stock check: the difference is saved as LOST or IN with reason "Stock check difference".
  "Request purchase" (low stock items) creates a PENDING EQUIPMENT expense.

## 4. Testing step by step
Today's date in the examples: the trip is for the next away match (fixture 5, 13/12/2026 at Ethiopian Coffee).

1. **manager1 → Travel → New trip request.** Match: week 5 at Ethiopian Coffee. Dates 12/12 – 14/12.
   Players: tick the 3 active ones (Henok Girma is greyed: INJURED). Staff: manager1 and manager2.
   Hotels: *Skylight* 2 nights × 4 rooms 40,000 (select) and *Budget Inn* 35,000.
   Transport: BUS *Selam Bus* 20,000 (select) and BUS *Sky Bus* 25,000.
   Click **Show breakdown** → per diem 3 × 500 × 3 + 2 × 700 × 3 = 8,700; **planned total ETB 68,700**;
   hotel marked "not the cheapest". Click **Submit** without a justification → refused. Write one → submitted (PENDING).
2. **director1 → Trip Approvals**: quotes side by side, cheapest marked green, justification shown, budget warnings if any.
   Reject with an empty reason → refused. **Approve**.
   ```sql
   SELECT id, status, planned_total, travelling_count FROM trips ORDER BY id DESC LIMIT 1;          -- APPROVED, 68700.00, 5
   SELECT hotel_name, cost, is_selected, status FROM hotel_bookings WHERE trip_id = <id>;           -- BOOKED / CANCELLED
   SELECT category, amount, status, requested_by, approved_by FROM expenses WHERE trip_id = <id>;
   -- 3 rows: HOTEL 40000, TRANSPORT 20000, TRAVEL 8700, all APPROVED, requested_by 5 (manager1), approved_by 3
   SELECT SUM(amount) FROM expenses WHERE trip_id = <id>;                                           -- 68700.00 = planned_total
   ```
   Log in as manager1 and open `/director/trip-approvals` → 403.
3. **director1 → Expenses & Approvals → Approved tab**: mark the HOTEL expense paid.
   ```sql
   SELECT status FROM hotel_bookings WHERE trip_id = <id> AND is_selected;                          -- PAID
   ```
4. **manager1 → Travel → trip → Per diems**: Mark paid for each person (a second click is refused).
   **player1 → My Payments** → "Per diem (away trips)": 3 days × ETB 500 = ETB 1,500, Paid.
   ```sql
   SELECT COALESCE(p.first_name, u.full_name) AS person, d.days, d.daily_amount, d.days * d.daily_amount AS total, d.status, d.paid_date
   FROM per_diems d LEFT JOIN players p ON p.id = d.player_id LEFT JOIN users u ON u.id = d.user_id WHERE d.trip_id = <id>;
   ```
5. **Complete trip**: actual hotel 50,000, transport 25,000, both receipts (PDF/JPG/PNG). Without an explanation → refused
   ("over budget"). With an explanation → yellow message, red **Over budget** badge, link "Request the extra ETB 15,000"
   → the expense form opens pre-filled (TRAVEL, 15,000).
   ```sql
   SELECT planned_total, actual_total, actual_total > planned_total * 1.10 AS over_budget, completion_note
   FROM trips WHERE id = <id>;                                                                       -- 68700, 83700, 1
   ```
   director1 dashboard → "Trips to approve" card shows "1 trip(s) over budget this season".
   Reports → **Travel** (PDF / Excel) lists the trip with planned, actual and "YES".
6. **Inventory** (manager1): Match balls has 18, minimum 20 → **LOW STOCK**.
   ISSUED 19 to Abel Tesfaye → "Not enough in stock". ISSUED 3 → OK. RETURNED 4 → "holds only 3". RETURNED 2 → OK.
   "Who has what": Abel Tesfaye – 1. LOST without a reason → refused.
   Stock check: counted 15 (system 17) → "-2 recorded as LOST".
   ```sql
   SELECT quantity FROM inventory_items WHERE id = 1;                                                -- 15
   SELECT type, quantity, reason, issued_to_player_id FROM stock_movements WHERE item_id = 1 ORDER BY id;
   SELECT 18 + SUM(CASE WHEN type IN ('IN','RETURNED') THEN quantity ELSE -quantity END)
   FROM stock_movements WHERE item_id = 1;                                                          -- 15 = quantity
   DELETE FROM stock_movements WHERE id = 1;   -- as epl_app: refused (insert only)
   ```
   Request purchase (10 balls, 25,000) → a PENDING EQUIPMENT expense on Expense Requests.
7. **Nutrition** (manager1): fill this week (e.g. 400 per player per day) → Save.
   Weekly cost = 7 × 400 × 4 players (3 active + 1 injured) = **ETB 11,200**, next to the NUTRITION budget left.
   Request the food budget (notes "Fasting") → PENDING expense; the button is replaced by "Requested"; a second POST is refused.
   Previous week → read-only. Next week (empty) → **Copy last week**.
   ```sql
   SELECT week_start, day, cost_per_player FROM meal_plans WHERE club_id = 1 ORDER BY week_start, id;
   SELECT id, amount, status, description FROM expenses WHERE category = 'NUTRITION' ORDER BY id DESC LIMIT 2;
   ```
8. **Audit log** (director1): trips CREATE / APPROVE / UPDATE, 3 expenses CREATE, per_diems UPDATE, stock_movements CREATE,
   inventory_items UPDATE (stock check, old and new quantity), meal_plans.

## 5. Tests
`TripCalculatorTest` (quotes, justification, days, totals, 10% rule), `TripServiceTest` (requester cannot approve,
exactly 3 expenses with the right amounts, double approval, reject reason, other club), `InventoryServiceTest`
(issue > stock, return > held, LOST reason, stock check LOST / IN / none), `MealPlanServiceTest` (weekly cost, request
through ExpenseService, not twice, past week), `Stage9FlowTest` (the whole flow above against MySQL). **144 tests, all passing.**
