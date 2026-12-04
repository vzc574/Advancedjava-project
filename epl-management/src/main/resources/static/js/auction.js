/* =====================================================================
   auction.js - the live auction room (Stage 10). Needs market.js (EplLive) and /js/vendor/stomp.umd.min.js.

   - The bid form is a normal POST with the CSRF token. This script only shows updates.
   - Subscribes to /topic/auction/{id}: every accepted bid arrives here for everyone watching
     (amount, club, bid time, new end time, bid count, server time).
   - Countdown with the server's clock. If the WebSocket fails: GET /market/auction/{id}/status every 10 s.
   ===================================================================== */
(function () {
  "use strict";
  var room = document.getElementById("auctionRoom");
  if (!room) return;

  var listingId = room.getAttribute("data-listing-id");
  var myClub = Number(room.getAttribute("data-my-club"));
  /* the user may bid at all (director of another club, window open, auction live) - set by the server */
  var mayBid = room.getAttribute("data-may-bid") === "true";
  var statusUrl = room.getAttribute("data-status-url");
  var lastCount = Number(room.getAttribute("data-bid-count")) || 0;
  var leadingClub = Number(room.getAttribute("data-leading-club")) || null;

  EplLive.syncClock(room.getAttribute("data-server-time"));
  EplLive.startCountdowns(room);

  var el = {
    highest: document.getElementById("highestBid"),
    highestBy: document.getElementById("highestBy"),
    count: document.getElementById("bidCount"),
    history: document.getElementById("bidHistory"),
    countdown: document.getElementById("countdown"),
    minHint: document.getElementById("minHint"),
    amount: document.getElementById("amount"),
    form: document.getElementById("bidForm"),
    notice: document.getElementById("liveNotice"),
    leading: document.getElementById("leadingNotice"),
    liveDot: document.getElementById("liveDot"),
    liveText: document.getElementById("liveText"),
    endsAt: document.getElementById("endsAt")
  };

  function notice(type, html) {
    if (!el.notice) return;
    el.notice.innerHTML = html ? '<div class="alert alert-' + type + '">' + html + "</div>" : "";
  }

  /* form visible only when the user may bid and his club is not already the highest bidder */
  function updateForm() {
    if (!el.form) return;
    var leading = leadingClub === myClub;
    el.form.classList.toggle("hidden", !mayBid || leading);
    if (el.leading) el.leading.classList.toggle("hidden", !mayBid || !leading);
  }

  function setMinimum(min) {
    if (el.amount) el.amount.min = min;
    if (el.minHint) el.minHint.textContent = EplText("minBid", "Minimum bid: {0}", EplLive.money(min));
  }

  function historyRow(clubId, clubName, amount, bidTime, isNew) {
    var li = document.createElement("li");
    if (isNew) li.className = "new";
    li.innerHTML = "<span>" + EplLive.escapeText(clubName) + (clubId === myClub ? " (you)" : "") +
      '<br><span class="small muted">' + EplLive.dateTime(bidTime) + "</span></span><strong>" +
      EplLive.money(amount) + "</strong>";
    return li;
  }

  function markTop() {
    if (!el.history) return;
    el.history.querySelectorAll("li").forEach(function (li, i) { li.classList.toggle("top", i === 0); });
  }

  /* one new bid (from the WebSocket) */
  function applyBid(d) {
    var wasLeading = leadingClub === myClub;
    leadingClub = d.clubId;
    el.highest.textContent = EplLive.money(d.amount);
    el.highestBy.innerHTML = "by <strong>" + EplLive.escapeText(d.clubName) + "</strong>" +
      (d.clubId === myClub ? ' <span class="badge badge-green">Winning</span>' : "");
    el.count.textContent = d.bidCount + (d.bidCount === 1 ? " bid" : " bids");
    if (el.countdown && d.endTime) el.countdown.setAttribute("data-end", d.endTime);
    if (el.endsAt && d.endTime) el.endsAt.textContent = EplLive.dateTime(d.endTime);
    setMinimum(d.minNextBid);
    if (el.history) {
      var empty = el.history.querySelector(".js-empty");
      if (empty) empty.remove();
      el.history.insertBefore(historyRow(d.clubId, d.clubName, d.amount, d.bidTime, true), el.history.firstChild);
      markTop();
    }
    lastCount = d.bidCount;
    if (d.extended) {
      notice("warning", EplText("lateBid", "A late bid moved the end of the auction to {0}.", "<strong>" + EplLive.dateTime(d.endTime) + "</strong>"));
    } else if (wasLeading && d.clubId !== myClub && mayBid) {
      notice("danger", EplText("outbid", "Your club was outbid by {0}.", "<strong>" + EplLive.escapeText(d.clubName) + "</strong>"));
    } else {
      notice("", "");
    }
    updateForm();
  }

  /* the full state (polling fallback) */
  function applyStatus(s) {
    EplLive.syncClock(s.serverTime);
    if (!s.live) {
      ended();
      return;
    }
    if (s.bidCount === lastCount) {
      if (el.countdown) el.countdown.setAttribute("data-end", s.endTime);
      return;
    }
    leadingClub = s.leadingClubId;
    el.highest.textContent = EplLive.money(s.currentPrice);
    el.highestBy.innerHTML = s.leadingClub ? EplText("by", "by {0}", "<strong>" + EplLive.escapeText(s.leadingClub) + "</strong>") +
      (s.leadingClubId === myClub ? ' <span class="badge badge-green">' + EplLive.escapeText(EplText("winning", "Winning")) + "</span>" : "")
      : EplText("noBids", "Starting price - no bids yet");
    el.count.textContent = s.bidCount + " " + (s.bidCount === 1 ? EplText("bid", "bid") : EplText("bids", "bids"));
    if (el.countdown) el.countdown.setAttribute("data-end", s.endTime);
    if (el.endsAt) el.endsAt.textContent = EplLive.dateTime(s.endTime);
    setMinimum(s.minNextBid);
    if (el.history) {
      el.history.innerHTML = "";
      s.bids.forEach(function (b, i) {
        el.history.appendChild(historyRow(b.clubId, b.clubName, b.amount, b.bidTime, i < s.bidCount - lastCount));
      });
      markTop();
    }
    lastCount = s.bidCount;
    updateForm();
  }

  /* the auction is over: reload once to show the result from the server */
  var reloading = false;
  function ended() {
    if (reloading) return;
    reloading = true;
    if (el.liveDot) el.liveDot.classList.add("hidden");
    if (el.liveText) el.liveText.textContent = EplText("auctionClosed", "Auction closed - loading the result");
    if (el.form) el.form.classList.add("hidden");
    setTimeout(function () { location.reload(); }, 1500);
  }

  function onMessage(d) {
    if (d.type === "BID") applyBid(d);
    else if (d.type === "CLOSED" || d.type === "CANCELLED") ended();
  }

  var polling = null;
  function poll() {
    fetch(statusUrl, { headers: { "Accept": "application/json" } })
      .then(function (r) { return r.ok ? r.json() : null; })
      .then(function (s) { if (s) applyStatus(s); })
      .catch(function () { /* try again in 10 s */ });
  }

  /* when the countdown reaches 0 the server closes the auction within 30 s; ask for the status then */
  setInterval(function () {
    if (!el.countdown || reloading) return;
    var left = EplLive.parseLocal(el.countdown.getAttribute("data-end")) - EplLive.serverNow();
    if (left < -2000 && left > -3000) poll();
  }, 1000);

  updateForm();
  if (room.getAttribute("data-live") !== "true") return;   // closed or cancelled: nothing to watch

  EplLive.connect({
    url: EplLive.wsUrl(typeof EPL_CTX !== "undefined" ? EPL_CTX : "/"),
    csrfHeader: room.getAttribute("data-csrf-header"),
    csrfToken: room.getAttribute("data-csrf-token"),
    topic: "/topic/auction/" + listingId,
    onMessage: onMessage,
    onLive: function () {
      if (polling) { clearInterval(polling); polling = null; }
      if (el.liveText) el.liveText.textContent = EplText("liveAuction", "Live auction - bids appear here at once");
      poll(); /* catch up with anything that happened while connecting */
    },
    onFallback: function () {
      if (el.liveText) el.liveText.textContent = EplText("liveUnavailable", "Live connection unavailable - updating every 10 seconds");
      if (!polling) polling = setInterval(poll, 10000);
    }
  });
})();
