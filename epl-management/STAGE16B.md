# Stage 16B – Player medical records and fitness

Medical data is the most sensitive data in the system. The privacy rules are in `MedicalService` (service layer) and in
`docs/SECURITY.md` section 6a.

## 1. Database (Flyway `V13__medical.sql`)
| Change | Notes |
|---|---|
| `users.role` + `MEDICAL` | club doctor / physiotherapist, portal `medical/dashboard`, own club only |
| `medical_records` | player, club (whose staff wrote it), type `INJURY / ILLNESS / CHECKUP / SURGERY`, date, body part, severity `MINOR / MODERATE / SEVERE`, `diagnosis_encrypted`, `treatment_encrypted` (AES-GCM), expected / actual return, created by / at, updated at |
| `medical_documents` | record, private file path (`medical/<uuid>.<ext>`), original name, uploaded by / at |
| `fitness_tests` | player, date, type `SPRINT_30M / YO_YO / VERTICAL_JUMP / WEIGHT / BODY_FAT / RESTING_HR`, value `DECIMAL(8,2)`, unit, recorded by |
| `medical_clearances` | player, optional record, cleared, date, valid until, cleared by, note |
| `medical_access_log` | user, player, record, action `VIEW / CREATE / UPDATE / DOWNLOAD`, time – INSERT only |
| settings | `medical_checkup_months` 12, `medical_checkup_min_percent` 90, `medical_retention_years` 5 |

Rights of the application user (`afterMigrateApplied.sql`, checked by `GrantsTest`):
* `medical_records`: UPDATE only on body part, severity, diagnosis, treatment, expected / actual return, `updated_at`. No DELETE, no change of player, club or author.
* `medical_documents`, `fitness_tests`, `medical_clearances`, `medical_access_log`: INSERT only.

Demo data `db/demo/V13_1`: medical staff `med1` … `med5` (one per club, password `1234`) and a cleared pre-season checkup (two months ago) for every squad player, so the demo squads meet the checkup rule.

## 2. Access rules (`MedicalService`, every row tested)
| Who | Sees / does |
|---|---|
| MEDICAL (own club) | everything of the own club's players: records with diagnosis and treatment, documents, clearances, fitness; creates and corrects them. Another club's player or record → 403 |
| PLAYER | `player/medical`: own records (read-only), fitness tests, clearance status, and the **access log** (who opened his data, when, what) |
| MANAGER (own club) | `manager/availability`: available / unavailable, body part, expected return. No diagnosis, treatment or documents |
| DIRECTOR (own club) | `director/availability`: the same + the club's MEDICAL expenses of the season |
| ADMIN | `admin/medical`: injury counts per club × body part × severity, checkup share per club (licensing), the medical settings. No names, no diagnosis |
| GOVERNMENT / public | nothing personal; the public profile still shows only AVAILABLE / UNAVAILABLE |

* Every view, create, update and download of personal medical data → `medical_access_log` (not `audit_log`). The `audit_log` entries about medical records (CREATE / UPDATE, status changes) never contain diagnosis or treatment.
* Diagnosis and treatment: AES-256-GCM via the JPA `MedicalEncryptedConverter`, key `MEDICAL_ENCRYPTION_KEY` (base64 of 32 bytes). The app does not start without it or when it equals the integrity key. The AES-GCM code is shared with Stage 16A (`service/crypto/AesGcm`).
* Documents: JPG / PNG / PDF, max 10 MB, metadata removed, in the private folder `medical/`; downloaded only through `/medical/documents/{id}` (club's medical staff) or `/player/medical/documents/{id}` (the player himself), `no-store`, as an attachment.

## 3. Medical staff pages (role MEDICAL)
* **Dashboard** `medical/dashboard`: injured players (overdue rows red), expected back this week, overdue returns, players without a valid pre-season checkup, squad list, records past retention.
* **Player file** `medical/player/{id}`: records (with documents and a correction form), new record, clearances, fitness history with trend bars and a form to add a result.
* **Injury → INJURED:** an INJURY / ILLNESS / SURGERY record makes an ACTIVE player INJURED and fills the availability fields (body part, latest expected return).
* **Return to play only through a clearance:** a cleared clearance of an open record sets its actual return; when no record is left open the player becomes ACTIVE. A "not cleared" clearance changes nothing. There is no manual INJURED / ACTIVE switch for the manager (the squad page says that the medical staff sets it).
* **Fitness** `medical/fitness`: add results (unit follows the test), latest results of the club; per player the history per test type as CSS bars (relative to the best value, "lower / higher is better" shown).
* **Medical expenses** `medical/expenses`: request a MEDICAL expense through `ExpenseService` (the director approves as usual). Medical staff can only request the category MEDICAL. The form warns not to write a diagnosis.
* **Accounts:** the director creates MEDICAL accounts on *Staff users* (`DIRECTOR_MAY_CREATE` + MEDICAL).

## 4. Pre-season checkup rule
* Valid checkup = a cleared clearance of a CHECKUP record in the last `medical_checkup_months` (12) and not past its *valid until*.
* **Match sheet** (Stage 11): players without a valid checkup are marked *No checkup*. Saving with such a player needs an override reason (≥ 5 characters). The save then shows a warning and writes the reason to the audit log. Players already on a saved sheet (edit) are not checked again.
* **Licensing** (Stage 11): new check "At least 90 % of the squad with a valid pre-season checkup" (setting `medical_checkup_min_percent`).

## 5. Data retention
* `medical_retention_years` (5): records of players who left the club (other club, released) whose last activity is older than that are listed on the medical dashboard.
* `MedicalRetentionScheduler` (02:00 on the 1st of every month) writes the count per club to the audit log. **Nothing is deleted automatically.** Off with `app.medical.retention-enabled=false` (tests).

## 6. Tests (all green with `mvn clean verify`)
* `Stage16bMedicalTest` (7, real MySQL):
  * injury → INJURED; correction and "not cleared" keep INJURED; clearance → ACTIVE + actual return; no double clearance; manager / director cannot create records or clearances;
  * raw `diagnosis_encrypted` / `treatment_encrypted` are not plain text, decrypt correctly, random IV, no diagnosis in `audit_log`, same key for both purposes refused;
  * every row of the access table at service level (MEDICAL own / other club, PLAYER own / other, MANAGER, DIRECTOR + costs, ADMIN aggregates, GOVERNMENT nothing);
  * the same over HTTP: diagnosis on the medical file and the player's page, never on availability, admin, public profile; 403 for other club's staff, manager, admin, government;
  * documents: private path, download by staff and the player logged as DOWNLOAD; other club's staff, other player, manager, admin → 403; anonymous → login; not reachable under `/uploads`;
  * checkup rule: valid / invalid checkup, licensing check OK / not OK, match sheet refused without override, saved with override (warning + audit);
  * access log VIEW / CREATE / UPDATE, the log cannot be deleted, a record of a player who left 6 years ago is listed and not deleted.
* `GrantsTest`: the four insert-only tables and the column rights of `medical_records`.
* `AccessMatrixTest`: new role MEDICAL (`med1`), `/medical/**` only for MEDICAL.

## 7. Manual test (dev profile, password `1234`)
1. `med1` → *Medical*: dashboard shows the Saint George squad, nobody without a checkup.
2. Open a player → *New record*: INJURY, body part "Hamstring", severity MODERATE, a diagnosis, expected return in 10 days → the player is INJURED.
3. Upload a PNG or PDF on the record; download it. Try `/uploads/medical/<file>` → not found.
4. `manager1` → *Availability*: the player is *Unavailable*, "Hamstring" and the date are shown, no diagnosis. *Squad* shows the notice that the medical staff sets the status.
5. `director1` → *Availability*: same + *Medical costs*. On *Staff users* the role *Medical staff* can be chosen.
6. `med1` → the player → *Clearances*: choose the injury, save → the player is ACTIVE again.
7. `player1` → *My medical data*: own records (with diagnosis), clearance status, and `med1` in *Who accessed my medical data*.
8. `med2` → open `/medical/player/1` → 403.
9. `admin` → *Medical overview*: counts and checkup share per club, no names; change *checkup valid for* to 1 month → *Licensing* and the match sheet now flag every player (checkups are 2 months old); set it back to 12.
10. `admin` → match sheet of a past fixture with a player without a checkup → error; enter an override reason → saved with a warning.
11. `med1` → *Fitness tests*: add two SPRINT_30M results for a player → bars on his file.
12. `med1` → *Medical expenses*: request "MRI scan, 1 player" → `director1` sees it under expenses and under *Medical costs*.

## 8. Production
* Set `MEDICAL_ENCRYPTION_KEY` in `.env` / `/etc/epl/epl.env`: `openssl rand -base64 32`, **different** from `INTEGRITY_ENCRYPTION_KEY`. Keep it with the backups: without it the diagnoses cannot be read.
