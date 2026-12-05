/*
 * Stage 15A, gate/scan: reads ticket QR codes with the phone camera (getUserMedia + vendor/jsQR.js, both from this
 * server, CSP 'self') and asks the server (POST /gate/scan/check, CSRF header). The result covers the whole screen:
 * green = let in, red = refused with the reason. Tap (or wait) to scan the next ticket.
 * Without a camera (or JavaScript) the manual code form works as a normal POST.
 */
(function () {
  "use strict";

  var overlay = document.getElementById("scanResult");
  var hideTimer = null;

  function hideResult() {
    if (!overlay) {
      return;
    }
    overlay.hidden = true;
    overlay.classList.remove("ok", "bad");
    if (hideTimer) {
      clearTimeout(hideTimer);
      hideTimer = null;
    }
    if (scanner) {
      scanner.busy = false;
    }
  }

  function showResult(valid, title, detail) {
    if (!overlay) {
      return;
    }
    overlay.classList.remove("ok", "bad");
    overlay.classList.add(valid ? "ok" : "bad");
    document.getElementById("scanIcon").textContent = valid ? "✔" : "✖";
    document.getElementById("scanTitle").textContent = title || "";
    document.getElementById("scanDetail").textContent = detail || "";
    overlay.hidden = false;
    if (navigator.vibrate) {
      navigator.vibrate(valid ? 120 : [80, 60, 80, 60, 200]);
    }
    if (hideTimer) {
      clearTimeout(hideTimer);
    }
    hideTimer = setTimeout(hideResult, valid ? 2000 : 4000);
  }

  if (overlay) {
    overlay.addEventListener("click", hideResult);
    if (!overlay.hidden) {
      // result of the manual form (POST-redirect-GET)
      hideTimer = setTimeout(hideResult, 4000);
    }
  }

  var root = document.getElementById("gateScanner");
  var scanner = null;
  if (!root) {
    return;
  }

  var video = document.getElementById("gateVideo");
  var canvas = document.getElementById("gateCanvas");
  var startBtn = document.getElementById("startCamera");
  var stopBtn = document.getElementById("stopCamera");
  var hint = document.getElementById("cameraHint");
  var counter = document.getElementById("scanCounter");
  var ctx = canvas.getContext("2d", { willReadFrequently: true });

  scanner = { busy: false, stream: null, last: null, lastAt: 0 };

  function check(text) {
    scanner.busy = true;
    var headers = { "Content-Type": "application/x-www-form-urlencoded", "Accept": "application/json" };
    headers[root.getAttribute("data-csrf-header")] = root.getAttribute("data-csrf-token");
    fetch(root.getAttribute("data-check-url"), {
      method: "POST",
      credentials: "same-origin",
      headers: headers,
      body: "code=" + encodeURIComponent(text)
    }).then(function (r) {
      if (!r.ok) {
        throw new Error("HTTP " + r.status);
      }
      return r.json();
    }).then(function (res) {
      if (counter && typeof res.scanned === "number") {
        counter.textContent = String(res.scanned);
      }
      showResult(res.valid === true, res.title, res.detail);
    }).catch(function () {
      showResult(false, root.getAttribute("data-network-error"), "");
    });
  }

  function tick() {
    if (!scanner.stream) {
      return;
    }
    if (!scanner.busy && video.readyState >= 2 && video.videoWidth > 0) {
      var scale = Math.min(1, 640 / video.videoWidth);
      var w = Math.floor(video.videoWidth * scale);
      var h = Math.floor(video.videoHeight * scale);
      canvas.width = w;
      canvas.height = h;
      ctx.drawImage(video, 0, 0, w, h);
      var img = ctx.getImageData(0, 0, w, h);
      var code = window.jsQR ? window.jsQR(img.data, w, h, { inversionAttempts: "dontInvert" }) : null;
      var now = Date.now();
      // the same code again within 3 seconds = the camera still sees the ticket that was just checked
      if (code && code.data && !(code.data === scanner.last && now - scanner.lastAt < 3000)) {
        scanner.last = code.data;
        scanner.lastAt = now;
        check(code.data);
      }
    }
    requestAnimationFrame(tick);
  }

  function stop() {
    if (scanner.stream) {
      scanner.stream.getTracks().forEach(function (t) { t.stop(); });
      scanner.stream = null;
    }
    video.hidden = true;
    stopBtn.hidden = true;
    startBtn.hidden = false;
  }

  startBtn.addEventListener("click", function () {
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
      hint.textContent = root.getAttribute("data-camera-error");
      return;
    }
    navigator.mediaDevices.getUserMedia({ video: { facingMode: "environment" }, audio: false }).then(function (stream) {
      scanner.stream = stream;
      video.srcObject = stream;
      video.hidden = false;
      startBtn.hidden = true;
      stopBtn.hidden = false;
      return video.play();
    }).then(function () {
      requestAnimationFrame(tick);
    }).catch(function () {
      stop();
      hint.textContent = root.getAttribute("data-camera-error");
    });
  });
  stopBtn.addEventListener("click", stop);
  window.addEventListener("pagehide", stop);
})();
