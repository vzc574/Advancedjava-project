# Stage 14 – New visual design ("match night")

An original dark, tile-based design inspired by football game menus: slanted menu tiles, cut-corner cards, bold
condensed numbers, Ethiopian green / yellow / red accents. No logos, images, card shapes or fonts from any game.
No Java logic changed (one presentation helper, see 6).

## 1. Theme and typography
* `static/css/style.css` rewritten in 26 commented sections; every colour is a variable (`:root` = dark,
  `.theme-light` = light). All class names of stages 1–13 still work (old variable names are mapped to the new palette).
* Dark: `--bg #0B1016` (diagonal stripe pattern), `--surface #141C26`, `--surface-2 #1C2633`, `--border #2A3646`,
  `--text #FFFFFF`, `--text-muted #9FB0C3`, `--primary #12B347`, `--primary-dark #0A7A30`, `--highlight #FCDD09`,
  `--danger #FF3B47`, `--warning #FFB020`, `--info #2FA8FF`, `--purple #A259FF`.
* Badges: green PAID/APPROVED/ACTIVE/AVAILABLE, yellow PENDING/LATE/PARTIAL, red UNPAID/REJECTED/RED/HIGH, orange
  INJURED/UNAVAILABLE, purple SUSPENDED, grey CLOSED/CANCELLED.
* Fonts self-hosted in `static/fonts` (woff2, `font-display: swap`, OFL licences + `README.md` there): Barlow 400/500
  (body), Barlow Condensed 600/700 (headings, menu, numbers, table headers, buttons – uppercase, 0.5 px spacing),
  Noto Sans Ethiopic 400/700 with `unicode-range` for Ethiopic, next in every font stack and FIRST for `lang="am"`
  (Amharic: taller line height, no uppercase / letter spacing). Numbers use `tabular-nums`.

## 2. Contrast (WCAG AA: 4.5:1 text, 3:1 large text and controls)
| Combination | Ratio | |
|---|---|---|
| text #FFFFFF on background #0B1016 | 19.09 | AA |
| text #FFFFFF on surface #141C26 | 17.16 | AA |
| muted #9FB0C3 on surface #141C26 / surface-2 #1C2633 | 7.74 / 6.89 | AA |
| green link #12B347 on surface | 6.18 | AA |
| yellow #FCDD09 on surface / background (scores, countdown) | 12.65 / 14.08 | AA |
| primary button: #04140A on #12B347 (also active menu tile) | 6.82 | AA – **fixed**: white on green is only 2.78 |
| danger button: white on #D6202D | 5.12 | AA – **fixed**: white on #FF3B47 is only 3.52 |
| danger text #FF6B74 on surface (errors) | 6.22 | AA |
| input border #6B819C on input #0F1620 | 4.54 | AA (controls 3:1) – **fixed**: #2A3646 border is 1.40 |
| badge inks on their fills (green / yellow / red / orange / purple / grey / blue) | 7.87 / 9.01 / 5.85 / 7.87 / 6.73 / 8.28 / 7.12 | AA – **fixed**: purple text #A259FF was 4.42 → #C9A3FF |
| W/D/L squares: white on #0A7A30 / #5F6E80 / #D6202D | 5.47 / 5.21 / 5.12 | AA |
| player card numbers: white on bronze #8C5A2E / silver #6B7887 / gold #8A6D10, #FFF3B0 on elite #1D2A1F | 5.81 / 4.50 / 4.91 / 13.33 | AA – **fixed**: silver #8D9AA8 (2.87) and gold #C9A227 (2.42) darkened |
| rating badges: bronze / silver / gold / elite | 8.79 / 10.21 / 9.96 / 14.72 | AA |
| light: text #0E1722 / muted #4A5868 / link #0A7A30 / error #B30F1A on white | 18.04 / 7.27 / 5.47 / 7.00 | AA |
| light: badge inks on light fills | 5.73 – 7.84 | AA |
| light: input border #7D8EA3 on white | 3.35 | AA (controls) |

## 3. Components
Header (dark, green-yellow-red line, logo + name from settings, EN/አማ, theme toggle, photo, name, role, logout) ·
sidebar of slanted tiles with original SVG icons (`static/images/icons.svg`, 43 symbols), active tile green with a
yellow bar, hover slides 4 px · dashboard tiles with a cut corner, big condensed numbers, hover lift with green glow,
yellow `:focus-visible` glow everywhere · angled buttons (primary, secondary, danger, disabled, loading spinner;
forms are disabled after submit – no double clicks) · dark tables with sticky headers, row hover, right-aligned
numbers, W/D/L squares, horizontal scroll on phones · dark inputs, green focus, red border on fields with errors,
styled file upload area · tabs with a sliding yellow underline · flash messages slide in, success hides after 5 s ·
bars and the form chart in theme colours with value labels · standings: champion yellow edge, relegation red ·
auction room: big countdown (red and pulsing in the last 2 minutes), new bids flash, large current price · risk and
severity badges.
Player card (Stage 13) restyled: own shape with both top corners cut, overall number top-left, position under it,
photo centre, name band, six numbers in two columns, club logo; tiers bronze / silver / gold / elite (dark with a
gold glow and a slow shine, off with reduced motion); sizes large (profile), medium (lists), small (squad badges).
Pages: full-screen login with league logo, home hero with season and next match week, score tiles, top scorers as
small tiles; error pages in the same style with "Back to home" / dashboard.

## 4. Motion, themes, print, mobile
Staggered fade-in of tiles and cards, count-up numbers on dashboards, tab underline slide – all off with
`prefers-reduced-motion: reduce`. Light theme `.theme-light` (same accents); `static/js/theme.js` in every `<head>`
applies the saved choice (localStorage, try/catch) or the device setting before the page is painted. Print: white
paper, black text, no menu / buttons / animations, bordered tables. Responsive: slide-out menu under 900 px, stacked
cards, 44 px touch targets; checked at 360, 768, 1280 and 1920 px.

## 5. No inline styles (CSP)
The Content-Security-Policy now also drops `style-src-attr 'unsafe-inline'`. The 27 `style` / `th:style` attributes
were replaced; `main.js` (`applyDataStyles`) sets the values through the CSS object model:
| Template | Before | Now |
|---|---|---|
| club.html, clubs.html | `th:style="${...accentStyle()}"` | `data-club-primary` / `data-club-secondary` |
| director/club-profile.html (5), admin/club-profile-requests.html (4) | `--club-primary` / `background:` colour | `data-club-primary`, `data-color` |
| fragments/contracts.html, director/contract-detail.html, player/player-contract.html, director/budget.html, director/director-dashboard.html (4), manager/manager-dashboard.html, admin/admin-dashboard.html (2) | `width: N%` | `data-width="N"` (expressions in `th:with`: Thymeleaf 3.1 does not allow method calls inside `th:data-*`) |
| director/director-dashboard.html (5 legend dots) | `style="background: var(--green)"` | classes `legend-green / legend-yellow / legend-red` |

## 6. Changed files
* CSS / JS / assets: `static/css/style.css` (rewritten), `static/js/main.js` (data styles, theme, flash, form loading,
  count-up, stagger, tab underline), `static/js/theme.js` (new), `static/js/market.js` (`critical` countdown class),
  `static/images/icons.svg` (new), `static/fonts/*` (new, with licences).
* Templates: every page `<head>` gets `theme.js`; `fragments/header.html` (theme toggle, icon menu button),
  `fragments/sidebar.html` (icons, text in `<span>`), `fragments/messages.html` (`data-flash`, `data-autohide`),
  `login.html` (`page-login`, league logo), `index.html` (`page-home`, next match week, scorer tiles),
  `error/*.html` (`page-error`, back-home button), `players/profile.html` and `club.html` (orange "Unavailable"),
  and the 12 templates of section 5.
* Java (presentation only): `config/ViewFormat.badge` – new `badge-orange` (INJURED, UNAVAILABLE) and
  `badge-purple` (SUSPENDED); LATE yellow, CANCELLED grey. `config/SecurityConfig.CSP` without `style-src-attr`.
* Texts: `header.theme`, `common.backHome`, `page.index.nextWeekHero` in both message files.
* Tests: `Stage12aFlowTest` checks `data-club-primary` instead of the old inline style.
* Docs: `docs/SECURITY.md` (CSP), `README.md` (screenshots), `static/fonts/README.md`, this file.

## 7. Checks
* Screenshots in `docs/screenshots/` (`page-theme-device-language.png`): login, home, standings, player profile,
  director dashboard, expenses, auction room, government alerts, admin match sheet – dark / light × desktop 1280 /
  mobile 360 × English / Amharic (72), plus 768 px and 1920 px samples.
* Every screenshot run also checks the browser console (no CSP or JavaScript errors), clipped text in headings,
  menu, buttons, badges, tabs and table headers, and horizontal page scroll.
* Found and fixed while checking the screenshots:
  1. Director dashboard crashed (Thymeleaf 3.1 forbids method calls in `th:data-*`) → values computed in `th:with`.
  2. Outline buttons showed only top and bottom lines (the slanted sides cut the outline) → quiet tile with a green underline.
  3. League name cut to "E…" on phones → only the logo below 640 px.
  4. Silver and gold card numbers too pale (2.87 / 2.42) → darker card tops (4.50 / 4.91).
  5. Match sheet on a 360 px phone: selects squeezed to one letter, then the page scrolled sideways → minimum widths for
     fields in tables, and tables outside `.table-wrap` scroll inside their own box on phones.
  Final run: 78 screenshots, no console / CSP errors, no clipped text, no horizontal page scroll.
* `./mvnw clean verify`: 275 tests, 0 failures, BUILD SUCCESS.

## 8. Amharic translation (after Stage 14)
* `messages_am.properties`: all 2,873 texts translated (draft; 21 stay in Latin letters on purpose: brand name, demo
  user names, key prefixes used by code, "Excel", "IP"). Checked by a script (same keys, same `{0}` placeholders,
  valid quoting) and by `I18nKeysTest`. Months use the Gregorian names (ጃንዋሪ … ዲሴምበር) because all dates are
  Gregorian. **Have it reviewed by a native speaker**, especially football and finance terms.
* 27 English text pieces that were written directly in templates moved to new `lit.*` keys (both languages).
* Dashboard labels that came from enum names (budget categories, income sources, licence status, positions, audit
  actions, sponsor type) now use the `enum.*` texts; month names (`ViewFormat.monthYear`) follow the language.
* Data stays as entered (player and club names, news, the footer text from settings, audit values).
