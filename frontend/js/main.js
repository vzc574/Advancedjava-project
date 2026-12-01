/* =====================================================================
   EPL Manager - shared script (js/main.js)
   ---------------------------------------------------------------------
   - login check (sessionStorage) and logout
   - header user box and role-based sidebar
   - small helpers: formatMoney, formatDate, badge, renderRows, tabs ...

   SECURITY NOTE: the checks in this file are only for the demo.
   Real security will be done by a Java Servlet Filter (AuthFilter)
   that checks the HttpSession and the user's role on every request
   before the JSP is shown. Never trust checks made in the browser.
   ===================================================================== */

/* ---------- paths ---------- */
var EPL_FOLDERS = ["player", "manager", "director", "admin", "government", "market"];

/* "../" when the page is inside a role folder, "" when it is in the root */
function getBase() {
  var parts = window.location.pathname.split("/");
  var folder = parts[parts.length - 2];
  return EPL_FOLDERS.indexOf(folder) >= 0 ? "../" : "";
}
var BASE = getBase();

/* page path relative to the root, e.g. "director/income.html" */
function currentPagePath() {
  var parts = window.location.pathname.split("/");
  var file = parts[parts.length - 1] || "index.html";
  return BASE ? parts[parts.length - 2] + "/" + file : file;
}

/* where each role lands after login */
var DASHBOARDS = {
  player: "player/player-dashboard.html",
  manager: "manager/manager-dashboard.html",
  director: "director/director-dashboard.html",
  admin: "admin/admin-dashboard.html",
  government: "government/gov-dashboard.html"
};

/* =====================================================================
   SIDEBAR MENUS (one list per role)
   JSP later: sidebar.jsp shows one of these blocks with
   <c:if test="${sessionScope.user.role == 'director'}"> ... </c:if>
   ===================================================================== */
var SIDEBAR_MENUS = {
  public: [
    { group: "League" },
    { label: "Home", href: "index.html" },
    { label: "Clubs", href: "clubs.html" },
    { label: "Fixtures & Results", href: "fixtures.html" },
    { label: "League Table", href: "standings.html" },
    { label: "Transparency", href: "transparency.html" },
    { group: "Account" },
    { label: "Login", href: "login.html" }
  ],
  player: [
    { group: "My Area" },
    { label: "Dashboard", href: "player/player-dashboard.html" },
    { label: "My Contract", href: "player/player-contract.html" },
    { label: "My Payments", href: "player/player-payments.html" },
    { label: "Report Unpaid Wages", href: "player/player-complaint.html" }
  ],
  manager: [
    { group: "Team" },
    { label: "Dashboard", href: "manager/manager-dashboard.html" },
    { label: "Squad", href: "manager/squad.html" },
    { label: "Travel", href: "manager/travel.html" },
    { label: "Nutrition", href: "manager/nutrition.html" },
    { label: "Inventory", href: "manager/inventory.html" },
    { group: "Transfer Market" },
    { label: "Transfer Market", href: "market/transfer-market.html" },
    { label: "Bids & Listings", href: "market/my-bids.html" },
    { label: "Transfer History", href: "market/transfer-history.html" }
  ],
  director: [
    { group: "Club Finance" },
    { label: "Dashboard", href: "director/director-dashboard.html" },
    { label: "Income", href: "director/income.html" },
    { label: "Expenses & Approvals", href: "director/expenses.html" },
    { label: "Contracts", href: "director/contracts.html" },
    { label: "Commercial", href: "director/commercial.html" },
    { label: "Budget", href: "director/budget.html" },
    { label: "Reports", href: "director/reports.html" },
    { group: "Club" },
    { label: "Staff & Users", href: "director/staff-users.html" },
    { group: "Transfer Market" },
    { label: "Transfer Market", href: "market/transfer-market.html" },
    { label: "My Bids & Listings", href: "market/my-bids.html" },
    { label: "Transfer History", href: "market/transfer-history.html" }
  ],
  admin: [
    { group: "League Admin" },
    { label: "Dashboard", href: "admin/admin-dashboard.html" },
    { label: "Clubs", href: "admin/admin-clubs.html" },
    { label: "Player Approvals", href: "admin/player-approvals.html" },
    { label: "Transfer Approvals", href: "admin/transfer-approvals.html" },
    { label: "Fixtures & Results", href: "admin/fixtures-manage.html" },
    { label: "Discipline", href: "admin/discipline.html" },
    { label: "Audit Log", href: "admin/audit-log.html" },
    { label: "Transfer History", href: "market/transfer-history.html" }
  ],
  government: [
    { group: "Government" },
    { label: "Dashboard", href: "government/gov-dashboard.html" },
    { label: "Government Funding", href: "government/gov-funding.html" },
    { label: "Alerts & Reports", href: "government/gov-reports.html" },
    { label: "Club Finance", href: "government/gov-club-finance.html?id=1" },
    { label: "Transfer History", href: "market/transfer-history.html" }
  ],
  /* added under every logged-in role */
  common: [
    { group: "League" },
    { label: "Home", href: "index.html" },
    { label: "Clubs", href: "clubs.html" },
    { label: "Fixtures & Results", href: "fixtures.html" },
    { label: "League Table", href: "standings.html" },
    { label: "Transparency", href: "transparency.html" },
    { group: "Account" },
    { label: "My Profile", href: "profile.html" }
  ]
};

/* =====================================================================
   SESSION (demo only). Java later: HttpSession attribute "user".

   Problem: when the files are opened directly (file://), Firefox and
   Firefox-based browsers treat every folder as a separate site, so a
   login saved by login.html is not visible in player/ or director/.

   Solution for the demo - the login travels in 3 ways:
     1. in the link itself: every internal link gets "#u=<userId>"
        (or "#out" after logout) - works in every browser
     2. window.name (stays with the browser tab)
     3. sessionStorage (for typed addresses in the same folder)
   With Tomcat all pages are one website and the HttpSession is used,
   so none of this is needed there.
   ===================================================================== */
var SESSION_PREFIX = "EPL_USER:";
var LOGGED_OUT = "EPL_LOGGED_OUT";
var CURRENT_USER = null;

/* remove "#u=3" / "#out" from the address bar after reading it */
function cleanSessionHash() {
  try {
    history.replaceState(null, "", window.location.pathname + window.location.search);
  } catch (e) { /* not allowed in this browser - harmless */ }
}

function forgetStoredUser() {
  try { sessionStorage.removeItem("eplUser"); } catch (e) { /* storage blocked */ }
  window.name = LOGGED_OUT;
}

function getCurrentUser() {
  /* 1. user passed in the link (#u=3) or logout marker (#out) */
  var hash = window.location.hash;
  var m = /^#u=(\d+)$/.exec(hash);
  if (m && findById(users, m[1])) {
    saveCurrentUser(findById(users, m[1]));
    cleanSessionHash();
  } else if (hash === "#out") {
    forgetStoredUser();
    cleanSessionHash();
    return null;
  }

  /* 2. window.name, 3. sessionStorage */
  var raw = null;
  var name = String(window.name || "");
  if (name.indexOf(SESSION_PREFIX) === 0) {
    /* window.name is the newest login: copy it into this folder's storage */
    raw = name.substring(SESSION_PREFIX.length);
    try { sessionStorage.setItem("eplUser", raw); } catch (e) { /* storage blocked - window.name still works */ }
  } else if (name === LOGGED_OUT) {
    /* user logged out on another page: forget this folder's copy too */
    try { sessionStorage.removeItem("eplUser"); } catch (e) { /* storage blocked */ }
    return null;
  } else {
    try { raw = sessionStorage.getItem("eplUser"); } catch (e) { raw = null; }
  }
  try {
    return raw ? JSON.parse(raw) : null;
  } catch (e) {
    return null;
  }
}

function saveCurrentUser(user) {
  /* never keep the password in the session */
  var safe = JSON.stringify({
    id: user.id, username: user.username, fullName: user.fullName, role: user.role,
    clubId: user.clubId, playerId: user.playerId, title: user.title
  });
  try { sessionStorage.setItem("eplUser", safe); } catch (e) { /* storage blocked */ }
  window.name = SESSION_PREFIX + safe;
}

function logout() {
  /* Java later: LogoutServlet calls session.invalidate() */
  CURRENT_USER = null;
  forgetStoredUser();
  window.location.href = BASE + "login.html#out";
}

/* "#u=3" when logged in, "#out" when not */
function sessionHash() {
  return CURRENT_USER ? "#u=" + CURRENT_USER.id : "#out";
}

/* use this instead of window.location.href = ... inside the pages */
function goTo(url) {
  window.location.href = url.split("#")[0] + sessionHash();
}

/* add the session to every internal link the moment it is clicked
   (also works for links that were created later by JavaScript) */
document.addEventListener("click", function (e) {
  var a = e.target.closest ? e.target.closest("a[href]") : null;
  if (!a || a.target) return;
  var href = a.getAttribute("href");
  if (!href || href.charAt(0) === "#" || /^(https?:|mailto:|tel:|javascript:)/i.test(href)) return;
  if (!/\.html(\?|#|$)/.test(href)) return;
  a.setAttribute("href", href.split("#")[0] + sessionHash());
}, true);

/* a link to the page you are already on only changes the "#": tidy it */
window.addEventListener("hashchange", function () {
  if (/^#(u=\d+|out)$/.test(window.location.hash)) cleanSessionHash();
});

/* =====================================================================
   initPage(roles) - call at the top of every page script.
   roles: "public" (no login needed), "any" (any logged-in user)
          or an array like ["director"].
   Not logged in / wrong role -> redirect to login.html
   (Java later: AuthFilter does this on the server.)
   ===================================================================== */
function initPage(roles) {
  var user = getCurrentUser();
  CURRENT_USER = user;
  if (roles !== "public") {
    if (!user) {
      goTo(BASE + "login.html?error=login");
      throw new Error("EPL_REDIRECT: not logged in");
    }
    if (roles !== "any" && roles.indexOf(user.role) === -1) {
      goTo(BASE + "login.html?error=role");
      throw new Error("EPL_REDIRECT: wrong role");
    }
  }
  renderHeader(user);
  renderSidebar(user);
  setupMenuToggle();
  return user;
}

function renderHeader(user) {
  var box = document.getElementById("headerUser");
  if (!box) return;
  if (!user) {
    box.innerHTML = '<a class="btn btn-primary btn-sm" href="' + BASE + 'login.html">Login</a>';
    return;
  }
  var club = user.clubId ? findById(clubs, user.clubId) : null;
  var roleText = user.role + (club ? " &middot; " + escapeHtml(club.name) : "");
  box.innerHTML =
    '<div class="user-info"><span class="user-name">' + escapeHtml(user.fullName) + "</span>" +
    '<span class="user-role">' + roleText + "</span></div>" +
    '<a class="btn btn-outline btn-sm" href="' + BASE + DASHBOARDS[user.role] + '">Dashboard</a>' +
    '<button type="button" class="btn btn-danger btn-sm" id="logoutBtn">Logout</button>';
  document.getElementById("logoutBtn").addEventListener("click", logout);
}

function renderSidebar(user) {
  var nav = document.getElementById("sidebarNav");
  if (!nav) return;
  var items = user ? SIDEBAR_MENUS[user.role].concat(SIDEBAR_MENUS.common) : SIDEBAR_MENUS.public;
  var current = currentPagePath();
  var html = "";
  items.forEach(function (item) {
    if (item.group) {
      html += '<div class="nav-group-title">' + item.group + "</div>";
      return;
    }
    var file = item.href.split("?")[0];
    var active = file === current ? ' class="active"' : "";
    html += '<a href="' + BASE + item.href + '"' + active + ">" + item.label + "</a>";
  });
  nav.innerHTML = html;
}

function setupMenuToggle() {
  var btn = document.getElementById("menuToggle");
  var overlay = document.getElementById("sidebarOverlay");
  if (btn) {
    btn.addEventListener("click", function () { document.body.classList.toggle("sidebar-open"); });
  }
  if (overlay) {
    overlay.addEventListener("click", function () { document.body.classList.remove("sidebar-open"); });
  }
}

/* =====================================================================
   FORMAT HELPERS
   ===================================================================== */
var MONTHS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];
var MONTHS_LONG = ["January", "February", "March", "April", "May", "June", "July", "August",
  "September", "October", "November", "December"];

/* 25000 -> "ETB 25,000" */
function formatMoney(amount) {
  var n = Math.round(Number(amount) || 0);
  var sign = n < 0 ? "-" : "";
  return "ETB " + sign + Math.abs(n).toLocaleString("en-US");
}

/* "2026-11-12" -> "12 Nov 2026" */
function formatDate(value) {
  if (!value) return "-";
  var p = String(value).substring(0, 10).split("-");
  return parseInt(p[2], 10) + " " + MONTHS[parseInt(p[1], 10) - 1] + " " + p[0];
}

/* "2026-11-12T15:00:00" -> "12 Nov 2026, 15:00" */
function formatDateTime(value) {
  if (!value) return "-";
  var time = String(value).length > 10 ? String(value).substring(11, 16) : "";
  return formatDate(value) + (time ? ", " + time : "");
}

/* "2026-10" -> "October 2026" */
function formatMonth(value) {
  var p = String(value).split("-");
  return MONTHS_LONG[parseInt(p[1], 10) - 1] + " " + p[0];
}

function escapeHtml(text) {
  if (text === null || text === undefined) return "";
  return String(text)
    .replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;").replace(/'/g, "&#39;");
}

/* status -> coloured badge. green = paid/approved, yellow = pending, red = unpaid/rejected/late */
var BADGE_COLORS = {
  green: ["paid", "approved", "active", "played", "resolved", "completed", "confirmed", "winning", "registered", "sold", "won"],
  yellow: ["pending", "pending approval", "in review", "requested", "scheduled", "injured", "available", "open", "ending soon"],
  red: ["unpaid", "rejected", "late", "suspended", "overdue", "outbid", "red", "over budget", "low stock", "expired"],
  blue: ["info"],
  grey: ["closed", "ended", "inactive"]
};

function badge(status, forceColor) {
  var color = forceColor || "grey";
  if (!forceColor) {
    var key = String(status).toLowerCase();
    Object.keys(BADGE_COLORS).forEach(function (c) {
      if (BADGE_COLORS[c].indexOf(key) >= 0) color = c;
    });
  }
  return '<span class="badge badge-' + color + '">' + escapeHtml(status) + "</span>";
}

/* =====================================================================
   DATA LOOKUP HELPERS (Java later: JOINs in the DAO SQL)
   ===================================================================== */
function findById(list, id) {
  id = Number(id);
  for (var i = 0; i < list.length; i++) {
    if (list[i].id === id) return list[i];
  }
  return null;
}

function clubName(id) {
  var c = findById(clubs, id);
  return c ? c.name : "-";
}

function playerName(id) {
  var p = findById(players, id);
  return p ? p.firstName + " " + p.lastName : "-";
}

function userName(id) {
  var u = findById(users, id);
  return u ? u.fullName : "-";
}

function stadiumName(id) {
  var s = findById(stadiums, id);
  return s ? s.name : "-";
}

function getParam(name) {
  return new URLSearchParams(window.location.search).get(name);
}

function sumBy(list, field) {
  var total = 0;
  list.forEach(function (row) { total += Number(row[field]) || 0; });
  return total;
}

/* =====================================================================
   DATE HELPERS - "today" is DEMO_TODAY from data.js
   ===================================================================== */
function toDate(value) {
  var p = String(value).substring(0, 10).split("-");
  return new Date(Number(p[0]), Number(p[1]) - 1, Number(p[2]));
}

function today() {
  return toDate(DEMO_TODAY);
}

function daysUntil(value) {
  return Math.round((toDate(value) - today()) / 86400000);
}

function calcAge(dateOfBirth) {
  var dob = toDate(dateOfBirth);
  var t = today();
  var age = t.getFullYear() - dob.getFullYear();
  if (t.getMonth() < dob.getMonth() || (t.getMonth() === dob.getMonth() && t.getDate() < dob.getDate())) age--;
  return age;
}

/* live countdown for auctions - uses the real clock */
function countdownInfo(endTime) {
  var ms = new Date(endTime) - new Date();
  if (ms <= 0) return { text: "Ended", cls: "countdown ended" };
  var s = Math.floor(ms / 1000);
  var d = Math.floor(s / 86400);
  var h = Math.floor((s % 86400) / 3600);
  var m = Math.floor((s % 3600) / 60);
  var sec = s % 60;
  var pad = function (x) { return x < 10 ? "0" + x : String(x); };
  var text = (d > 0 ? d + "d " : "") + pad(h) + ":" + pad(m) + ":" + pad(sec);
  return { text: text, cls: "countdown" + (ms < 86400000 ? " ending" : "") };
}

/* =====================================================================
   RENDER HELPERS
   ===================================================================== */

/* a right-aligned number cell for renderRows */
function num(html) {
  return { html: html, cls: "num" };
}

/* Fill a <tbody> from an array.
   rowFn(row) returns an array of cells (string or {html, cls}).
   rowClassFn(row) optional, returns a class for the <tr>. */
function renderRows(tbodyId, list, rowFn, emptyText, rowClassFn) {
  var tbody = document.getElementById(tbodyId);
  var cols = tbody.closest("table").querySelectorAll("thead th").length || 1;
  if (!list.length) {
    tbody.innerHTML = '<tr><td class="empty" colspan="' + cols + '">' + (emptyText || "No records found.") + "</td></tr>";
    return;
  }
  var html = "";
  list.forEach(function (row) {
    var cls = rowClassFn ? rowClassFn(row) : "";
    html += "<tr" + (cls ? ' class="' + cls + '"' : "") + ">";
    rowFn(row).forEach(function (cell) {
      if (cell && typeof cell === "object") {
        html += '<td class="' + cell.cls + '">' + cell.html + "</td>";
      } else {
        html += "<td>" + (cell === null || cell === undefined ? "" : cell) + "</td>";
      }
    });
    html += "</tr>";
  });
  tbody.innerHTML = html;
}

/* summary card HTML. variant: "", "stat-yellow", "stat-red", "stat-blue", "stat-grey" */
function statCard(label, value, note, variant) {
  return '<div class="stat-card ' + (variant || "") + '">' +
    '<div class="stat-label">' + label + "</div>" +
    '<div class="stat-value">' + value + "</div>" +
    (note ? '<div class="stat-note">' + note + "</div>" : "") + "</div>";
}

/* round logo placeholder with the club initials */
var LOGO_COLORS = ["#078930", "#DA121A", "#1f2933", "#1d5fbf", "#8a5a00", "#5b2a86"];
function clubLogo(club, large) {
  var initials = club.name.split(" ").map(function (w) { return w.charAt(0); }).join("").substring(0, 3);
  return '<div class="club-logo' + (large ? " large" : "") + '" style="background:' +
    LOGO_COLORS[club.id % LOGO_COLORS.length] + '">' + escapeHtml(initials) + "</div>";
}

/* fill a <select> with options from a list */
function fillSelect(select, list, labelFn, placeholder) {
  var html = placeholder ? '<option value="">' + placeholder + "</option>" : "";
  list.forEach(function (row) {
    html += '<option value="' + row.id + '">' + escapeHtml(labelFn(row)) + "</option>";
  });
  select.innerHTML = html;
}

/* simple tabs: buttons with data-tab="panelId" inside .tabs */
function setupTabs(tabsId) {
  var tabs = document.getElementById(tabsId);
  tabs.addEventListener("click", function (e) {
    var btn = e.target.closest(".tab-btn");
    if (!btn) return;
    tabs.querySelectorAll(".tab-btn").forEach(function (b) { b.classList.remove("active"); });
    btn.classList.add("active");
    document.querySelectorAll(".tab-panel").forEach(function (p) {
      p.classList.toggle("active", p.id === btn.getAttribute("data-tab"));
    });
  });
}

/* progress bar HTML. percent 0-100, color "", "yellow" or "red" */
function progressBar(percent, color) {
  var p = Math.max(0, Math.min(100, Math.round(percent)));
  return '<div class="progress"><div class="progress-bar ' + (color || "") + '" style="width:' + p + '%"></div></div>' +
    '<div class="progress-label">' + p + "%</div>";
}

function showMessage(el, type, text) {
  el.innerHTML = '<div class="alert alert-' + type + '">' + text + "</div>";
}

/* =====================================================================
   DEMO FORM HANDLER
   The real forms post to a Servlet (action="XxxServlet" method="post").
   Here we stop the post, check required fields and call onValid(data).
   In the JSP version simply remove the handleDemoForm(...) call.
   ===================================================================== */
function handleDemoForm(form, onValid) {
  form.addEventListener("submit", function (e) {
    e.preventDefault();
    var ok = true;
    form.querySelectorAll("[required]").forEach(function (input) {
      var empty = !String(input.value).trim();
      input.classList.toggle("invalid", empty);
      if (empty) ok = false;
    });
    var msg = form.querySelector(".form-message");
    if (!ok) {
      if (msg) showMessage(msg, "danger", "Please fill in all required fields.");
      return;
    }
    var data = {};
    new FormData(form).forEach(function (value, key) { data[key] = value; });
    if (e.submitter && e.submitter.name) data[e.submitter.name] = e.submitter.value;
    var result = onValid(data, e.submitter);
    if (msg && result) showMessage(msg, result.type || "success", result.text);
  });
}

/* =====================================================================
   LEAGUE TABLE from played fixtures.
   Kept simple on purpose. Java later: a SQL view / StandingsDAO.
   ===================================================================== */
function computeStandings() {
  var table = {};
  clubs.forEach(function (c) {
    table[c.id] = { clubId: c.id, played: 0, won: 0, drawn: 0, lost: 0, goalsFor: 0, goalsAgainst: 0, points: 0 };
  });
  fixtures.forEach(function (f) {
    if (f.status !== "Played") return;
    var h = table[f.homeClubId];
    var a = table[f.awayClubId];
    h.played++; a.played++;
    h.goalsFor += f.homeScore; h.goalsAgainst += f.awayScore;
    a.goalsFor += f.awayScore; a.goalsAgainst += f.homeScore;
    if (f.homeScore > f.awayScore) { h.won++; a.lost++; h.points += 3; }
    else if (f.homeScore < f.awayScore) { a.won++; h.lost++; a.points += 3; }
    else { h.drawn++; a.drawn++; h.points++; a.points++; }
  });
  var rows = Object.keys(table).map(function (k) {
    var r = table[k];
    r.goalDifference = r.goalsFor - r.goalsAgainst;
    return r;
  });
  rows.sort(function (x, y) {
    return y.points - x.points || y.goalDifference - x.goalDifference || y.goalsFor - x.goalsFor ||
      clubName(x.clubId).localeCompare(clubName(y.clubId));
  });
  rows.forEach(function (r, i) { r.position = i + 1; });
  return rows;
}

/* small match row used on several pages */
function matchRowHtml(f) {
  var score = f.status === "Played"
    ? '<span class="score">' + f.homeScore + " - " + f.awayScore + "</span>"
    : '<span class="score pending">' + String(f.matchDate).substring(11, 16) + "</span>";
  return '<div class="match-row"><span class="home">' + escapeHtml(clubName(f.homeClubId)) + "</span>" + score +
    '<span class="away">' + escapeHtml(clubName(f.awayClubId)) + "</span>" +
    '<span class="match-meta">Week ' + f.matchWeek + " &middot; " + formatDateTime(f.matchDate) + " &middot; " +
    escapeHtml(stadiumName(f.stadiumId)) + "</span></div>";
}

/* contract of a player (active one) */
function contractForPlayer(playerId) {
  for (var i = 0; i < contracts.length; i++) {
    if (contracts[i].playerId === Number(playerId)) return contracts[i];
  }
  return null;
}
