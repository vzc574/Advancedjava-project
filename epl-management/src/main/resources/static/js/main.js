/* =====================================================================
   EPL Manager - shared script (js/main.js), loaded by every page.
   ---------------------------------------------------------------------
   - mobile menu toggle and current-page highlight in the sidebar
   - file size check before an upload
   - data-confirm (question before a form is sent), data-autosubmit (filter selects),
     data-back (back links of the error pages), demo-account links on the login page
   - EplText: texts in the current language for market.js / auction.js

   There is NO inline JavaScript in the templates (the Content-Security-Policy allows only script
   files from this server), so this file starts itself when the page is loaded.

   SECURITY: login, logout and "who may open which page" are decided by Spring Security on the
   server (et.epl.config.SecurityConfig). Nothing in this file decides what a user may see or do.
   ===================================================================== */

/* application path, from <span id="eplContext" data-ctx="/"> (fragments/footer :: appContext) */
var EPL_CTX = (function () {
  var el = document.getElementById("eplContext");
  return (el && el.getAttribute("data-ctx")) || "/";
})();

/* link to a page of this application: url("director/income") -> "/director/income"
   (also works if the application is deployed under a path such as /epl/) */
function url(path) {
  return EPL_CTX + String(path).replace(/^\//, "");
}

/* Texts in the current language: the hidden <span id="eplText" data-...> of fragments/footer (messages.properties js.*).
   EplText("minBid", "Minimum bid: {0}", "ETB 10") - the fallback is used on pages without the footer. */
function EplText(name, fallback) {
  var el = document.getElementById("eplText");
  var text = (el && el.dataset && el.dataset[name]) || fallback;
  for (var i = 2; i < arguments.length; i++) {
    text = text.split("{" + (i - 2) + "}").join(arguments[i]);
  }
  return text;
}

/* <input type="file" data-max-bytes="5242880">: refuse a too-big file as soon as it is chosen,
   so the user does not wait for a long upload that the server refuses anyway (it checks again). */
function setupFileSizeLimits() {
  var inputs = document.querySelectorAll("input[type=file][data-max-bytes]");
  for (var i = 0; i < inputs.length; i++) {
    inputs[i].addEventListener("change", function () {
      var max = parseInt(this.getAttribute("data-max-bytes"), 10);
      var file = this.files && this.files[0];
      if (file && file.size > max) {
        alert(EplText("fileTooBig", "This file is {0} MB. The maximum is {1} MB. Please choose a smaller file.",
          (file.size / 1048576).toFixed(1), Math.round(max / 1048576)));
        this.value = "";
      }
    });
  }
}

/* mobile: open / close the sidebar */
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

/* mark the sidebar link of the current page as active */
function highlightCurrentLink() {
  var here = window.location.pathname.replace(/\/+$/, "") || "/";
  var links = document.querySelectorAll("#sidebarNav a");
  for (var i = 0; i < links.length; i++) {
    var path = links[i].pathname.replace(/\/+$/, "") || "/";
    if (path === here) links[i].classList.add("active");
  }
}

/* <form data-confirm="Delete this news for good?">: ask before the form is sent */
function setupConfirmations() {
  document.addEventListener("submit", function (e) {
    var form = e.target;
    var question = form && form.getAttribute && form.getAttribute("data-confirm");
    if (question && !window.confirm(question)) {
      e.preventDefault();
    }
  }, true);
}

/* <select data-autosubmit>: send the filter form as soon as a value is chosen */
function setupAutoSubmit() {
  var fields = document.querySelectorAll("[data-autosubmit]");
  for (var i = 0; i < fields.length; i++) {
    fields[i].addEventListener("change", function () {
      if (this.form) this.form.submit();
    });
  }
}

/* <a href="/" data-back>: go back one page when there is one, otherwise follow the link (home) */
function setupBackLinks() {
  var links = document.querySelectorAll("a[data-back]");
  for (var i = 0; i < links.length; i++) {
    links[i].addEventListener("click", function (e) {
      if (window.history.length > 1) {
        e.preventDefault();
        window.history.back();
      }
    });
  }
}

/* login page (dev profile only): click a demo account to fill the form; nothing is checked in the browser */
function setupDemoAccounts() {
  var demo = document.getElementById("demoUsers");
  if (!demo) return;
  demo.addEventListener("click", function (e) {
    var link = e.target.closest("a[data-username]");
    if (!link) return;
    e.preventDefault();
    document.getElementById("username").value = link.getAttribute("data-username");
    document.getElementById("password").value = "1234";
  });
}

/* <span hidden data-start-countdowns> (market/my-bids): start the auction countdowns of market.js */
function setupCountdowns() {
  if (window.EplLive && document.querySelector("[data-start-countdowns]")) {
    window.EplLive.startCountdowns();
  }
}

/* ===================================================================== Stage 14 (design)
   No inline style attributes (Content-Security-Policy): dynamic values come as data-* attributes and are set
   here through the CSS object model, which the policy allows. */

var REDUCED_MOTION = window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches;

/* data-width="72" -> width 72% (bars); data-color="#12B347" -> colour swatch;
   data-club-primary / data-club-secondary -> the club colour variables of the club accent */
function applyDataStyles(root) {
  var scope = root || document;
  var i, el, v;
  var bars = scope.querySelectorAll("[data-width]");
  for (i = 0; i < bars.length; i++) {
    v = parseFloat(bars[i].getAttribute("data-width"));
    if (!isNaN(v)) bars[i].style.setProperty("width", Math.max(0, Math.min(100, v)) + "%");
  }
  var colours = scope.querySelectorAll("[data-color]");
  for (i = 0; i < colours.length; i++) {
    v = colours[i].getAttribute("data-color");
    if (/^#[0-9A-Fa-f]{6}$/.test(v)) {
      colours[i].style.setProperty("--swatch", v);
      colours[i].style.setProperty("background-color", v);
    }
  }
  var clubs = scope.querySelectorAll("[data-club-primary]");
  for (i = 0; i < clubs.length; i++) {
    el = clubs[i];
    v = el.getAttribute("data-club-primary");
    if (/^#[0-9A-Fa-f]{6}$/.test(v)) el.style.setProperty("--club-primary", v);
    v = el.getAttribute("data-club-secondary") || el.getAttribute("data-club-primary");
    if (/^#[0-9A-Fa-f]{6}$/.test(v)) el.style.setProperty("--club-secondary", v);
  }
}

/* light / dark theme: theme.js already chose it before painting; the button switches and saves it */
function setupTheme() {
  var light = document.documentElement.classList.contains("theme-light");
  document.body.classList.toggle("theme-light", light);
  var btn = document.getElementById("themeToggle");
  if (!btn) return;
  btn.setAttribute("aria-pressed", light ? "true" : "false");
  btn.addEventListener("click", function () {
    var nowLight = !document.body.classList.contains("theme-light");
    document.body.classList.toggle("theme-light", nowLight);
    document.documentElement.classList.toggle("theme-light", nowLight);
    btn.setAttribute("aria-pressed", nowLight ? "true" : "false");
    try { window.localStorage.setItem("epl-theme", nowLight ? "light" : "dark"); } catch (e) { /* private mode */ }
  });
}

/* flash messages: success messages go away after 5 seconds, warnings and errors stay */
function setupFlashMessages() {
  var alerts = document.querySelectorAll(".alert[data-autohide]");
  for (var i = 0; i < alerts.length; i++) {
    (function (alert) {
      window.setTimeout(function () {
        alert.classList.add("is-hiding");
        window.setTimeout(function () { if (alert.parentNode) alert.parentNode.removeChild(alert); }, REDUCED_MOTION ? 0 : 400);
      }, 5000);
    })(alerts[i]);
  }
}

/* a form that is sent shows a loading button and cannot be sent twice (double clicks).
   The buttons are disabled AFTER the browser collected the form data (a disabled button would not be sent);
   they come back after 8 s (a download keeps the page open) or when the page is shown again (back button). */
function setupFormLoading() {
  document.addEventListener("submit", function (e) {
    var form = e.target;
    if (e.defaultPrevented || !form || form.hasAttribute("data-no-loading")) return;
    var submitter = e.submitter || form.querySelector("button[type=submit], button:not([type])");
    window.setTimeout(function () {
      var buttons = form.querySelectorAll("button[type=submit], button:not([type]), input[type=submit]");
      for (var i = 0; i < buttons.length; i++) buttons[i].disabled = true;
      if (submitter && submitter.classList) submitter.classList.add("is-loading");
      window.setTimeout(function () { resetForm(form); }, 8000);
    }, 0);
  });
  window.addEventListener("pageshow", function () {
    var forms = document.querySelectorAll("form");
    for (var i = 0; i < forms.length; i++) resetForm(forms[i]);
  });
  function resetForm(form) {
    var buttons = form.querySelectorAll("button, input[type=submit]");
    for (var i = 0; i < buttons.length; i++) {
      buttons[i].disabled = false;
      buttons[i].classList.remove("is-loading");
    }
  }
}

/* numbers on the dashboard tiles count up from 0 ("ETB 25,000", "17", "84%") */
function setupCountUp() {
  if (REDUCED_MOTION) return;
  var values = document.querySelectorAll(".cards .stat-value");
  for (var i = 0; i < values.length; i++) {
    var el = values[i];
    if (el.children.length > 0) continue;                        // badges, links: leave alone
    var m = /^(\D{0,4}?)([\d,]+)(\.\d+)?(\s?%?)$/.exec(el.textContent.trim());
    if (!m || m[3]) continue;                                    // decimals stay as they are
    var target = parseInt(m[2].replace(/,/g, ""), 10);
    if (isNaN(target) || target === 0) continue;
    countUp(el, m[1], target, m[4], m[2].indexOf(",") >= 0 || target >= 1000);
  }
  function countUp(el, prefix, target, suffix, grouped) {
    var start = null;
    var duration = 700;
    function frame(time) {
      if (start === null) start = time;
      var p = Math.min(1, (time - start) / duration);
      var v = Math.round(target * (1 - Math.pow(1 - p, 3)));
      el.textContent = prefix + (grouped ? v.toLocaleString("en-US") : String(v)) + suffix;
      if (p < 1) window.requestAnimationFrame(frame);
    }
    window.requestAnimationFrame(frame);
  }
}

/* tiles and cards fade in one after another */
function setupStagger() {
  if (REDUCED_MOTION) return;
  var groups = document.querySelectorAll(".cards, .pcard-grid, .mini-cards, .club-grid, .market-grid, .news-grid");
  for (var g = 0; g < groups.length; g++) {
    var items = groups[g].children;
    for (var i = 0; i < items.length && i < 30; i++) {
      items[i].style.setProperty("--i", String(i));
      items[i].classList.add("animate-in");
    }
  }
}

/* the yellow underline of a tab bar moves under the active tab (also after client-side tab clicks) */
function setupTabUnderline() {
  moveTabUnderlines();
  document.addEventListener("click", function (e) {
    if (e.target.closest && e.target.closest(".tabs .tab-btn")) window.setTimeout(moveTabUnderlines, 0);
  });
  window.addEventListener("resize", moveTabUnderlines);
}
function moveTabUnderlines() {
  var bars = document.querySelectorAll(".tabs");
  for (var i = 0; i < bars.length; i++) {
    var active = bars[i].querySelector(".tab-btn.active");
    if (!active) continue;
    bars[i].style.setProperty("--tab-x", active.offsetLeft + "px");
    bars[i].style.setProperty("--tab-w", active.offsetWidth + "px");
  }
}

function startPage() {
  applyDataStyles();
  setupTheme();
  setupFlashMessages();
  setupFormLoading();
  setupCountUp();
  setupStagger();
  setupTabUnderline();
  setupMenuToggle();
  highlightCurrentLink();
  setupFileSizeLimits();
  setupConfirmations();
  setupAutoSubmit();
  setupBackLinks();
  setupDemoAccounts();
}

if (document.readyState === "loading") {
  document.addEventListener("DOMContentLoaded", startPage);
} else {
  startPage();
}
/* market.js is loaded after this file: start its countdowns once everything is loaded */
window.addEventListener("load", setupCountdowns);
