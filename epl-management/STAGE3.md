# Stage 3 – Login and security

## What was added
| File | Job |
|---|---|
| `security/UserPrincipal` | the logged-in user in the session (id, username, fullName, role, clubId, clubName, playerId, active); authority `ROLE_<role>` |
| `security/CustomUserDetailsService` | loads the user from `users`; missing or inactive → `UsernameNotFoundException` |
| `security/CurrentUser` | `currentUser.id()`, `.role()`, `.clubId()`, `.playerId()` for controllers/services. **clubId only ever comes from here.** |
| `security/RoleUrls` | role → dashboard URL |
| `security/RoleBasedSuccessHandler` | after login: reset the failure counter, audit LOGIN with the IP, redirect to the role's dashboard |
| `security/LoginFailureHandler` | audit the failed login (user_id NULL if unknown, typed username in new_value), count it, `/login?error` or `/login?blocked` |
| `security/LoginAttemptService` | 5 failures in 15 min → blocked 15 min (in memory; see the comment in the class) |
| `security/AuditLogoutHandler` | audit LOGOUT |
| `config/SecurityConfig` | URL rules, form login, logout, CSRF, session fixation, 1 session per user, 403 page |
| `controller/LoginController` | GET /login |
| `controller/DashboardController` | GET /dashboard (redirect) + the 5 dashboards (TEMPORARY, data still from data.js); GET / → /dashboard or /login (TEMPORARY until the home page) |
| `controller/ProfileController` + `service/AccountService` + `dto/PasswordChangeForm` | GET /profile, POST /profile/password |
| `controller/ErrorPageController` | /error/403 |
| `controller/CurrentUserAdvice` | puts a read-only copy of the user into every page (`var EPL_USER`) for the scripts |
| `templates/fragments/header.html, sidebar.html, footer.html` | shared layout |
| `templates/login.html, profile.html, */…-dashboard.html` | converted pages |
| `templates/error/403.html, 404.html, 500.html` | error pages |
| `static/js/main.js` | fake login removed, `startPage()` and `url()` added |
| `tools/thymeleaf_layout.py` | converts the shared parts of the other pages |

`pom.xml` needs **no change**: Spring Boot 4.2 manages `thymeleaf-extras-springsecurity6` **3.1.7.RELEASE**, the version for Spring Security 6 *and* 7 (there is no "springsecurity7" artifact). Tests confirm `sec:authorize` / `sec:authentication` work with Spring Security 7.2.

## URL of every page (no .html)
| Old file | URL | Who |
|---|---|---|
| index.html | `/` | everyone |
| clubs.html, club.html?id=3 | `/clubs`, `/club/3` | everyone |
| fixtures.html, standings.html, transparency.html | `/fixtures`, `/standings`, `/transparency` | everyone |
| login.html | `/login` | everyone |
| profile.html | `/profile` | logged in |
| player/player-dashboard, -contract, -payments, -complaint | `/player/dashboard`, `/player/contract`, `/player/payments`, `/player/complaint` | PLAYER |
| manager/manager-dashboard, squad, travel, nutrition, inventory | `/manager/dashboard`, `/manager/squad`, … | MANAGER |
| director/director-dashboard, income, expenses, contracts, commercial, budget, reports, staff-users | `/director/dashboard`, `/director/income`, … | DIRECTOR |
| market/transfer-market, auction-room?id=2, my-bids | `/market/transfer-market`, `/market/auction-room/2`, `/market/my-bids` | DIRECTOR, MANAGER |
| market/transfer-history | `/market/transfer-history` | DIRECTOR, MANAGER, ADMIN, GOVERNMENT |
| admin/admin-dashboard, admin-clubs, player-approvals, transfer-approvals, fixtures-manage, discipline, audit-log | `/admin/dashboard`, `/admin/clubs`, `/admin/player-approvals`, `/admin/transfer-approvals`, `/admin/fixtures`, `/admin/discipline`, `/admin/audit-log` | ADMIN |
| government/gov-dashboard, gov-club-finance?id=1, gov-funding, gov-reports | `/government/dashboard`, `/government/club-finance/1`, `/government/funding`, `/government/reports` | GOVERNMENT |
| – | `/test-db` | ADMIN |

Pages without a controller yet show the 404 page (logged in) or the login page (visitors).

## Converting the other pages (Stages 4–8)
Run the converter on a page, then fix the links it lists:
```bash
python3 tools/thymeleaf_layout.py src/main/resources/templates/director/income.html
```
It does exactly this find/replace (you can also do it by hand):

| Find | Replace with |
|---|---|
| `<html lang="en">` | `<html lang="en" xmlns:th="http://www.thymeleaf.org" xmlns:sec="http://www.thymeleaf.org/extras/spring-security">` |
| `<link rel="stylesheet" href="../css/style.css">` | `<link rel="stylesheet" href="/css/style.css" th:href="@{/css/style.css}">` |
| everything from `<!-- HEADER START -->` to `<!-- HEADER END -->` | `<!-- HEADER START -->`<br>`<header th:replace="~{fragments/header :: header}"></header>`<br>`<!-- HEADER END -->` |
| everything from `<!-- SIDEBAR START -->` to `<!-- SIDEBAR END -->` | `<!-- SIDEBAR START -->`<br>`<th:block th:replace="~{fragments/sidebar :: sidebar}"></th:block>`<br>`<!-- SIDEBAR END -->` |
| everything from `<!-- FOOTER START -->` to `<!-- FOOTER END -->` | `<!-- FOOTER START -->`<br>`<footer th:replace="~{fragments/footer :: footer}"></footer>`<br>`<!-- FOOTER END -->` |
| `<script src="../js/data.js"></script>` | `<script th:replace="~{fragments/footer :: currentUser}"></script>`<br>`<script src="/js/data.js" th:src="@{/js/data.js}"></script>` |
| `<script src="../js/main.js"></script>` | `<script src="/js/main.js" th:src="@{/js/main.js}"></script>` |
| `initPage(["director"])` (any initPage) | `startPage()` |
| `href="income.html"` in the HTML | `href="/director/income" th:href="@{/director/income}"` |
| `'<a href="contracts.html">'` inside JavaScript | `'<a href="' + url("director/contracts") + '">'` |

In the root pages the paths have no `../` (`css/style.css`, `js/data.js`) – the converter handles both.
When a page gets real data (Stage 6+), its `<script>` that reads data.js is replaced by `th:each` / `th:text`,
and the form gets `th:action="@{/director/expenses}"` (the CSRF token is then added automatically).

## What was deleted from main.js
Lines 1–302 of the old file were replaced by a short block. Removed:
`EPL_FOLDERS`, `getBase()`, `BASE`, `currentPagePath()`, `DASHBOARDS`, `SIDEBAR_MENUS`,
the whole SESSION section (`SESSION_PREFIX`, `LOGGED_OUT`, `cleanSessionHash()`, `forgetStoredUser()`,
`getCurrentUser()`, `saveCurrentUser()`, `logout()`, `sessionHash()`, `goTo()`, the click listener that
added `#u=…` to links, the `hashchange` listener), `initPage()`, `renderHeader()`, `renderSidebar()`.
Added: `CURRENT_USER = window.EPL_USER`, `url(path)`, `startPage()`, `highlightCurrentLink()`.
Kept unchanged: `setupMenuToggle()` and every helper from "FORMAT HELPERS" down (formatMoney, formatDate,
badge, renderRows, statCard, setupTabs, handleDemoForm, computeStandings, …).
The standalone demo in `~/epl-manager/frontend` keeps its old main.js and still works on its own.

## Automatic tests
`./mvnw test` (MySQL must be running) runs:
- `LoginAttemptServiceTest` – the 5-in-15-minutes rule with a fake clock
- `SecurityFlowTest` – the whole list below against the real database, rolled back afterwards

## Manual test list
Start the app, open http://localhost:8080/login
1. Log in as **admin**, **gov**, **director1**, **manager1**, **player1** (password `1234`).
   Each lands on its dashboard: `/admin/dashboard`, `/government/dashboard`, `/director/dashboard`,
   `/manager/dashboard`, `/player/dashboard`. The header shows the full name, role and club; the sidebar
   shows only that role's menu. (Dashboard numbers are still the demo data from data.js.)
2. As **player1** open http://localhost:8080/director/expenses → the **403 – Access denied** page.
   http://localhost:8080/test-db → 403 too (admin only).
3. Log out. Type username **manager2** and a wrong password 5 times → *"Too many failed logins … blocked for
   15 minute(s)"*. Now the right password (1234) is refused as well. (Restarting the app clears the block.)
4. Log in as director1, press **Logout** → back on `/login?logout` with *"You have been logged out."*
   The browser Back button does not show the dashboard any more.
5. Log in as director1 → **My Profile** → change the password: try a wrong current password, a short one
   and two different new ones (each shows a message), then a correct change (min 8 characters) →
   *"Your password has been changed."* Log out, log in with **1234** (refused) and with the new password (works).
   To get 1234 back for the demo, run in MySQL:
   `UPDATE users SET password_hash='$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6' WHERE username='director1';`
6. Log in as gov in two different browsers → the first one is sent to `/login?expired` on its next click.
7. Check the audit log:
   ```sql
   SELECT id, user_id, action, table_name, record_id, old_value, new_value, ip_address, timestamp
   FROM audit_log ORDER BY id DESC LIMIT 30;
   ```
   You should see `LOGIN … Logged in`, `LOGIN … FAILED login for username 'manager2'` (and `(blocked)`),
   `LOGIN` with `user_id` NULL for an unknown username, `LOGOUT … Logged out`, and
   `UPDATE users … password_hash / password changed` – never a password or a hash.
