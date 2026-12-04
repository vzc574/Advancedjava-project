# Stage 12B – Testing, security hardening, going live

No new features. Before 12B the three remaining mock pages became real pages (see 1.0).

## 1.0 Pages that replaced the last Stage 1 mocks
| Page | Role | What it does |
|---|---|---|
| `/director/contracts` (+ `/{id}`) | DIRECTOR | all contracts of the own club (search, ending soon, wage history), **register a player** (age ≥ 16, unique national ID, free shirt number → PENDING), **new contract** for an approved player (no second running contract, max 5 years) |
| `/admin/player-approvals` | ADMIN | pending registrations with warnings (minor, shirt, duplicate person, squad full); approve → ACTIVE + club history; reject with reason (audited) |
| `/player/contract` | PLAYER | own current contract and history |

## 1. Database: Flyway
* `src/main/resources/db/migration/V1__schema.sql` … `V9__system_settings_club_branding_photos.sql`, generated from
  schema.sql + migration_v2…v9 **without** demo data, CREATE USER / GRANT, `USE`, `DROP DATABASE`.
  Reference data stays: V2 trophies, V7 system user 999 (inactive, cannot log in), V9 settings.
* `db/demo/V9_1__demo_data.sql`: all demo rows (dev + test profiles only), users with fixed ids 1–9.
* `db/migration/afterMigrateApplied.sql`: the rights of `epl_app` (insert-only finance tables), given by Flyway
  after a migration was applied (`${app_user}` / `${app_host}` placeholders).
* `db/create_database.sql`: database + users `epl_migrator`, `epl_app`, `epl_backup` (once, as root).
* `db/verify_grants.sql`: shows the rights, lists INSERT ONLY tables.
* Old scripts moved to `db/legacy/` (history only).
* `baseline-on-migrate=true`, `baseline-version=9` (prod) / `9.1` (dev: the old dev database contains the demo
  data). `ddl-auto=validate` stays.
* Verified: an old-style database and a Flyway-built database are **identical** (mysqldump schema diff empty,
  data of all 41 tables equal apart from insert time stamps, same grants). The existing dev database was
  baselined at 9.1 without running anything.

**Database from zero:** `mysql -u root -p -e "SET @app_pw='…', @migrator_pw='…', @backup_pw='…'; SOURCE db/create_database.sql;"`,
then start the application with `FLYWAY_USER=epl_migrator` – Flyway creates V1–V9 (+ demo data in dev) and the
rights. Docker Compose does all of this by itself (tested from an empty volume).

## 2. Clean-up
Removed:
| What | Where it was used |
|---|---|
| `controller/TestDbController.java` (`GET /test-db`) | its rule in `SecurityConfig`, two assertions in `SecurityFlowTest` (now `/admin/dashboard`) |
| `static/js/data.js` (1,080 lines of mock data) | `main.js` helpers that only served it (findById, clubName, playerName, renderRows, statCard, computeStandings, contractForPlayer, DEMO_TODAY dates, badge colours … 30 functions) |
| `EPL_USER` JavaScript object + `CurrentUserAdvice.eplUser()` | footer fragment `currentUser` (replaced by `appContext`: only the application path, as a data attribute) |
| 71 inline `<script>` blocks, 17 `onsubmit` / `onchange` handlers, 5 `javascript:` links | → `main.js` (`data-confirm`, `data-autosubmit`, `data-back`, demo login links), `match-sheet.js`, `data-start-countdowns` |
| `tools/thymeleaf_layout.py` (Stage 3 converter) | – |
| 20 unused imports (alert rules, AdminFixtureController, 3 tests) | – |
| `spring-boot-testcontainers`, `testcontainers-junit-jupiter` (added, then not needed) | – |
| `clubRepository` in `JdbcAlertData` | – |
| defaults `DB_PASSWORD=ChangeThisPassword!2026`, `epl.show-demo-accounts=true`, `logging.level.et.epl=DEBUG` in the common file | now dev-only or environment |

`spring.jpa.open-in-view=false`. A crawl of every reachable page for every role (492 pages) found two pages that
read lazy relations while rendering; fixed with fetch joins:
* `/admin/discipline` – players with their club: `PlayerRepository.findWithClubByStatusIn` (JOIN FETCH, sorted in SQL).
* `/admin/audit-log`, `/government/audit-log` – user of each row: `@EntityGraph("user")` on `AuditLogRepository.findAll(spec, page)`.

N+1 queries (dev profile: Hibernate statistics + `QueryCountInterceptor` logs the SQL count of every page, warns above 30):
| Page | Before | After | Fix |
|---|---|---|---|
| `/market/direct-transfer` | 64 | 6 | running contracts of all target players in one query (`ContractRepository.findRunningForPlayers`) |
| `/admin/clubs` | 31 | 8 | squad size per club in one GROUP BY (`PlayerRepository.countPerClub`); alert engine budget lines of all clubs in 2 queries (`BudgetService.plannedLinesAllClubs`, was 4 per club) |
| `/admin/discipline`, audit log | lazy loading | 1 query | see above |
Highest page now: 9 SQL statements.

## 3. Security (details: docs/SECURITY.md)
* Headers: CSP (no inline JavaScript), nosniff, X-Frame-Options DENY, Referrer-Policy, Permissions-Policy, HSTS (prod).
* Session cookie `EPLSESSION`: HttpOnly, SameSite=Lax, Secure (prod); 30 min; logout invalidates + deletes it.
* CSRF on every form and on the WebSocket CONNECT (existing `WebSocketSecurityTest`).
* `AccessMatrixTest`: 172 URLs × 6 roles (926 requests). `IdorTest`: 22 cross-club requests → 403, no change.
* `PasswordPolicy` (8–72, letters + digits) in the form and the service; lockout unchanged (5 / 15 min); Nginx login rate limit.
* `FirstAdminCreator`: `ADMIN_USERNAME` / `ADMIN_INITIAL_PASSWORD`, only if no ACTIVE admin exists, must change password.
* Errors: `include-stacktrace/message/binding-errors=never`, whitelabel off. Actuator: only `/actuator/health`, no details.
* Secrets only from the environment (`.env.example`, `.gitignore`). OWASP dependency-check: profile `security`.
* **OpenPDF 3.0.7 → 2.0.6**: 3.0.7 is Java 21 bytecode – every PDF report would have failed on the Java 17 server
  (found by the Docker build on JDK 17). Maven Enforcer now rejects any Java > 17 library.

## 4. Profiles
`application.properties` (common, prod-safe defaults) + `application-dev.properties` (show-sql, statistics, no
template cache, DevTools, demo data + accounts, DEBUG) + `application-prod.properties` (Secure cookie, HSTS, cache,
`logs/epl.log` daily / 30 days / 1 GB, WARN root level, no demo data). Default profile: `dev`.
JVM time zone Africa/Addis_Ababa set in `main()`; `hibernate.jdbc.time_zone` too.

## 5. Tests
`./mvnw clean verify` → **256 tests, 0 failures, 0 errors**, BUILD SUCCESS (needs Docker).
* All Spring tests run on Testcontainers MySQL 8.4 (`et.epl.TestDatabase`, registered in
  `src/test/resources/META-INF/spring.factories`): Flyway V1–V9 + demo, the application connects as `epl_app` with
  the production rights.
* New: `AccessMatrixTest`, `IdorTest`, `GrantsTest`, `HardeningTest` (headers, actuator, error pages, password rule,
  first admin).
* Flows required by 12B and where they are tested: login per role – `SecurityFlowTest`; register + approve player –
  `PlayerRegistrationFlowTest`; payroll + payment – `Stage5FlowTest.payrollTwiceCreatesRowsOnce`,
  `partialFullOverpaymentAndMissingReference`; expense request → approve → paid –
  `Stage5FlowTest.managerRequestsDirectorApprovesAndPays`; income reversal – `Stage5FlowTest.incomeAndReversal`;
  trip approval – `Stage9FlowTest.tripFromRequestToOverBudgetCompletion`; auction bid + close + approve transfer –
  `Stage10FlowTest.auctionToApprovedTransfer`; match result → standings + suspension –
  `Stage11FlowTest.resultWithOwnGoalSecondYellowAndRedThenEdit`, `suspendedPlayerCannotBeSelected`; government
  alert appears and is reviewed – `Stage11FlowTest.fundingMismatchAlertAndReview`.
* JaCoCo: service layer `et.epl.service` **83.8 % lines** (4,019 / 4,795), branches 63.8 %; whole application
  83.6 %. Gate: 70 % (fails the build below).

## 6.–7. Deployment, backups
`Dockerfile`, `.dockerignore`, `docker-compose.yml`, `deploy/docker/mysql-init.sh`, `deploy/mysql/epl-mysqld.cnf`,
`deploy/nginx/epl.conf`, `epl-docker.conf`, `epl-bootstrap-http.conf`, `deploy/systemd/epl.service`,
`deploy/backup/epl-backup.sh`, `epl-restore.sh`, `epl-restore-test.sh`, `epl-healthcheck.sh`,
`epl-backup.env.example`, `epl-cron`, `epl-logrotate`. Tested here: image build (JDK 17 → JRE 17, uid 10001),
Compose from an empty volume (Flyway as `epl_migrator`, rights applied, first admin created, health UP, time EAT),
`nginx -t` of all configs, backup retention (3 daily / 2 weekly in a short test), mirror to the second location,
restore test into a temporary database, health check OK / failure.

## 8.–9. Documentation
`README.md`, `docs/DEPLOYMENT.md`, `docs/USER_GUIDE.md`, `docs/SECURITY.md`, `docs/ARCHITECTURE.md` (Mermaid ER
diagram, events and payment extension points), `docs/UAT_CHECKLIST.md`.

## Manual steps on your machine
```bash
cd ~/epl-manager/epl-management
# DB_PASSWORD has no default any more:
export DB_PASSWORD='ChangeThisPassword!2026'          # your epl_app password
# Flyway user: needed only when there is something to migrate (your database is baselined already)
export FLYWAY_USER=root FLYWAY_PASSWORD='<root password>'
./mvnw spring-boot:run                                  # dev profile; first start writes flyway_schema_history (baseline 9.1)
./mvnw clean verify                                     # Docker must be running
```
