# Security

Status: Stage 12B (December 2026). Every measure below is checked by an automated test where a test is named.
Run them all: `./mvnw clean verify` (256 tests).

## 1. OWASP Top 10 (2021) – how each risk is handled

| Risk | Measures | Evidence |
|---|---|---|
| **A01 Broken access control** | URL rules per role in `SecurityConfig` (deny by default: every URL needs a login unless public). Object checks in the services: a director / manager only reaches records of the OWN club (`AccessDeniedException` → 403); the club id comes from the session, never from the form. Players only see themselves. Private files (receipts, signed contracts) only through a controller that checks ownership. | `AccessMatrixTest`: **172 URLs × 6 roles** (anonymous, PLAYER, MANAGER, DIRECTOR, ADMIN, GOVERNMENT) – not allowed = 302 to /login or 403, allowed = never 403 / 500. `IdorTest`: a club-A director / manager gets **403 on 22 requests** against club B's players, contracts, expenses, receipts, wages, income, trips, inventory and transfers, and no data changes. `PlayerRegistrationFlowTest`, `Stage12aFlowTest` (squad photos of other clubs). |
| **A02 Cryptographic failures** | Passwords: BCrypt (Spring Security default strength). HTTPS only (Nginx, TLS 1.2/1.3, HTTP → HTTPS), HSTS 1 year in prod. Session cookie `Secure` (prod), `HttpOnly`, `SameSite=Lax`. Secrets only in environment variables. | `HardeningTest.firstAdministratorOnlyWhenNoActiveAdminExists` (hash, not the password, is stored). |
| **A03 Injection** | Only JPA / Spring Data parameters and `JdbcTemplate` placeholders – no SQL built from user input. Thymeleaf `th:text` (escaped) everywhere, no `th:utext`. CSV / Excel: a cell starting with `= + - @ TAB CR` gets a leading `'` (formula injection). Content-Security-Policy blocks injected scripts. | `Stage5FlowTest.auditLogFiltersAndCsv`, `ExcelReportWriterTest`, `I18nKeysTest`. |
| **A04 Insecure design** | Business rules in the services: four-eyes principle (nobody approves their own request – also a MySQL CHECK `approved_by <> requested_by` on expenses and trips), insert-only finance tables (corrections are reversal rows), audit log of every change, licence checks, transfer windows, anti-sniping, alert rules for suspicious patterns. | `Stage5FlowTest.directorCannotApproveOwnRequest…`, `Stage9FlowTest.requesterCannotApproveEvenAsDirectorAtDatabaseLevel`, `GrantsTest`. |
| **A05 Security misconfiguration** | Security headers on every response (table below). Error pages without stack traces, messages or exception names (`server.error.include-*=never`). Actuator: only `/actuator/health` (UP/DOWN, no details), every other endpoint off and denied. No demo data / demo accounts in prod. `open-in-view=false`. | `HardeningTest.securityHeadersOnEveryPage`, `…onlyTheHealthEndpointIsPublic…`, `…errorPagesShowNoInternals`. |
| **A06 Vulnerable components** | Versions managed by Spring Boot 4.2.0 (current). OWASP dependency-check in the `security` profile. Maven Enforcer: no library may need a newer Java than the server's Java 17. | see section 5 |
| **A07 Identification and authentication failures** | Password rule: 8–72 characters with letters AND digits (form + service). Lockout: 5 failures in 15 min → user blocked 15 min; Nginx: 10 login POSTs per minute per IP. New session id after login (session fixation), one session per user, 30 min idle timeout, logout = POST + CSRF token, invalidates the session and deletes the cookie. Temporary passwords (12 random chars) must be changed at the first login. First admin from the environment with `must_change_password`. | `SecurityFlowTest.fiveWrongPasswordsBlockTheAccount`, `…logoutAndPasswordChange`, `AccessMatrixTest.sessionIsRefreshedAndLogoutEndsIt`, `HardeningTest.passwordPolicy`, `…weakNewPasswordIsRefused…`, `LoginAttemptServiceTest`. |
| **A08 Software and data integrity** | CSRF token on every POST form and on the WebSocket STOMP CONNECT. Flyway checksums: a changed migration stops the start. Backups with SHA-256 checksums, monthly restore test. | `WebSocketSecurityTest`, `AccessMatrixTest` (POST without token refused). |
| **A09 Logging and monitoring failures** | Audit log in the database for every change (user, time, IP, old / new value) – insert-only, the application cannot change or delete it. Government alerts. Application log: ids only, no names, national ids, phone numbers, passwords or tokens. Health check every 5 min with e-mail. | `Stage5FlowTest.auditRowsHaveNoSecrets`, `GrantsTest`. |
| **A10 SSRF** | The application never fetches URLs given by users. | – |

## 2. HTTP security headers (every response)

| Header | Value |
|---|---|
| Content-Security-Policy | `default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; font-src 'self'; connect-src 'self'; object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'` |
| X-Content-Type-Options | `nosniff` |
| X-Frame-Options | `DENY` |
| Referrer-Policy | `strict-origin-when-cross-origin` |
| Permissions-Policy | `camera=(), microphone=(), geolocation=(), payment=(), usb=()` |
| Strict-Transport-Security | `max-age=31536000 ; includeSubDomains` – **prod profile only** (needs HTTPS) |
| Cache-Control | `no-cache, no-store` for pages (Spring Security), `private, no-store` for receipts |

There is **no inline JavaScript** in any template (all 71 inline `<script>` blocks and 17 `on…=` handlers of the
earlier stages were moved into `/js/*.js`; confirmations use `data-confirm`). Since Stage 14 there are no `style="…"` attributes either: dynamic values (bar widths, club colours) are
`data-width` / `data-color` / `data-club-primary` attributes that `main.js` applies through the CSS object model,
which the policy allows. Fonts are self-hosted (`static/fonts`), no CDN.

### Public player pages (Stage 13)
`/players`, `/players/{id}`, `/players/compare`, `/stats`, `/trophies` need no login and show ONLY public football
data. The SQL behind them (`PlayerStatsQueries`) never selects wages, contracts, national id, date of birth (only the
age is calculated in SQL), complaints, per diems, injury description, transfer fees or agents; injured / suspended
players show "Unavailable". Only ACTIVE / INJURED / SUSPENDED players of LICENSED or PENDING clubs have a profile,
every other id answers 404. Tested in `Stage13FlowTest.publicProfileHidesPrivateData` (all four tabs).

## 3. Input and files

* Every form is a DTO with Bean Validation (`@NotBlank`, `@Size`, `@Pattern`, `@DecimalMin`, `@PastOrPresent` …);
  the services check the business rules again.
* Uploads (`ImageStorageService`): type decided from the file CONTENT (magic numbers), not the name or the
  browser's content type; JPG / PNG / WEBP for images, + PDF for receipts; **SVG never**; size limits (images 2 MB,
  branding 1 MB, receipts 5 MB); random UUID file names; images under `/uploads/public`, receipts under
  `/uploads/private` (no URL, only through the checking controller). Tested in `ImageStorageServiceTest`
  (SVG, SVG renamed `.png`, `.exe` renamed `.png`, too big).
* Request size: Spring 6 MB per file / 7 MB per request, Nginx 8 MB.
* `?lang=` accepts only `en` and `am` (400 otherwise).

## 4. Database

* Three MySQL users: `epl_migrator` (Flyway), `epl_app` (application), `epl_backup` (read-only). MySQL is not
  reachable from outside (no published port / firewall).
* `epl_app` cannot change structure (no CREATE / ALTER / DROP / TRUNCATE) and has NO UPDATE or DELETE on
  `audit_log`, `incomes`, `government_funding`, `tv_distributions`, `bids`, `stock_movements`, `alert_reviews`,
  `transfer_windows`; on `player_match_stats` it may only update the two rating-adjustment columns.
  The rights are given by Flyway (`db/migration/afterMigrateApplied.sql`).
* Check on a server: `sudo mysql epl_management < db/verify_grants.sql` (section 2 lists the INSERT ONLY tables,
  section 3 must return no rows). `GrantsTest` checks the same on the test database (DELETE / UPDATE / DROP /
  ALTER / TRUNCATE refused with MySQL error 1142).

## 5. Vulnerable libraries (OWASP dependency-check)

```bash
# free NVD API key: https://nvd.nist.gov/developers/request-an-api-key  (first run downloads the NVD data: 10-20 min)
./mvnw -Psecurity verify -DnvdApiKey=YOUR_KEY
# report: target/dependency-check-report.html ; the build fails for CVSS >= 7
```
Run it before every release and at least monthly. It was **not run in this stage** (no NVD key on the build
machine). Library state of Stage 12B:
* Spring Boot 4.2.0 manages Spring, Hibernate, Tomcat, Thymeleaf, Jackson, MySQL Connector, Flyway, Testcontainers.
* **OpenPDF was moved from 3.0.7 to 2.0.6**: 3.0.7 (and 2.1+) are built for Java 21 and would crash every PDF report
  on the Java 17 server; 2.0.6 is the newest Java 17 build. A Maven Enforcer rule (`enforceBytecodeVersion`,
  max 17) now stops the build if any library needs a newer Java. Moving the server to Java 21 allows OpenPDF 3.x.
* Apache POI 5.5.1 (current).
* Accepted findings go into `dependency-check-suppressions.xml` with a reason and an expiry date.

## 6. Secrets

* No password or key in the repository. `application*.properties` read `DB_PASSWORD`, `FLYWAY_PASSWORD`,
  `ADMIN_INITIAL_PASSWORD` … from the environment; there is no default for `DB_PASSWORD`.
* `.env.example` lists every variable with placeholder values; `.gitignore` excludes `.env`, `*.env`, logs, backups.
* Server files: `/etc/epl/epl.env` (640 root:epl), `/etc/epl/backup.env` and `*.my.cnf` (600 root).
* `ADMIN_INITIAL_PASSWORD` must be removed after the first login.

## 7. Remaining risks and recommendations

| Risk | Recommendation |
|---|---|
| Login lockout is kept in memory (lost on restart, per application instance) and can be used to block a known user name for 15 min | acceptable for one server; with several instances move it to the database / Redis |
| No second factor | add TOTP for ADMIN and GOVERNMENT accounts (Phase 2) |
| Database connection without TLS (`useSSL=false`) | fine on one host / the Docker network; enable TLS if MySQL moves to another server |
| Uploaded PDFs / images are not virus-scanned | add ClamAV scanning if receipts come from outside the clubs' own staff |
| Backups at the second location are not encrypted | use an encrypted disk, or pipe the files through `gpg --symmetric` in `epl-backup.sh` |
| Dependency-check not yet run | run it with an NVD key before going live (section 5) |
