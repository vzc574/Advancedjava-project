# Stage 16A – Referees, assignments, match reports and integrity reporting

## 1. Database (Flyway `V12__referees_integrity.sql`)
| Change | Notes |
|---|---|
| `users.role` + `REFEREE` | portal `referee/dashboard` |
| `audit_log.action` + `VIEW` | every opening of an integrity report / its evidence |
| `referees` | user (UNIQUE), licence (UNIQUE), grade `FIFA / NATIONAL_A / NATIONAL_B / REGIONAL`, home city, status `ACTIVE / SUSPENDED / RETIRED` |
| `referee_conflicts` | `UNIQUE(referee_id, club_id)`, reason, who declared it, when |
| `referee_assignments` | role `MAIN / ASSISTANT_1 / ASSISTANT_2 / FOURTH`, status `ASSIGNED / CONFIRMED / DECLINED / REPLACED`, fee, fee paid + reference, published. One **active** row per fixture and role: generated column `active_role` (NULL for DECLINED / REPLACED) + `UNIQUE(fixture_id, active_role)` |
| `match_reports` + `match_report_cards` | one report per fixture; cards insert only |
| `referee_ratings` | 1.0 – 10.0 (CHECK), `UNIQUE(fixture_id, referee_id)`, insert only |
| `integrity_reports` | random tracking code (UNIQUE), optional fixture, `reporter_contact_encrypted`, category, description, private evidence path, status `RECEIVED / INVESTIGATING / CLOSED`, outcome note |
| settings | home-city rule, rest days 3, same club max 2, publication 24 h, ratings visible (off), fees per grade × role |

Rights of the application user (`afterMigrateApplied.sql`, checked by `GrantsTest`):
* Assignments are never deleted. Only status, response, fee payment and publication change.
* Reports: only the verification changes. Integrity reports: only status, outcome and `updated_at` change; no DELETE.
* Ratings and report cards: INSERT only.

Demo data `db/demo/V12_1`: referees `ref1` … `ref8`, password `1234`.
* Grades: ref1 and ref7 are FIFA; ref2 and ref3 NATIONAL_A; ref4 and ref5 NATIONAL_B; ref6 and ref8 REGIONAL.
* ref3 has declared a conflict with Fasil Kenema.

## 2. Rules
* **Eligibility** (`RefereeAssignmentService.candidates`). Every reason is shown to the admin:
  1. The referee is ACTIVE.
  2. No conflict with the home or the away club.
  3. Not from the city of either club (setting, on by default).
  4. Not officiating another match that day.
  5. At least *rest days* (default 3) full days between this and any other of his matches, before or after.
  6. MAIN referee of a match between two top-6 clubs (current table of the season): FIFA or NATIONAL_A.
  7. MAIN referee: at most *same club* (default 2) matches with one club per season.
* **Suggest** fills the four roles, MAIN first: the eligible referee with the fewest matches this season, equal counts at random. Nothing is saved until the admin clicks *Save officials*.
* **Saving** checks every official again. A change makes the old row REPLACED and adds a new row with the fee of grade × role (history kept, audited).
* **Secrecy:** clubs (`director/officials`) and the public fixture page see the officials only from *publication hours* (24) before kick-off. Until then only the admin and the assigned referees see them.
  * Visibility depends only on the time.
  * The scheduler `RefereePublishScheduler` (every 5 min) records the `published` flag.
* **Referee portal:**
  * Confirm, or decline with a reason. A decline is shown to the admin on top of *Referee assignments* and raises an alert.
  * Fee status of each match.
  * Average rating only after the season, or if the admin setting allows it.
  * Declare conflicts of interest.
* **Match report:** only the active MAIN referee, between kick-off and 48 hours after it, once.
  * Cards only for players of the two clubs; at most 2 yellows and nothing after a red.
  * The admin's match sheet shows the report next to it and lists the differences in score and in cards per player (a second yellow counts as a yellow on both sides).
  * The admin verifies the report.
* **Ratings:** the admin rates each official of a played match once (1.0 – 10.0 + notes). The season ranking is on `admin/referees`.
* **Fees:** the admin marks the fee paid with a reference (`admin/referee-assignments#fees`).
* **Integrity reporting** (`/integrity/report`, no login; logged-in users can also add their identity):
  * Tracking code `IR-XXXX-XXXX-XXXX`, shown once. `/integrity/status` shows the status only.
  * Contact and identity are encrypted with AES-256-GCM (`EncryptedStringConverter`). The key comes from **`INTEGRITY_ENCRYPTION_KEY`** (base64 of 32 bytes); the app does not start without it.
  * `reporter_user_id` stays NULL, and the audit entry of a new report has no user and no IP address, so neither the database nor the audit log shows who reported.
  * Evidence: JPG / PNG / PDF, max 10 MB, magic-number check.
    * Metadata is removed: images are encoded again; a PDF loses its document information and XMP data.
    * The file is stored in `uploads/private/evidence/` and served only by `/admin/integrity/{id}/evidence` (ADMIN, audited).
  * Admin: list, detail with the decrypted contact (audited as VIEW), status changes with notes. Closing needs an outcome note.
  * Government: `/government/integrity` shows counts by category × status only.
  * Rate limit: 10 POST requests per hour per IP (`IntegrityRateLimiter`). Multipart limit is now 10 MB; the other uploads keep their own limits.

## 3. Alerts (6 new rules, English texts like the other rules)
| Code | Rule | Severity |
|---|---|---|
| REFEREE_SAME_CLUB | same MAIN referee with the same club ≥ 3 times in a season | HIGH |
| REFEREE_LATE_CHANGE | an official replaced < 24 h before kick-off | MEDIUM |
| INTEGRITY_NO_ACTION | integrity report still RECEIVED after 7 days (id and category only) | HIGH |
| REFEREE_REPORT_MISMATCH | referee report and match sheet differ (score / cards) | HIGH |
| REFEREE_FEES_UNPAID | fees of a match played > 30 days ago unpaid | MEDIUM |
| REFEREE_DECLINED | declined official of an upcoming match not replaced | HIGH |

## 4. Pages
* **Admin:** `admin/referees` (referees, new referee + temporary password, conflicts, ranking, rules and fees), `admin/referee-assignments` (+ `/{fixtureId}`), `admin/integrity`.
  * The match sheet has a new *Referee report* panel.
  * Referee accounts can only be created on the Referees page.
* **Referee:** `referee/dashboard`, `referee/match-report/{fixtureId}`.
* **Director:** `director/officials`.
* **Government:** `government/integrity`.
* **Public:** `/integrity/report`, `/integrity/status`. Officials appear on `/fixtures` once published.
* **Sidebar:** new links for every role. *Report Match-Fixing* is in the League menu.
* All 298 new texts are in English and Amharic.

## 5. Tests (304 in total, all green with `mvn clean verify`)
* **`Stage16aRefereeTest` (MySQL):**
  * Eligibility: each of the 7 reasons, and 3 rest days being enough.
  * The suggestion run 25 times, never with an ineligible official.
  * Saving: an ineligible official is refused; a replacement row and the fee by grade are checked.
  * Secrecy: the service, the `director/officials` page and the public `/fixtures` page, before and after the publication time.
  * Match report: assistant, more than 48 h, before kick-off, a player of another club and a second report are all refused; differences with the sheet are found and the alert fires; verification works.
  * Second yellow card.
  * Anonymous integrity report:
    * the tracking code works;
    * the raw database value is `v1:…` with no plain text;
    * no user or IP in the audit log;
    * evidence: anonymous → login, gov or director → 403, `/uploads/evidence/…` → 404, admin → 200;
    * VIEW audits;
    * the government sees counts only;
    * closing needs an outcome.
  * A referee account is created through `admin/referees`.
* **`RefereeAlertRulesTest`:** each of the 6 rules fires and does not fire.
* **`AccessMatrixTest`:** REFEREE (`ref1`) added; `/referee/**` is REFEREE only, `/integrity/**` is public.
* **`GrantsTest`:** column rights for assignments, reports and integrity reports; ratings and report cards are insert only.

## 6. Manual test (dev profile, password 1234)
1. **admin** → *Referees*: see ref1–ref8.
   * Create a referee (e.g. licence ETH-REF-009, NATIONAL_B, Adama): the temporary password is shown.
   * Under *Conflicts* see ref3 – Fasil Kenema.
2. **admin** → *Referee Assignments* → *Manage* a match more than 24 h away.
   * The eligibility table shows the reasons: ref3 has a conflict with Fasil Kenema; a REGIONAL referee cannot be MAIN in a top-6 match; ref6 cannot officiate Hawassa City, because both are in Hawassa.
   * Click *Suggest* → check → *Save officials*. The list shows *Secret until …*.
3. **director1** → *Match Officials*: that match shows *Announced on …*. The public `/fixtures` page shows no officials.
4. **admin** → *Fixtures*: reschedule the match to later today.
   * director1 and `/fixtures` now show the officials.
5. Log in as the MAIN referee (e.g. **ref1**) → *My Matches*: *Confirm*.
   * Log in as another official of the match → *Decline* with a reason.
   * As admin: a red box on *Referee Assignments*, and the REFEREE_DECLINED alert under gov → *Alerts & Reports*. Replace the official.
6. After kick-off (reschedule to 1 hour ago): **ref1** → *Write report*. Enter 2-1 and a yellow card → *Submit*.
7. **admin** → *Enter Results*: enter 1-1 on the match sheet.
   * The *Referee report* panel lists the differences.
   * gov sees REFEREE_REPORT_MISMATCH.
   * Admin clicks *Verify report*, then *Referee Assignments* → *Rate officials*, then *Unpaid fees* → *Paid* with a reference.
8. Logged out, open *Report Match-Fixing*:
   * Choose a category, a match, a description, a JPG and a contact → *Send*. Note the code.
   * On *Check the status*, enter the code: *Received*.
9. **admin** → *Integrity Reports* → *Open*: the contact is readable, the evidence downloads, and *Audit Log* shows VIEW.
   * Set *Investigating* with a note.
   * **gov** → *Integrity Reports*: only the counts.

Production needs **`INTEGRITY_ENCRYPTION_KEY`** (`openssl rand -base64 32`) in `.env`, next to `TICKET_QR_SECRET`.
