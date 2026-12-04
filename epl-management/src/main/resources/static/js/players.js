/* =====================================================================
   /players/compare: <input data-filter-selects="#a,#b"> filters the options of both player lists while typing
   (the server still accepts only public players). Loaded only by players/compare.html.
   ===================================================================== */
(function () {
  var input = document.querySelector("[data-filter-selects]");
  if (!input) return;
  var selects = input.getAttribute("data-filter-selects").split(",").map(function (s) {
    return document.querySelector(s.trim());
  }).filter(Boolean);
  input.addEventListener("input", function () {
    var q = input.value.trim().toLowerCase();
    selects.forEach(function (select) {
      for (var i = 1; i < select.options.length; i++) {          // option 0 = "Choose"
        var option = select.options[i];
        option.hidden = q !== "" && option.text.toLowerCase().indexOf(q) < 0 && !option.selected;
      }
    });
  });
})();
