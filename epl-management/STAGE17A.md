# Stage 17A – Youth academy

Most academy players are minors. The privacy rules are in `AcademyService` (service layer) and in
`docs/SECURITY.md` section 6b.

## 1. Database (Flyway `V14__academy.sql`)
| Change | Notes |
|---|---|
| `users.role` + `ACADEMY` | academy coach / staff, portal `academy/dashboard`, own club only |
| `academy_teams` | club, age group `U13 / U15 / U17 / U20`, season, head coach (ACADEMY user); UNIQUE (club, age group, season) |
| `academy_players` | club, team, name, date of birth, position, joined, `guardian_name_encrypted`, `guardian_phone_encrypted` (AES-GCM), school, birth certificate path (required), consent given / date / document, status `ACTIVE / LEFT / PROMOTED`, promoted player |
| `academy_evaluations` | player, date, coach, technical / tactical / physical / mental (1–10), notes – INSERT only |
| `academy_sessions` | team, date, type `TRAINING / MATCH`, opponent + score (MATCH only) |
| `academy_attendance` | session, player, present; UNIQUE (session, player) |
| `academy_history` | `person_key` (SHA-256 of name + date of birth), `name_key`, club, from / to – follows a person across clubs |
| `academy_fraud_warnings` | player, club, finding, created, reviewed by / at, note |
| `academy_access_log` | user, player, action `VIEW / CREATE / UPDATE / DOWNLOAD`, time – INSERT only |
| settings | `academy_min_pro_age` 16, `academy_comp_max_age` 23, `academy_comp_percent` 5, `academy_min_teams` 2 |

Rights of the application user (`afterMigrateApplied.sql`, checked by `GrantsTest`): name, date of birth and birth
certificate of a youth player cannot be changed; no DELETE on any academy table; evaluations and the access log are
INSERT only; history only `to_date`; fraud warnings only the review columns.

Demo data `db/demo/V14_1`: academy staff `acad1` … `acad5` (one per club, password `1234`) and a U17 and a U20 team per
club in the current season (licensing minimum met).

## 2. Access rules (`AcademyService`, tested)
| Who | Sees / does |
|---|---|
| ACADEMY (own club) | teams, players with guardian data and documents, evaluations, sessions, attendance; registers and updates. Other club → 403 |
| DIRECTOR (own club) | the same + **promotion**; creates ACADEMY accounts on *Staff users* |
| MANAGER, PLAYER | nothing (403) |
| ADMIN | `admin/academy`: counts per club and age group, compliance (teams, consent, fraud), age-fraud warnings with review, academy settings. No guardian data, no documents |
| GOVERNMENT | `government/academy`: counts only |
| Public | `/club/{id}`: number of academy teams and youth match results. No names, photos or profiles |

Every view / create / update / download of a youth record → `academy_access_log` (shown on the player file).
Guardian name and phone: AES-256-GCM, key `ACADEMY_ENCRYPTION_KEY` (must differ from the integrity and medical keys).

## 3. Academy pages (ACADEMY and DIRECTOR)
* **Dashboard**: teams this season vs. the licensing minimum, youth players with consent and attendance %, minors without consent, age-fraud warnings, recent sessions.
* **Teams and players**: teams per age group and season; registration of a youth player:
  * **eligibility** – U17 = under 17 on 1 January of the season year (`2026/27` → 1 January 2026), the same for U13 / U15 / U20;
  * **birth certificate required** (JPG / PNG / PDF, private folder `academy/`);
  * guardian consent (date + optional document);
  * **age-fraud check** – the same name with a different date of birth in the academy history (any club, now or before), in another academy or among professional players → a warning for the admin (registration still goes through, the club sees the warning).
* **Player file**: personal record, update (team, guardian, school, consent), left the academy, evaluations with history and trend bars (average of the four scores), attendance per session and %, documents, access log, promotion.
* **Sessions**: create training or match (match needs the opponent), attendance per session (checkboxes). A **minor without consent on the session date cannot be selected** (the save is refused and names the player).

## 4. Promotion (DIRECTOR only)
* Only when the player is at least `academy_min_pro_age` (16) and – if under 18 – has guardian consent.
* Creates a **PENDING** `players` row through the Stage 4 registration (`PlayerRegistrationService`), pre-filled with name, date of birth and position; the director adds national ID, shirt number and foot. Academy status → PROMOTED, history closed.
* The admin's *Player approvals* screen shows **"Academy graduate of &lt;club&gt;"**. After approval the contract follows on *Contracts*.

## 5. Training compensation
* On transfer **approval**, for a player under `academy_comp_max_age` (23) with academy history at clubs **other than the buyer**: `academy_comp_percent` (5 %) of the fee, split between the training clubs in proportion to the days trained (rounded down to the cent; the cents left over go to the club with most days – the shares always add up to the total).
* Booked **in the same transaction** as the approval (`Propagation.MANDATORY`): an income (source TRANSFER, reference `TCOMP-<transfer>`) per training club and one APPROVED TRANSFER expense for the buyer. If anything fails, the approval is rolled back.
* The *Transfer approvals* page shows the compensation (total, clubs, days, amounts) **before** approving.

## 6. Licensing and alerts
* Licensing: new check "At least N academy teams in season X" (`academy_min_teams`, 2).
* Alerts: age-fraud warning not reviewed (HIGH), minor without consent selected in a session (HIGH), academy team without a session in 30 days (MEDIUM).

## 7. Tests (all green with `mvn clean verify`)
* `Stage17aAcademyTest` (8, real MySQL):
  * eligibility from the cut-off date, birth certificate required, other club's team → 403;
  * minors without consent refused in attendance (nothing saved), allowed after consent; attendance %;
  * promotion: under 16 refused, minor without consent refused, ACADEMY staff refused, DIRECTOR → PENDING player, academy PROMOTED, history closed, "Academy graduate of" on the approval screen, no second promotion;
  * age fraud: same name at another club and as a professional → warnings, admin sees them, review needs a note, club cannot review;
  * protection: guardian data encrypted at rest (and not in `audit_log`), equal keys refused, private document path; own club staff + director yes, other club / manager / player / admin / government → 403 on the record; admin aggregates, government counts; CREATE / VIEW / DOWNLOAD logged, log cannot be deleted; same over HTTP; no youth name on public pages, document not under `/uploads`;
  * evaluations (average, bar), youth match result public, licensing check;
  * compensation split adds up exactly; booked inside the approval (incomes per club, buyer expense), `apply()` outside a transaction refused.
* `GrantsTest`: insert-only academy tables and the column rights.
* `AccessMatrixTest`: new role ACADEMY (`acad1`), `/academy/**` only for ACADEMY and DIRECTOR.

## 8. Manual test (dev profile, password `1234`)
1. `acad1` → *Academy*: dashboard shows the U17 and U20 teams of the current season, no players yet.
2. *Teams and players* → register a player born 15 years before 1 January of the season year in U17, with a birth certificate PNG, guardian data, **no consent** → saved; the dashboard lists him under *Minors without consent*.
3. Register a player born 18 years before the cut-off in U17 → refused (*Not eligible for U17*). Without a birth certificate → refused.
4. *Sessions* → new TRAINING today for U17 → tick the player without consent → *No guardian consent* error. On his file set consent + date → the save works; the file shows attendance 100 %.
5. On the file add two evaluations → trend bars; the *Who opened this record* list shows `acad1`.
6. `acad2` → open `/academy/player/<id>` of step 2 → 403. `manager1` / `player1` → `/academy/dashboard` → 403.
7. `acad2` → register a player with the **same name** and a different date of birth → warning shown. `admin` → *Youth academies*: the warning under *Age-fraud warnings*; *Alerts* lists it; review with a note → gone from the alerts.
8. `director1` → *Youth Academy* → a player aged 16 or 17 with consent → *Promote* (national ID, shirt number) → redirected to *Contracts*; `admin` → *Player approvals* shows "Academy graduate of Saint George".
9. `admin` → *Youth academies*: counts and compliance per club, no guardian names; `gov` → *Youth academies*: counts only.
10. Public `/club/1`: *Youth academy* shows "2 teams this season" and youth match results (create a MATCH with opponent and score as `acad1`), no names.
11. Training compensation: approve the player promoted in step 8 and give him a contract (he has academy history at Saint George) → transfer him from Saint George to another club with a fee, through the usual offer flow → `admin` → *Transfer approvals* shows the compensation box → approve → incomes `TCOMP-<id>` at the training clubs, an expense at the buyer.
12. `director1` → *Staff users*: role *Academy staff* can be chosen.

## 9. Production
* Set `ACADEMY_ENCRYPTION_KEY` in `.env` / `/etc/epl/epl.env`: `openssl rand -base64 32`, **different** from `INTEGRITY_ENCRYPTION_KEY` and `MEDICAL_ENCRYPTION_KEY`. Keep it with the backups: without it the guardian data cannot be read.
