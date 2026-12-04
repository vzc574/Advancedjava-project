# User acceptance test (UAT) checklist

Run on the **real server** (prod profile, HTTPS) with test accounts of every role, before the system is handed over.
Tick each line; write the problem next to a failing one. Use one test club (A) and a second club (B).

Tester: ______________________   Date: ____/____/________   Version / build: ______________

## 0. Before you start
- [ ] `https://` address opens with a valid certificate; `http://` redirects to `https://`
- [ ] Admin created the test users: director A, manager A, player A (with account), director B, government user
- [ ] Every test user changed the temporary password at the first login (only *My Profile* opened before)
- [ ] Login page shows NO demo accounts table

## 1. Public pages (not logged in)
- [ ] **Home**: league name / logo from settings, latest results, next matches, table, news
- [ ] **Clubs**: all clubs with logo / colours; **club page**: stadium, squad, trophies, description
- [ ] **Fixtures & Results**: all matches; a played match shows scorers and cards
- [ ] **League Table**: points, goal difference, form; top scorers list
- [ ] **Transparency**: one row per club; **CSV download** opens in Excel, no formulas executed
- [ ] **News** article opens
- [ ] **Players**: cards with rating badge; search a name; filter club / position / age / nationality / minimum overall; sort; next page
- [ ] **Player profile**: all four tabs; age shown (no date of birth); injured player shows "Unavailable" without the injury; no wage, contract or fee anywhere; unknown id → not found
- [ ] **Compare** two players: better values highlighted
- [ ] **Statistics**: six tables, season selector; **Trophies**: winners per trophy, awards per season
- [ ] A role page (e.g. `/director/dashboard`) → login page
- [ ] Unknown address `/abc` → friendly "not found" page with a back link
- [ ] **EN / አማ** switch works and is kept after reload

## 2. Every logged-in user
- [ ] Login with a wrong password 5 × → "blocked for 15 minutes"; correct password works again after the time
- [ ] **My Profile**: change password – too short / only letters → refused; letters + digits → "changed"
- [ ] **My Profile**: upload a profile picture → shown in the header; remove it
- [ ] Logout → back button does not show the old page content; a POST form from before logout is refused
- [ ] Opening a page of another role → "Access denied" (403) page

## 3. Player
- [ ] **Dashboard**: next match, contract end, amount owed, statistics
- [ ] **My Contract**: current contract (wage ETB, dd/MM/yyyy dates, release clause, bonus terms) and history
- [ ] **My Payments**: months with due / paid / status; matches what the director recorded (§5)
- [ ] **Report Unpaid Wages**: file a complaint → status OPEN; visible to admin (§6)
- [ ] **Transfer Offers**: an offer from §5 is shown; **Accept** / **Reject** with a note works once
- [ ] **Dashboard**: overall rating card (or "Not enough matches") and **View my public profile**

## 4. Team manager (club A)
- [ ] **Dashboard**: squad by position, injuries, contracts ending, next matches, low stock
- [ ] **Squad**: upload a player photo (PNG) → shown; a renamed `.exe` / `.svg` is refused
- [ ] **Squad → Edit profile**: height 250 refused; valid height, weight, foot, bio → shown on the public profile; a club-B player id → Access denied
- [ ] **Travel**: create a trip (hotel, transport, players) → PENDING; after director approval: **Complete** with real costs and receipt; over budget needs an explanation
- [ ] **Nutrition**: weekly plan; food budget request only once per week
- [ ] **Inventory**: add item; issue to a player, return, record a loss, stock check; low stock warning
- [ ] **Expense Requests**: request with receipt (PDF) → PENDING; too-big file (> 5 MB) refused
- [ ] **Transfer Market / Bids & Listings / Transfer History**: visible, but no bid / list buttons

## 5. Club director (club A)
- [ ] **Dashboard**: income, spending, unpaid wages, pending approvals agree with the other pages
- [ ] **Income**: record income → listed; **Reverse** with reason → a reversal row, total corrected, original unchanged
- [ ] **Expenses & Approvals**: approve the manager's request; reject another with reason; cannot approve an own request; **Mark paid** with reference; receipt opens
- [ ] **Wages**: month list; **Pay** partial → PARTIAL, rest → PAID; missing reference / future date refused
- [ ] **Trip Approvals**: approve the manager's trip → expenses created; reject another with reason
- [ ] **Contracts**: search, "ending soon" filter, contract detail with wage history
- [ ] **Contracts → Register a player**: under 16 / used national ID / taken shirt number refused; valid → PENDING (admin §6)
- [ ] **Contracts → New contract** for the approved player → ACTIVE; a second running contract refused
- [ ] **Commercial**: sponsorship contract with schedule; receive a payment once; ad space sell + pay; end a contract early
- [ ] **Budget**: plan all categories; use % and forecast shown; change is in the audit log with old / new value
- [ ] **Reports**: every report as PDF and Excel opens; download is in the audit log
- [ ] **Squad**: photo upload works
- [ ] **Club Profile**: request new colours / logo → "pending"; second request refused until decided
- [ ] **Staff & Users**: create a manager account → temporary password shown once; reset password; deactivate (user logged out)
- [ ] **Transfer Market**: list a player (auction); director B bids; a bid in the last 2 minutes extends the end; live updates without reload
- [ ] **My Bids & Listings**: own listings and bids with countdowns; cancel a listing without bids needs a reason
- [ ] **Direct Transfer**: offer for a club-B player → B accepts → player accepts → admin decides (§6)
- [ ] **IDOR check**: change the id in the address bar to a club-B contract / expense / trip → "Access denied"

## 6. League administrator
- [ ] **Dashboard**: pending counts link to the right pages
- [ ] **Clubs**: create / edit; club name must be unique; **Licence**: checks shown, failing checks need a note
- [ ] **Club Profile Requests**: current vs requested side by side; reject needs a reason; approve → public club page changes
- [ ] **Stadiums**: create / edit with photo
- [ ] **Player Approvals**: the registration from §5 with warnings; reject needs ≥ 5 characters; approve → ACTIVE
- [ ] **Complaints**: the player's complaint → In review → Resolved with note; player sees the status
- [ ] **Transfer Approvals**: warnings listed; approve → player moves club, contracts closed / created, fee income / expense booked
- [ ] **Agents**: register; suspend (confirmation asked)
- [ ] **Fixtures & Results**: generate / edit fixtures; **Enter Results**: match sheet (11 starters each, goals, own goal, cards) → table and top scorers update; edit within 7 days
- [ ] **Discipline**: 5th yellow / red card ban appears; manual ban and reduction with reason; suspended player cannot be selected
- [ ] **Audit Log**: filters (user, action, table, dates); CSV export; every action of this test is listed with IP
- [ ] **News**: draft → publish → visible publicly; delete asks for confirmation
- [ ] **TV Rights**: distribute once (confirmation); second time refused; clubs see the income
- [ ] **Users**: create director / government user; reset password; deactivate
- [ ] **Photos**: remove a player photo with reason → gone on the squad page, audited
- [ ] **System Settings**: name, footer, logo (PNG ≤ 1 MB, SVG refused), season (wrong format refused) → shown everywhere
- [ ] **Trophies**: new trophy; assign a cup to a club for a season; the same trophy + season again → refused; complete season → **Confirm champion**; remove a winner with a reason → audit log
- [ ] **Awards**: suggestions shown; **Use** fills the form; player of the month without month → refused; give + remove with reason → audit log; award visible on the profile
- [ ] **Transfer History**: all transfers with fees

## 7. Government
- [ ] **Dashboard**: every club with risk colour; reasons shown for yellow / red
- [ ] **Government Funding**: record funding; correction creates a new row referring to the old one
- [ ] **Alerts & Reports**: alerts from this test (e.g. unpaid wages, cash without receipt, reversal) are listed; **Review** with note → reviewed; reports download
- [ ] **Club Finance**: club A detail matches the director's pages
- [ ] **Audit Log**: read only, same entries as the admin view
- [ ] **Transfer History**: visible
- [ ] Cannot open any `/admin/…` or `/director/…` page (403)

## 8. Operations (IT)
- [ ] `curl https://<domain>/actuator/health` → `{"status":"UP"}` without details; `/actuator/env` → 404
- [ ] Response headers contain Content-Security-Policy, X-Frame-Options DENY, Strict-Transport-Security
- [ ] `sudo mysql epl_management < db/verify_grants.sql`: INSERT ONLY tables listed, section 3 empty
- [ ] Nightly backup file exists in `/var/backups/epl/daily` AND at the second location
- [ ] `epl-restore-test.sh` → "OK: backup … can be restored"
- [ ] Stop the application → health check e-mail / syslog entry within 5 minutes; service restarted
- [ ] `ADMIN_INITIAL_PASSWORD` removed from the environment file
- [ ] Server, MySQL (`SELECT NOW()`) and application show the same Addis Ababa time

## Sign-off
| Role | Name | Result (OK / with remarks) | Signature |
|---|---|---|---|
| League (admin) | | | |
| Club representative | | | |
| Government | | | |
| IT / operations | | | |
