/* =====================================================================
   EPL Manager - theme before the page is painted (loaded in <head> of every page).
   Saved choice (localStorage "epl-theme" = light / dark) wins; without one the device setting decides.
   Only sets a class on <html>; main.js copies it to <body> and runs the toggle button.
   ===================================================================== */
(function () {
  var theme = null;
  try { theme = window.localStorage.getItem("epl-theme"); } catch (e) { theme = null; }
  if (theme !== "light" && theme !== "dark") {
    theme = window.matchMedia && window.matchMedia("(prefers-color-scheme: light)").matches ? "light" : "dark";
  }
  if (theme === "light") document.documentElement.classList.add("theme-light");
})();
