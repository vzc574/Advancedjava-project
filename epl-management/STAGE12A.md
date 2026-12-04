# Stage 12A – System settings, club branding, preparation for Phase 2

## 1. Install
```bash
cd ~/epl-manager/epl-management
mysql -u root -p epl_management < db/migration_v9.sql   # run once; a second run stops at "Table 'system_settings' already exists"

# uploads now live OUTSIDE the application folder (default ~/epl-uploads, or set EPL_UPLOAD_DIR)
mkdir -p ~/epl-uploads && [ -d uploads ] && cp -a uploads/. ~/epl-uploads/

./mvnw test               # 238 tests
./mvnw spring-boot:run
```
migration_v9.sql starts with `SET NAMES utf8mb4` so the "©" of the footer is stored correctly. If you ran an earlier copy
of the file and the footer shows "Â©", repair it once:
```sql
SET NAMES utf8mb4;
UPDATE system_settings SET setting_value = CONVERT(CAST(CONVERT(setting_value USING latin1) AS BINARY) USING utf8mb4)
 WHERE setting_key = 'footer_text' AND HEX(setting_value) LIKE 'C382C2A9%';
```

## 2. Database changes (migration_v9.sql)
| Change | Why |
|---|---|
| new `system_settings` (setting_key PK, setting_value, updated_by, updated_at) + 11 rows | admin/settings; read through SettingsService (cache) |
| new `club_profile_requests` (+ generated `pending_club_id` with UNIQUE, colour CHECKs, reject note CHECK) | logo / colours / description requests; at most ONE pending per club, enforced by MySQL |
| `clubs`: `primary_color`, `secondary_color` (CHAR(7), `#RRGGBB` CHECK), `short_description` | branding on the public pages |
| `users`: `photo_url` | profile picture in the header |
| GRANT SELECT, INSERT, UPDATE on both new tables (no DELETE) | history of decisions is kept |

## 3. What was built
| Area | Where |
|---|---|
| Settings | `/admin/settings` (ADMIN): names, footer, contact, season, logo + favicon (PNG/JPG/WEBP, max 1 MB, never SVG). `SettingsService` caches the table and reloads on save; every changed key is audited with old and new value. The season of every dashboard, report, budget, alert and the transfer window now comes from here; `app.current-season / season-start / season-end` are only the first-start defaults. `SiteAdvice` puts `site` (name, logo, favicon, footer, contact) into every page: header, footer, `<title>` and favicon. |
| Club profile | `/director/club-profile` (DIRECTOR, own club only): current profile + request form (no name field). `/admin/club-profile-requests` (ADMIN): current vs requested side by side, logo previews, colour swatches; Approve copies the values (old logo file deleted after the commit), Reject needs a reason (the requested logo file is deleted). Club names stay on `/admin/clubs`. Public club page + club cards show an accent border in the club colour and the description. |
| Photos | `/manager/squad` and `/director/squad`: squad of the OWN club with photo upload/replace (another club's player → 403). `/admin/photos`: every player photo and profile picture, remove with a reason (audited). `/profile`: own picture upload/remove, shown in the header. Files: type from the content (magic numbers), random UUID names, size limits, stored in `app.upload-dir` (`${EPL_UPLOAD_DIR:${user.home}/epl-uploads}`), old file deleted after the commit, new file deleted if the transaction rolls back. |
| i18n | `messages.properties` (≈2,500 keys) + `messages_am.properties` (same keys, English placeholders). All templates use `#{...}` (`#messages.msg(...)` inside `${...}`); flash messages and business errors use `Msg.t(key, args)`; validation messages use `{validation...}` keys; enum labels come from `enum.<Type>.<VALUE>` through `@fmt.label`; JavaScript texts come from `js.*` keys (hidden `#eplText` element in the footer, read by `EplText`). Cookie `EPL_LANG` (1 year) + `?lang=en` / `?lang=am` (any other value → 400); EN / አማ switch in the header; `<html lang>` follows the language; UTF-8 for properties, responses and the JDBC connection. |
| Events | `et.epl.event`: SalaryPaidEvent, WageOverdueEvent, ExpenseSubmittedEvent, ExpenseDecidedEvent (APPROVED / REJECTED / PAID), ContractEndingSoonEvent, TransferStatusChangedEvent, ComplaintStatusChangedEvent, AuctionOutbidEvent, AlertRaisedEvent. Published by the services; `LoggingNotificationListener` writes one line to the `et.epl.notifications` log AFTER the commit. `NotificationScheduler` runs daily 07:00 Addis Ababa: contracts ending in exactly 30 / 90 days, players with 2+ unpaid earlier months, new unreviewed alerts. |
| Payments | `et.epl.payment`: `PaymentGateway` (name, supports, process), `PaymentRequest`, `PaymentResult` (COMPLETED / PENDING / FAILED + reference), `ManualPaymentGateway` (current behaviour, asked last), `PaymentGateways` (picks the first gateway that supports the method). Wage payments, commercial payments received and expense "mark as paid" go through it; the audit log records the gateway. A Telebirr/Chapa class in Phase 2 is just a new `@Component` with a higher `@Order`. |

## 4. Manual test (logins: admin / director1 / manager1 / gov, password 1234)

### 4.1 Settings
1. admin → **System Settings**: change *Application name* to `Addis League Desk`, footer text to `Test footer`, upload a PNG logo → **Save**.
   The header, the browser tab title and the footer change at once (also on the public home page when logged out).
2. Upload an `.svg` file as favicon → refused. A 1.5 MB PNG → "max 1 MB".
3. Season `2026/28` → refused (the years must follow each other). Set everything back.
4. director1 opens `/admin/settings` → 403 page.
```sql
SELECT setting_key, setting_value, updated_by, updated_at FROM system_settings;
SELECT old_value, new_value FROM audit_log WHERE table_name = 'system_settings' ORDER BY id DESC LIMIT 5;
```

### 4.2 Club profile
1. director1 → **Club Profile**: primary colour `#112233`, a description, a PNG logo → **Send request**. The page shows "Request pending".
2. Try to send another one: the form is gone; a forced POST gives "already a pending profile request".
3. admin → **Club Profile Requests**: current and requested side by side, changed values highlighted.
   **Reject** without a reason → refused; with a reason → the club keeps its colours and the uploaded logo file is deleted.
4. director1 sends a new request → admin **Approve** → `/club/1` and `/clubs` show the new colour border, logo and description.
```sql
SELECT id, club_id, status, primary_color, logo_url, review_note, reviewed_by FROM club_profile_requests ORDER BY id DESC;
SELECT id, name, logo_url, primary_color, secondary_color, short_description FROM clubs WHERE id = 1;
-- one pending per club is enforced by MySQL too (error 1062):
INSERT INTO club_profile_requests (club_id, primary_color, requested_by) VALUES (1, '#000000', 3), (1, '#111111', 3);
```

### 4.3 Photos
1. manager1 → **Squad** → "Upload photo" for a player → the photo appears. director1 → **Squad** does the same.
2. Rename a `.exe` (or a text file) to `photo.png` and upload → "Only JPG, PNG or WEBP files are allowed."
3. gov → **My Profile** → upload a picture → it appears in the header instead of the initials. "Remove picture" removes it.
4. admin → **Photos** → remove a player photo with a reason.
```sql
SELECT id, first_name, photo_url FROM players WHERE photo_url IS NOT NULL;
SELECT action, table_name, record_id, new_value FROM audit_log WHERE table_name IN ('players','users') ORDER BY id DESC LIMIT 5;
```
```bash
ls ~/epl-uploads/public/players ~/epl-uploads/public/users     # random UUID names; replaced files are gone
```

### 4.4 Language
Click **አማ** in the header → every page still works (the Amharic file holds the English texts until Phase 2), the cookie
`EPL_LANG=am` keeps the choice after logout/login, `<html lang="am">`. **EN** switches back. `/?lang=xx` → 400.
To translate: edit the values in `src/main/resources/messages_am.properties` (keep `{0}` and doubled quotes).

### 4.5 Events and payments
1. director1 → **Wages** → record a payment. The application log shows
   `SALARY_PAID wage=… player=… amount=… status=…` (logger `et.epl.notifications`).
2. manager1 requests an expense → `EXPENSE_SUBMITTED`; director approves / rejects / marks paid → `EXPENSE_DECIDED`.
3. A bid that beats another club → `AUCTION_OUTBID`. Complaint review / resolve → `COMPLAINT_STATUS`.
```sql
SELECT action, new_value FROM audit_log WHERE table_name IN ('wage_payments','expenses','commercial_payments')
 AND new_value LIKE '%"gateway"%' ORDER BY id DESC LIMIT 3;        -- "gateway":"MANUAL"
```

## 5. Tests (238, all passing)
New:
- `Stage12aFlowTest`:
  - settings change shown in header, footer and `<title>`, audited;
  - invalid season refused;
  - 403 for DIRECTOR / MANAGER / PLAYER / GOVERNMENT on admin/settings;
  - one pending request only;
  - approve copies the values (public page shows them);
  - reject needs a note and keeps the old values;
  - the director cannot change the club name;
  - invalid colour refused;
  - squad photo for own club only (403 for another club and for a player);
  - admin removal audited;
  - profile picture in the header;
  - SVG and fake `.png` refused;
  - too-big upload refused;
  - `?lang=am` / cookie / `?lang=xx` → 400.
- `I18nKeysTest`:
  - same keys in both files;
  - every value is a valid MessageFormat;
  - every `#{key}`, `#messages.msg('key')`, `Msg.t("key")` and `{validation…}` key exists;
  - every enum value has a label.
- `DomainEventsTest`: a real commit delivers SalaryPaidEvent after the commit; a rollback delivers nothing.
- `PaymentGatewaysTest`: the manual gateway keeps the reference; a specific gateway wins over the manual one; FAILED / PENDING stop the payment.
- `ImageStorageServiceTest`: + SVG (by name and disguised as .png), an `.exe` renamed `.png`, the 1 MB branding limit.

## 6. Known gap (from earlier stages)
`/player/contract`, `/director/contracts` and `/admin/player-approvals` are still the static mock pages from Stage 1
(no controller, they read `static/js/data.js`) and return 404. Stage 12B removes data.js, so they need a decision there.
