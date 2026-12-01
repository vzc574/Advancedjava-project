# Converting the frontend to JSP (Jakarta EE, Tomcat 10)

## 1. Shared parts → include files
Every page has the same marked blocks. Cut them out once:

| Marker in every .html | Becomes | Contents |
|---|---|---|
| `<!-- HEADER START --> … <!-- HEADER END -->` | `WEB-INF/jsp/common/header.jsp` | logo, `${sessionScope.user.fullName}`, role, logout link |
| `<!-- SIDEBAR START --> … <!-- SIDEBAR END -->` | `WEB-INF/jsp/common/sidebar.jsp` | the role's menu (see below) |
| `<!-- FOOTER START --> … <!-- FOOTER END -->` | `WEB-INF/jsp/common/footer.jsp` | footer text |
| `<!-- PAGE CONTENT START --> … END -->` | the page's own JSP | the page body |

Each page JSP then looks like this:
```jsp
<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fmt" uri="jakarta.tags.fmt" %>
<!DOCTYPE html><html lang="en"><head> ... <link rel="stylesheet" href="${pageContext.request.contextPath}/css/style.css"></head>
<body>
<jsp:include page="/WEB-INF/jsp/common/header.jsp"/>
<div class="layout">
<jsp:include page="/WEB-INF/jsp/common/sidebar.jsp"/>
  <div class="main"><main class="content"> ...page content... </main>
<jsp:include page="/WEB-INF/jsp/common/footer.jsp"/>
  </div></div>
</body></html>
```

### sidebar.jsp
The menus are listed in `SIDEBAR_MENUS` in `js/main.js` (one list per role, plus `common`). Copy each list into a `<c:if>`:
```jsp
<aside class="sidebar" id="sidebar"><nav id="sidebarNav">
  <c:set var="ctx" value="${pageContext.request.contextPath}"/>
  <c:if test="${sessionScope.user.role == 'director'}">
    <div class="nav-group-title">Club Finance</div>
    <a href="${ctx}/director/dashboard">Dashboard</a>
    <a href="${ctx}/director/income">Income</a>
    <a href="${ctx}/director/expenses">Expenses &amp; Approvals</a>
    ... (rest of SIDEBAR_MENUS.director)
  </c:if>
  <c:if test="${sessionScope.user.role == 'player'}"> ... </c:if>
  ... manager / admin / government ...
  <div class="nav-group-title">League</div> ... (SIDEBAR_MENUS.common)
</nav></aside>
<div class="sidebar-overlay" id="sidebarOverlay"></div>
```
Mark the current link `active` by passing a request attribute such as `activeMenu`.

## 2. Security
- `initPage()` in `main.js` is a demo only. Replace it with an **AuthFilter** (`@WebFilter("/*")`). It lets public pages through, sends users with no `user` in the HttpSession to `/login`, and returns 403 when the role does not match the folder (`/player/*` → player, `/director/*` → director, `/market/*` → director or manager, and so on).
- `LoginServlet` checks a **BCrypt** hash (data.js has plain "1234" only for the demo), puts the user in the session and redirects by role. `LogoutServlet` calls `session.invalidate()`.
- Every servlet takes `clubId` from the **session user**, never from the hidden form field. A director can only touch their own club.
- `ExpenseApprovalServlet` must check `approvedBy != requestedBy` on the server. The disabled button in the UI is only a hint.

## 3. data.js arrays → MySQL tables
camelCase fields become snake_case columns (`firstName` → `first_name`). Each array gets a model class, a DAO and a table:

| data.js array | Table | Notes |
|---|---|---|
| clubs | clubs | FK stadium_id |
| stadiums | stadiums | |
| users | users | password → password_hash; FK club_id, player_id (nullable) |
| players | players | status ENUM('Active','Injured','Suspended','Pending','Rejected') |
| contracts | contracts | FK player_id, club_id |
| wagePayments | wage_payments | FK contract_id; month CHAR(7) |
| incomes | incomes | source ENUM(Tickets, Sponsor, Government, TV, Merchandise) |
| expenses | expenses | FK requested_by, approved_by → users; CHECK approved_by <> requested_by |
| auditLogs | audit_logs | insert-only (written by AuditDAO in every servlet, or by DB triggers) |
| news | news | |
| fixtures | fixtures | home_score/away_score NULL until played |
| sponsorshipContracts | sponsorship_contracts | next_payment_date for overdue checks |
| adSpaces | ad_spaces | |
| budgets | budgets | UNIQUE(club_id, season, category) |
| trips, hotelBookings, transportBookings, perDiems | trips, hotel_bookings, transport_bookings, per_diems | FK trip_id |
| mealPlans | meal_plans | |
| inventoryItems, inventoryMovements | inventory_items, inventory_movements | |
| agents | agents | |
| transferListings, bids | transfer_listings, bids | |
| transfers | transfers | |
| complaints | complaints | |
| disciplineRecords | discipline_records | |
| governmentFunding | government_funding | |

All money columns use `DECIMAL(14,2)`. In JSP, show money with `ETB <fmt:formatNumber value="${x}" pattern="#,##0"/>`, which matches `formatMoney()`.

## 4. Page by page
Pattern: a **GET servlet** loads lists with a DAO, does `request.setAttribute("rows", list)` and forwards to the JSP. Each JavaScript `renderRows(...)` call becomes a `<c:forEach>` that outputs the same `<tr>`/`<td>` HTML, and each `badge(status)` becomes `<span class="badge badge-${color}">`. Totals the JS works out (sums, standings, alerts) move into SQL (`SUM … GROUP BY`, views).

| Page | GET servlet → JSP | Form(s) post to |
|---|---|---|
| index.html | HomeServlet → index.jsp (latest week, top 5 standings view, news) | – |
| login.html | LoginServlet (GET shows form) | LoginServlet |
| clubs.html | ClubListServlet | – |
| club.html?id=3 | ClubServlet reads `id` | – |
| fixtures.html | FixtureListServlet (club/week filter as GET params) | – |
| standings.html | StandingsServlet (SQL view `v_standings`) | – |
| transparency.html | TransparencyServlet (SUMs per club) | – |
| profile.html | ProfileServlet | ChangePasswordServlet |
| player-dashboard / contract / payments | PlayerDashboardServlet, PlayerContractServlet, PlayerPaymentsServlet (by session playerId) | – |
| player-complaint.html | ComplaintServlet (GET list) | ComplaintServlet |
| manager-dashboard / squad | ManagerDashboardServlet, SquadServlet | – |
| travel.html | TripServlet (GET list with bookings) | TripServlet (creates trip + hotel + transport, status Pending Approval) |
| nutrition.html | NutritionServlet | – |
| inventory.html | InventoryServlet | InventoryMovementServlet (updates quantity in one transaction) |
| director-dashboard | DirectorDashboardServlet | – |
| income.html | IncomeServlet (GET list) | IncomeServlet |
| expenses.html | ExpenseServlet (GET list) | ExpenseServlet (new), ExpenseApprovalServlet (id + decision) |
| contracts.html | ContractServlet | – |
| commercial.html | CommercialServlet (tabs are CSS only, keep the JS `setupTabs`) | – |
| budget.html | BudgetServlet (bar widths computed in JSP as % of max) | – |
| reports.html | – | ReportServlet (`format` = pdf → OpenPDF, excel → Apache POI, sends the file) |
| staff-users.html | UserServlet (GET list) | UserServlet |
| transfer-market.html | TransferMarketServlet | – |
| auction-room.html?id=2 | AuctionServlet | BidServlet + **Jakarta WebSocket** `@ServerEndpoint("/auction/{id}")` replaces the `setInterval` simulation |
| my-bids.html | MyBidsServlet | TransferListingServlet |
| transfer-history.html | TransferHistoryServlet | – |
| admin-dashboard | AdminDashboardServlet | – |
| admin-clubs.html | ClubAdminServlet | ClubServlet (insert when `id` is empty, else update) |
| player-approvals.html | PlayerApprovalServlet (GET pending) | PlayerApprovalServlet |
| transfer-approvals.html | TransferApprovalServlet (GET pending + agents) | TransferApprovalServlet (approve also updates players.club_id) |
| fixtures-manage.html | FixtureAdminServlet | FixtureServlet, FixtureResultServlet |
| discipline.html | DisciplineServlet (GET) | DisciplineServlet (5th yellow / red → sets suspension) |
| audit-log.html | AuditLogServlet (search/filter as GET params, paged) | – |
| gov-dashboard | GovDashboardServlet | – |
| gov-club-finance.html?id=3 | GovClubFinanceServlet reads `id` | – (read-only) |
| gov-funding.html | GovernmentFundingServlet (GET) | GovernmentFundingServlet |
| gov-reports.html | GovAlertServlet: one SQL query per alert type in AlertDAO | – |

## 5. What to delete from the JS when converting
- `handleDemoForm(...)` calls: the forms really post now.
- `initPage(...)`: AuthFilter handles this. Keep `setupMenuToggle()` for the mobile menu.
- `renderRows`, `computeStandings` and the alert code: replaced by `<c:forEach>` and SQL.
- Keep: `style.css`, the tabs, the live auction countdown and small client-side checks (they are only for convenience; the servlets validate again).
