# Stage 13 – Player profiles, statistics, trophies and awards

## 1. Database
| File | What |
|---|---|
| `db/migration/V10__player_profiles.sql` | `players.bio VARCHAR(500)`; setting `stats_min_appearances` = 5 |
| `db/migration/afterMigrateApplied.sql` | + `GRANT UPDATE ON trophies` (admin edits trophies) |
| `db/demo/V10_1__demo_season_2025_26.sql` (dev / test only) | a complete season 2025/26: 20 played matches, 440 player-match rows with ratings, 54 goals, a best-goalkeeper award; demo squad players moved to "at the club since 2025-07-01" |

Your dev database: the next start applies V10 + V10.1 (Flyway as root / epl_migrator). Production: only V10.

## 2. What was built
| Area | Where |
|---|---|
| Overall rating | `OverallRatingCalculator`: 50 % form (last 10 rated matches) + 30 % season + 20 % career; < 5 rated matches → "Not enough matches"; a missing part re-weights the others; 1 decimal, 1.0–10.0. Tiers: BRONZE < 6.0, SILVER 6.0–6.9, GOLD 7.0–7.9, ELITE 8.0+ |
| `/players` (public) | cards (photo or position placeholder, overall + tier, club logo, 4 key stats; GK: clean sheets + saves), search, club / position / age / nationality / minimum overall filters, 5 sorts, 24 per page. Only ACTIVE / INJURED / SUSPENDED players of LICENSED or PENDING clubs |
| `/players/{id}` (public) | header (age not DOB, height, weight, foot, bio, overall, AVAILABLE / UNAVAILABLE), tabs Overview (season numbers + SVG form chart with opponents), Match log (season selector, adjusted rating marked), Career (season × club, totals, clubs, transfers without fees), Trophies & awards (awards + club trophies won while at the club). `<title>` and meta description with name and club. Non-public → 404 |
| `/players/compare` | picker with search (`players.js`), two cards, form charts, season + career table, better value highlighted |
| `/stats` | season selector; top scorers, assists, best rating (min appearances from settings), clean sheets (GK), yellow, red – top 20, cached (`statsHub`) |
| `/trophies` | per trophy the winners by season; per season all awards |
| Club page | trophy cabinet, squad with overall badges + profile links + availability, top scorers linked, best rated this season |
| `admin/trophies` | create / edit trophy, assign club trophy (one per trophy + season), remove with reason, champion suggestion when every fixture of the season is PLAYED (admin confirms) |
| `admin/awards` | give award (month only for POTM), suggestions (TOP_SCORER, PLAYER_OF_THE_MONTH, BEST_GOALKEEPER, YOUNG_PLAYER) with reason + "Use", remove with reason |
| Squad (DIRECTOR / MANAGER) | "Edit profile": height 140–220, weight 40–130, foot, bio ≤ 500 plain text, photo; own club only (403 otherwise) |
| Player dashboard | overall rating card + "View my public profile" |
| Settings | "Minimum appearances (best rating table)" |
| Navigation | sidebar: Players, Statistics, Trophies (all users and visitors); admin: Trophies, Awards |

Every assign / remove / profile edit is in the audit log. All texts in `messages.properties` + `messages_am.properties`
(227 new keys, English placeholders in the Amharic file).

## 3. Services and performance
`PlayerStatsQueries` (all SQL, views + GROUP BY, no match lists in Java), `PlayerStatsService` (cached cards),
`PlayerProfileService`, `StatsHubService`, `TrophyService`, `AwardService`, `AwardSuggestionService`,
`OverallRatingCalculator`. Read services are `@Transactional(readOnly = true)`. Caches `playerCards` and `statsHub`
are cleared with the match results (`PublicCacheService.evictResults`, called by `MatchResultService`), on photo /
profile changes and every 5 minutes.
SQL statements per request (measured at MySQL): `/players` 1 (0 when cached), profile 4–7, compare 8, `/stats` 1,
`/trophies` 3, club page 7 – fixed, independent of the number of players or matches (no N+1).

## 4. Tests – `./mvnw clean verify`: 275 tests, 0 failures, BUILD SUCCESS
* `OverallRatingCalculatorTest` (formula, < 5 matches, missing season, limits, tier boundaries).
* `AwardSuggestionServiceTest` (top scorer tie → fewer minutes, POTM minimum 2 matches, goalkeeper, young player
  under 21, champion only when the season is complete, month → year).
* `Stage13FlowTest`: public pages without login + 404s, admin pages (visitor → login, director1 → 403), PRIVACY
  (wage, national id, DOB in both formats, injury description absent from all four tabs, list and club page),
  filters + stats hub, award give / duplicate / POTM month / remove with reason + audit, trophy once per season +
  champion suggestion + cabinet, profile editing own club only + validation + audit, player dashboard card.
* `AccessMatrixTest` includes the new URLs; `StatsViewsTest` now computes the expected career values from the data.
* Service coverage 84.2 % (gate 70 %).

## 5. Note about your dev database
The MySQL container has `'epl_app'@'%'` and `'epl_migrator'@'%'` (created 2026-12-04 04:25) with **ALL PRIVILEGES**
on `epl_management`: the insert-only rule does not apply to that account. Production uses `'epl_app'@'localhost'`
(or `'%'` in Docker) with the rights of `afterMigrateApplied.sql`.
