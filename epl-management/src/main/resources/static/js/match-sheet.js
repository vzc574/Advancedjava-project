/* =====================================================================
   admin/match-sheet: "Add row" for goals and cards, live count of the starters (11 per side).
   Loaded only by templates/admin/match-sheet.html (no inline JavaScript: Content-Security-Policy).
   ===================================================================== */
(function () {
  // "Add row": copy the last row of the table with the next list index and empty values
  document.querySelectorAll(".js-add-row").forEach(function (btn) {
    btn.addEventListener("click", function () {
      var body = document.getElementById(btn.getAttribute("data-table"));
      var last = body.querySelector("tr:last-child");
      if (!last) { return; }
      var index = body.querySelectorAll("tr").length;
      var row = last.cloneNode(true);
      row.querySelectorAll("input, select").forEach(function (el) {
        ["name", "id"].forEach(function (a) {
          var v = el.getAttribute(a);
          if (v) { el.setAttribute(a, v.replace(/\[\d+\]/, "[" + index + "]").replace(/(goals|cards)(\d+)/, "$1" + index)); }
        });
        if (el.tagName === "INPUT") { el.value = ""; } else { el.selectedIndex = 0; }
      });
      body.appendChild(row);
    });
  });
  // starter counters
  function count() {
    document.querySelectorAll(".js-count").forEach(function (c) {
      var side = c.getAttribute("data-side"), n = 0;
      document.querySelectorAll("select[name^='" + side + "['][name$='.role']").forEach(function (s) { if (s.value === "STARTER") { n++; } });
      c.textContent = n;
      c.className = "js-count " + (n === 11 ? "text-green" : "text-red");
    });
  }
  document.getElementById("sheetForm").addEventListener("change", count);
  count();
})();
