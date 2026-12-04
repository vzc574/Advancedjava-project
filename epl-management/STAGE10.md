# Stage 10 – Transfer market, live auction, agents, league approval

## 1. Install
```bash
cd ~/epl-manager/epl-management
mysql -u root -p epl_management < db/migration_v7.sql
./mvnw test                  # needs schema.sql + migrations v2-v7
./mvnw spring-boot:run
```
New dependency: `spring-security-messaging` (WebSocket security). `@stomp/stompjs` 7.5.0 is served locally from
`/js/vendor/stomp.umd.min.js`, so no CDN is needed.

Settings (application.properties):
```
app.market.default-min-increment=10000     # used when the seller leaves "minimum increment" empty
app.market.anti-sniping-minutes=2          # a bid in the last 2 minutes ...
app.market.extend-minutes=2                # ... moves the end 2 minutes later
app.market.max-listing-days=14
app.market.max-commission-percent=10       # agent commission limit (refused above)
app.market.warn-commission-percent=5       # warning on the approval page above this
app.market.auto-close-enabled=true         # the 30-second closing scheduler (false in the tests)
app.system-user-id=999                     # audit user of the scheduler
```

## 2. Database changes (migration_v7.sql)
| Change | Why |
|---|---|
| new table `transfer_windows` (season, name, start/end date) | listings, bids and approvals only while a window is open |
| `transfers`: status `AWAITING_SELLER / AWAITING_PLAYER / PENDING / APPROVED / REJECTED / CANCELLED`, proposed wage / dates / release clause, `player_decision`, `seller_decision`, `player_decision_note`, `rejection_reason`, `fee_explanation`, `requested_by`, `created_at`, UNIQUE(`listing_id`) | the full workflow; one auction can never create two transfers |
| `expenses.category` + `TRANSFER`, `AGENT_FEE` | booked automatically on approval (cannot be requested by hand) |
| `transfer_listings`: `min_increment`, `cancelled_reason` | |
| sample data: `director2` (Ethiopian Coffee), `director3` (Bahir Dar Kenema), `player5` (Surafel Haile), password `1234`; government income for clubs 2 and 3; Summer window (01/07–30/09/2026) and Winter window (15/11/2026–31/01/2027) | testing with two clubs |
| user 999 `system` (inactive, cannot log in) | the scheduler's audit rows |
| GRANT SELECT, INSERT on `transfer_windows`; REVOKE DELETE on `agents` | agents are suspended, never deleted; `bids` stays insert-only |

## 3. Rules
- **Agents** (admin → Agents): the licence number is unique (case-insensitive). Agents are suspended and reactivated, never
  deleted. Only REGISTERED agents can be chosen in an offer. On the approval page, a suspended agent is shown as a warning.
- **Windows** (admin → Transfer Approvals → Transfer windows): the end date counts in full, and windows cannot overlap.
  Every market page shows the banner "<name> open until dd/MM/yyyy" or "Transfer window closed - the next one opens on …".
- **Listing** (director): you can list only your own ACTIVE players who have an ACTIVE contract and are not already on the
  market or in an open transfer. The price must be > 0 and the duration 1–14 days. A listing can be cancelled only when
  it has no bids, and a reason is required.
- **Bid** (director of another club, HTTP POST): `BidService` runs ONE transaction and locks the listing row first
  (`PESSIMISTIC_WRITE`), so two bids at the same moment are handled one after the other. The bid is checked in this
  order:
  1. Listing OPEN and not ended.
  2. Window open.
  3. Your club is not already the highest bidder.
  4. Amount ≥ max(starting price, highest + increment).
  5. **Funds**: `v_club_finance` income − expenses − money already promised. Promised money = the fee and commission of
     open transfers, plus your leading bids on other open auctions. Otherwise you get "Not enough funds".

  A bid in the last 2 minutes moves the end time 2 minutes later. After commit, the bid is pushed to
  `/topic/auction/{id}` and `/topic/market`. The push contains the amount, club, time, new end time, bid count and server
  time.
- **Live updates**: STOMP over `/ws`.
  - Only DIRECTOR and MANAGER can connect.
  - The page's CSRF token goes in the STOMP CONNECT headers; a connection without a valid token is refused.
  - Countdowns use the server time, so every browser shows the same countdown.
  - If the WebSocket fails, the page polls `GET /market/auction/{id}/status` every 10 s.
  - Managers watch only; the bid form is hidden, and a POST from a manager returns 403.
- **Closing** (`AuctionCloseScheduler`, every 30 s): each due auction is closed in its own locked transaction.
  - With bids: the auction becomes CLOSED and one transfer is created in AWAITING_PLAYER, with `requested_by` = the
    director who placed the winning bid.
  - Without bids: the auction becomes CLOSED unsold.
  - A second run finds nothing to close.
- **Personal terms** (buying director on the transfer page):
  - Wage, start (not in the past), end (1–5 years), and an optional release clause.
  - Optional registered agent, with commission ≤ 10% of the fee.
  - The player answers on *Transfer Offers*: accept → PENDING, reject → REJECTED with a reason.
  - For a player without an account, the admin records the answer (a note is required).
- **Direct transfer** (director → Direct Transfer):
  - Player under contract → AWAITING_SELLER: the selling director accepts or rejects (with a reason). Then the player
    answers, then the league.
  - Free agent → AWAITING_PLAYER straight away.
  - A fee of 0 for a player under contract needs an explanation.
  - The buyer can withdraw the offer until it is PENDING.
- **League approval** (admin):
  - Warnings: fee 0, agent suspended, buyer's money too low, window closed, another open transfer for the player,
    commission above 5%.
  - **Approve** is ONE transaction:
    1. The status changes conditionally PENDING → APPROVED, so a double click cannot approve twice.
    2. The old contract becomes TERMINATED.
    3. The player moves to the new club as ACTIVE.
    4. The new ACTIVE contract is created from the terms.
    5. `player_club_history` is updated.
    6. A TRANSFER income is booked for the seller (reference `TRF-<id>`).
    7. TRANSFER and AGENT_FEE expenses are created for the buyer: APPROVED, `requested_by` = the transfer's requester,
       `approved_by` = the admin.
    8. The player's other open offers and listings are cancelled.
    9. Every step is audited, and the public caches are cleared.
  - **Reject** requires a reason.
  - Status changes outside the allowed path (for example AWAITING_PLAYER → APPROVED, or anything after APPROVED) are
    refused.

## 4. Testing step by step with TWO browsers
Today: 03/12/2026, so the Winter window is open. Use two separate sessions:

| Browser | Logged in as | Club |
|---|---|---|
| **A** (e.g. Chrome) | director1 | Saint George, club 1 |
| **B** (Firefox, or a private window) | director2 | Ethiopian Coffee, club 2 |

The password is always `1234`.

1. **B: list a player.**
   - B: director2 → *Transfer Market* → *List a player*.
   - Enter: Surafel Haile, starting price 1,000,000, duration 1 day, increment empty (the default 10,000).
   - You land on the auction room (note its number **N**). The header says "Live auction".
   - On the market, Surafel's card shows **Your listing**.
2. **A: open the auction.**
   - A: director1 → *Transfer Market*. The banner says "Winter window open until 31/01/2027". Filter by position MID or sort
     by price, then *Enter auction room*.
   - Leave **both** browsers on the auction room.
3. **A: bid, and watch the live update in B.**
   - A: bid 990,000. You get "at least ETB 1,000,000".
   - A: bid **1,000,000**. You get the success message, and the form is replaced by "Your club has the highest bid".
   - B, **without reloading**: the highest bid changes to ETB 1,000,000 by Saint George, the bid appears at the top of
     the history, the count reads "1 bid", and the minimum becomes ETB 1,010,000.
   - B has no bid form, because it is its own player.
4. **Check the bid refusals** (optional):
   - B: on *Transfer Market*, open auction #1 (Biniam, Bahir Dar Kenema) and bid 50,000,000. You get **"Not enough
     funds"**.
   - Log in as manager1 in a third window. The auction room updates live, but the bid form is hidden.
   - Auction #N for director2 shows no bid form (own club).
5. **Bid in the last 2 minutes.** As root, set the end to 90 seconds from now:
   ```sql
   UPDATE transfer_listings SET end_time = NOW() + INTERVAL 90 SECOND WHERE id = N;
   ```
   - Reload both pages. The countdown shows about 00:01:30.
   - Log in as **director3** in a private window (or use B after logging out) and bid 1,010,000.
   - The end time moves 2 minutes later in **every** window, and the yellow notice "A late bid moved the end of the
     auction to …" appears.
   - A shows "Your club was outbid by Bahir Dar Kenema" and the form comes back.
   - A: bid **1,100,000** (also late, so the end moves again).
6. **Polling fallback** (optional): open `/market/auction/N/status` and you see the JSON. If the WebSocket is blocked
   (for example by a proxy), the header says "updating every 10 seconds" and the page still updates.
7. **Closing.**
   - Let the countdown reach 0. Within 30 seconds the scheduler closes the auction, and both pages reload by themselves.
   - The pages show: "This auction has ended. Winner: Saint George for ETB 1,100,000. Transfer #T: The buying club must
     enter the contract offer".
   - On *Transfer Market*, the card turns grey (Closed).
8. **A: enter the contract offer.**
   - A: *My Bids & Listings*. The bid shows **WON**, and transfer #T is highlighted. Click *Open*.
   - Enter: wage 120,000, 01/01/2027 – 30/06/2029, release clause 5,000,000, agent *Example Agent One*, commission
     **200,000**. This is refused (more than 10% of 1,100,000).
   - Change the commission to **100,000** and save.
   - (Optional: if the admin suspends the agent first, the offer is refused with "… is suspended".)
9. **The player accepts.** In B, log out and log in as **player5**. The dashboard shows the card *Transfer offers: 1*.
   Open *Transfer Offers* (Saint George, fee 1,100,000, wage 120,000) and click **Accept offer**. The status becomes
   PENDING.
10. **The admin approves.**
    - B: log in as **admin**. The dashboard card *Pending transfer approvals* shows 1.
    - On *Transfer Approvals*, the row for transfer #T shows the terms and the buyer's money. Its warnings include
      **"Agent commission is above 5% of the fee"** (9.1%), and the auction bids are listed under *Bids (4)*.
    - Rejecting with an empty reason is refused.
    - Click **Approve** and confirm.
    - *Transfer History* now lists Surafel Haile, Ethiopian Coffee → Saint George, ETB 1,100,000, agent and commission.
      Logged in as manager1, the history has no commission column.

### SQL checks after the approval (T = transfer id, N = listing id)
```sql
SELECT id, club_id, status FROM players WHERE id = 5;                           -- club 1, ACTIVE
SELECT id, club_id, status, start_date, end_date, monthly_wage, release_clause
FROM contracts WHERE player_id = 5 ORDER BY id;                                   -- id 5 club 2 TERMINATED; new: club 1 ACTIVE
                                                                                  -- 2027-01-01..2029-06-30, 120000, 5000000
SELECT club_id, from_date, to_date FROM player_club_history WHERE player_id = 5 ORDER BY id;  -- club 2 closed, club 1 open
SELECT status, fee, agent_id, agent_commission, requested_by, approved_by, transfer_date
FROM transfers WHERE id = T;                                                      -- APPROVED, 1100000, 1, 100000, 3, 1, today
SELECT club_id, source, amount, reference FROM incomes WHERE reference = 'TRF-T'; -- club 2, TRANSFER, 1100000
SELECT club_id, category, amount, status, requested_by, approved_by
FROM expenses WHERE category IN ('TRANSFER','AGENT_FEE') ORDER BY id DESC LIMIT 2;
-- club 1: TRANSFER 1100000 and AGENT_FEE 100000, both APPROVED, requested_by 3 (director1), approved_by 1 (admin)
SELECT status, cancelled_reason FROM transfer_listings WHERE id = N;              -- CLOSED
SELECT b.id, c.name, b.amount, b.bid_time FROM bids b JOIN clubs c ON c.id = b.bidding_club_id
WHERE b.listing_id = N ORDER BY b.id;                                             -- 1,000,000 / 1,010,000 / 1,100,000
SELECT end_time FROM transfer_listings WHERE id = N;                              -- later than the time you set in step 5
SELECT user_id, action, table_name, record_id FROM audit_log
WHERE table_name IN ('transfer_listings','bids','transfers','contracts','players','incomes','expenses')
ORDER BY id DESC LIMIT 20;                                     -- the closing rows have user_id 999 (system)
SELECT * FROM v_club_finance WHERE club_id IN (1, 2);          -- club 1 expenses +1,200,000, club 2 income +1,100,000
DELETE FROM bids WHERE id = 1;                                 -- as epl_app: refused (insert only)
DELETE FROM agents WHERE id = 1;                               -- as epl_app: refused
```

### More to try
- **Direct transfer**:
  - director1 → *Direct Transfer* → Biniam (Bahir Dar Kenema), fee 0, no explanation. This is refused.
  - Add an explanation. The offer is AWAITING_SELLER.
  - director3 accepts the offer on its transfer page, so it becomes AWAITING_PLAYER.
  - Biniam has no account, so the admin records his answer under *Waiting for a player without an account*.
- **Agents**: admin → *Agents*.
  - Register an agent, then register the same licence in lower case. This is refused.
  - Suspend the agent (the row turns red), then reactivate.
- **Cancel a listing**: director1 lists Abel Tesfaye. On *My Bids & Listings* → *Cancel*, an empty reason is refused;
  with a reason, the listing becomes CANCELLED. A listing that has bids cannot be cancelled.
- **Window closed**: as root, `UPDATE transfer_windows SET end_date = '2026-12-01' WHERE id = 2;`.
  - The banner says "Transfer window closed".
  - Listing, bidding and approving are refused.
  - Undo with `UPDATE transfer_windows SET end_date = '2027-01-31' WHERE id = 2;`.
- **Dashboards**:
  - director: card *Transfer market* (open bids, leading, transfers waiting for you).
  - admin: *Pending transfer approvals*.
  - player: *Transfer offers*.

## 5. Tests
| Test | What it checks |
|---|---|
| `BidServiceTest` | too low, own club, managers cannot bid, closed or ended listing, window closed, not enough funds, already leading, anti-sniping extends the end (and exactly at 2:00 it does not) |
| `TransferRulesTest` | allowed and invalid status transitions, 10% commission limit and 5% warning, contract 1–5 years, minimum next bid |
| `Stage10FlowTest` (MySQL, rolled back) | the whole auction → terms → player → approval flow, with the contracts, player move, history, income and expense amounts; closing twice creates exactly one transfer; closing without bids creates none; commission limit; suspended agent; wrong-status approval; cancel rules (403 for another club); direct offer with seller then player and the zero-fee explanation; all pages render for every role |
| `BidConcurrencyTest` (MySQL, **committed**) | two threads bid the same amount at the same moment, and exactly one is accepted. It leaves one CANCELLED auction of player 2 with one bid (reason "Concurrency test") in the test database. |
| `WebSocketSecurityTest` (real server) | STOMP CONNECT needs a director or manager session **and** the CSRF token; a message on `/topic/auction/1` reaches the subscriber; a player cannot connect |

**170 tests, all passing.**
