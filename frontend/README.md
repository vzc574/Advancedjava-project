# EPL Manager: Ethiopian Premier League Management System (frontend)

Plain HTML, CSS and vanilla JavaScript. No frameworks, no build step and no server needed.

## How to run
Open `index.html` in a browser by double-clicking it. All links are relative, so the site works straight from the folder.

## Demo accounts (password `1234` for all)
| Username | Role | Lands on |
|---|---|---|
| player1 | player (Abel Mekonnen, Saint George) | player/player-dashboard.html |
| manager1 | manager (Head Coach, Saint George) | manager/manager-dashboard.html |
| director1 | director (Club President, Saint George) | director/director-dashboard.html |
| finance1 | director (Finance Director, Saint George) | director/director-dashboard.html |
| admin | league admin | admin/admin-dashboard.html |
| gov | government auditor | government/gov-dashboard.html |

Every club also has `directorN` and `managerN` (N = club id 2–16). For example, `director7` is the director of Mekelle 70 Enderta.

**Try the approval rule:** log in as `director1` and open Expenses. The request director1 made has its Approve button disabled. Log in as `finance1` to approve it.

## Folders
```
frontend/
  index.html login.html clubs.html club.html fixtures.html standings.html transparency.html profile.html
  player/     player-dashboard, player-contract, player-payments, player-complaint
  manager/    manager-dashboard, squad, travel, nutrition, inventory
  director/   director-dashboard, income, expenses, contracts, commercial, budget, reports, staff-users
  market/     transfer-market, auction-room, my-bids, transfer-history
  admin/      admin-dashboard, admin-clubs, player-approvals, transfer-approvals, fixtures-manage, discipline, audit-log
  government/ gov-dashboard, gov-club-finance, gov-funding, gov-reports
  css/style.css    one shared stylesheet
  js/data.js       ALL fake data (the only place data lives)
  js/main.js       login check, header, sidebar menus, helpers (formatMoney, badge, renderRows ...)
  images/          empty for now: logos and player photos go here later
```

## Notes
- The demo "today" is `DEMO_TODAY = "2026-12-01"` in `data.js`. It is used for "contract ends within 90 days", "overdue" and similar checks. Auction countdowns use the real clock.
- Forms do not post anywhere in the demo. `handleDemoForm()` in `main.js` catches the submit, checks the fields and updates the in-memory data. Changes are lost on reload, which is expected.
- See `JSP-CONVERSION.md` for how every page maps to Servlets, JSPs and MySQL tables.
