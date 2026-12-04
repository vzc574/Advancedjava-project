/* =====================================================================
   market.js - live transfer market (Stage 10)

   1. EplLive: shared helpers for market.js and auction.js
      - server clock: every countdown uses the SERVER time (serverTime offset), so all users see the same time
      - STOMP over WebSocket (/ws) with @stomp/stompjs from /js/vendor (no CDN);
        the CSRF token of the page is sent in the CONNECT frame
      - if the WebSocket cannot connect, a polling function is used instead
   2. The transfer market page (#marketGrid): current prices, bid counts and countdowns update live.

   Bids are NEVER sent over the WebSocket: they are normal HTML form POSTs (validation + CSRF on the server).
   ===================================================================== */

var EplLive = (function () {
  "use strict";

  /* "2026-12-03T17:30:05.123" (league time, no zone) -> milliseconds. Both the end times and the server time
     are league times, so they are parsed the same way and their difference is correct in any browser zone. */
  function parseLocal(text) {
    if (!text) return NaN;
    var m = String(text).match(/^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})(?::(\d{2})(?:\.(\d{1,9}))?)?/);
    if (!m) return NaN;
    var ms = m[7] ? Number((m[7] + "00").substring(0, 3)) : 0;
    return new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3]), Number(m[4]), Number(m[5]), Number(m[6] || 0), ms).getTime();
  }

  /* serverNow() = Date.now() + offset; the offset is set from every serverTime the server sends */
  var offset = 0;
  function syncClock(serverTime) {
    var t = parseLocal(serverTime);
    if (!isNaN(t)) offset = t - Date.now();
  }
  function serverNow() {
    return Date.now() + offset;
  }

  function pad(x) {
    return x < 10 ? "0" + x : String(x);
  }

  /* remaining time until a league time, e.g. "2d 03:15:09"; cls "ending" in the last hour, "critical" in the last
     2 minutes, "ended" after */
  function countdown(endText) {
    var ms = parseLocal(endText) - serverNow();
    if (isNaN(ms)) return { text: "-", cls: "countdown" };
    if (ms <= 0) return { text: EplText("ended", "Ended"), cls: "countdown ended" };
    var s = Math.floor(ms / 1000);
    var d = Math.floor(s / 86400);
    var text = (d > 0 ? d + "d " : "") + pad(Math.floor((s % 86400) / 3600)) + ":" + pad(Math.floor((s % 3600) / 60)) + ":" + pad(s % 60);
    // "ending" in the last hour; "critical" (red, pulsing) in the last 2 minutes (Stage 14)
    return { text: text, cls: "countdown" + (ms < 3600000 ? " ending" : "") + (ms < 120000 ? " critical" : "") };
  }

  /* every [data-end] element shows its countdown, once per second */
  function startCountdowns(root) {
    function tick() {
      (root || document).querySelectorAll("[data-end]").forEach(function (el) {
        var info = countdown(el.getAttribute("data-end"));
        el.textContent = info.text;
        el.className = info.cls + (el.classList.contains("big") ? " big" : "");
      });
    }
    tick();
    return setInterval(tick, 1000);
  }

  /* 1250000.5 -> "ETB 1,250,000.50" (cents only when there are any) */
  function money(amount) {
    var n = Number(amount) || 0;
    var whole = Math.round(n * 100) % 100 === 0;
    return "ETB " + n.toLocaleString("en-US", { minimumFractionDigits: whole ? 0 : 2, maximumFractionDigits: 2 });
  }

  /* league time -> "dd/MM/yyyy HH:mm:ss" */
  function dateTime(text) {
    var m = String(text || "").match(/^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})(?::(\d{2}))?/);
    return m ? m[3] + "/" + m[2] + "/" + m[1] + " " + m[4] + ":" + m[5] + ":" + (m[6] || "00") : "-";
  }

  function escapeText(text) {
    var div = document.createElement("div");
    div.textContent = text == null ? "" : String(text);
    return div.innerHTML;
  }

  /**
   * Connects to /ws and subscribes to a topic.
   * options: { url, csrfHeader, csrfToken, topic, onMessage(json), onLive(), onFallback() }
   * onFallback() is called when the WebSocket is not available (no library, connection refused, or not
   * connected within 6 seconds); it is called at most once until the connection works again.
   */
  function connect(options) {
    var fellBack = false;
    function fallback() {
      if (!fellBack) {
        fellBack = true;
        if (options.onFallback) options.onFallback();
      }
    }
    if (typeof StompJs === "undefined" || typeof WebSocket === "undefined") {
      fallback();
      return null;
    }
    var headers = {};
    headers[options.csrfHeader] = options.csrfToken;
    var client = new StompJs.Client({
      brokerURL: options.url,
      connectHeaders: headers,
      reconnectDelay: 5000,
      heartbeatIncoming: 10000,
      heartbeatOutgoing: 10000
    });
    client.onConnect = function () {
      fellBack = false;
      client.subscribe(options.topic, function (frame) {
        try {
          var data = JSON.parse(frame.body);
          if (data.serverTime) syncClock(data.serverTime);
          options.onMessage(data);
        } catch (e) {
          /* a broken message is ignored */
        }
      });
      if (options.onLive) options.onLive();
    };
    client.onStompError = fallback;
    client.onWebSocketError = fallback;
    client.onWebSocketClose = fallback;
    client.activate();
    setTimeout(function () {
      if (!client.connected) fallback();
    }, 6000);
    return client;
  }

  /* the URL of the WebSocket endpoint, e.g. ws://localhost:8080/ws (wss:// on https) */
  function wsUrl(ctx) {
    var base = (ctx || "/").replace(/\/$/, "");
    return (location.protocol === "https:" ? "wss://" : "ws://") + location.host + base + "/ws";
  }

  return {
    parseLocal: parseLocal, syncClock: syncClock, serverNow: serverNow, countdown: countdown,
    startCountdowns: startCountdowns, money: money, dateTime: dateTime, escapeText: escapeText,
    connect: connect, wsUrl: wsUrl
  };
})();

/* =====================================================================
   The transfer market page
   ===================================================================== */
(function () {
  "use strict";
  var grid = document.getElementById("marketGrid");
  if (!grid) return;

  EplLive.syncClock(grid.getAttribute("data-server-time"));
  EplLive.startCountdowns(grid);
  var status = document.getElementById("liveStatus");
  var myClub = Number(grid.getAttribute("data-my-club"));

  function card(listingId) {
    return grid.querySelector('[data-listing-id="' + listingId + '"]');
  }

  function setText(root, selector, text) {
    var el = root.querySelector(selector);
    if (el) el.textContent = text;
  }

  function flashCard(el) {
    el.classList.remove("card-updated");
    void el.offsetWidth; /* restart the animation */
    el.classList.add("card-updated");
  }

  function applyBid(data) {
    var el = card(data.listingId);
    if (!el) return;
    setText(el, ".js-price", EplLive.money(data.amount));
    setText(el, ".js-bids", data.bidCount + (data.bidCount === 1 ? " bid" : " bids"));
    setText(el, ".js-leader", data.clubName + (data.clubId === myClub ? " (you)" : ""));
    var end = el.querySelector("[data-end]");
    if (end && data.endTime) end.setAttribute("data-end", data.endTime);
    flashCard(el);
  }

  function applyEnd(data) {
    var el = card(data.listingId);
    if (!el) return;
    el.classList.add("card-closed");
    var badge = el.querySelector(".js-state");
    if (badge) {
      badge.className = "badge badge-grey js-state";
      badge.textContent = data.type === "CANCELLED" ? EplText("cancelled", "Cancelled") : EplText("closed", "Closed");
    }
    var btn = el.querySelector(".js-enter");
    if (btn) btn.textContent = EplText("viewResult", "View result");
  }

  function onMessage(data) {
    if (data.type === "BID") applyBid(data);
    else if (data.type === "CLOSED" || data.type === "CANCELLED") applyEnd(data);
    else if (data.type === "LISTED") {
      var note = document.getElementById("newListingNote");
      if (note) note.classList.remove("hidden");
    }
  }

  /* fallback: ask the status endpoint of every card on the page every 10 seconds */
  var polling = null;
  function poll() {
    grid.querySelectorAll("[data-listing-id]").forEach(function (el) {
      var id = el.getAttribute("data-listing-id");
      fetch(grid.getAttribute("data-status-base") + id + "/status", { headers: { "Accept": "application/json" } })
        .then(function (r) { return r.ok ? r.json() : null; })
        .then(function (s) {
          if (!s) return;
          EplLive.syncClock(s.serverTime);
          if (s.bidCount > 0) {
            applyBid({ listingId: s.listingId, amount: s.currentPrice, bidCount: s.bidCount, clubName: s.leadingClub,
              clubId: s.leadingClubId, endTime: s.endTime });
          }
          if (!s.live) applyEnd({ listingId: s.listingId, type: s.status === "CANCELLED" ? "CANCELLED" : "CLOSED" });
        })
        .catch(function () { /* try again next time */ });
    });
  }

  EplLive.connect({
    url: EplLive.wsUrl(typeof EPL_CTX !== "undefined" ? EPL_CTX : "/"),
    csrfHeader: grid.getAttribute("data-csrf-header"),
    csrfToken: grid.getAttribute("data-csrf-token"),
    topic: "/topic/market",
    onMessage: onMessage,
    onLive: function () {
      if (polling) { clearInterval(polling); polling = null; }
      if (status) { status.textContent = EplText("live", "Live"); status.className = "badge badge-green"; }
    },
    onFallback: function () {
      if (status) { status.textContent = EplText("polling", "Updating every 10 s"); status.className = "badge badge-yellow"; }
      if (!polling) polling = setInterval(poll, 10000);
    }
  });
})();
