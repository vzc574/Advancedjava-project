# Ethiopian Premier League Management System

Web application for the Ethiopian Premier League: clubs, players, contracts and wages, club finance (income,
expenses, budgets, sponsors, TV money), travel, inventory, the transfer market with live auctions, match results,
discipline and licensing, and a government oversight area with alerts. Every change is written to an audit log;
finance tables are insert-only in the database.

| | |
|---|---|
| Language / runtime | Java 17 |
| Framework | Spring Boot 4.2 (Spring MVC, Spring Security 7, Spring Data JPA / Hibernate 7, WebSocket/STOMP) |
| Pages | Thymeleaf (server-side), plain JavaScript files (no inline JavaScript), English + Amharic texts |
| Database | MySQL 8 (8.4 recommended), schema managed by Flyway (`src/main/resources/db/migration`) |
| Reports | OpenPDF 2.0 (PDF), Apache POI (Excel), CSV |
| Tests | JUnit 5, MockMvc, Testcontainers (real MySQL 8.4 in Docker), JaCoCo |

## Screenshots (Stage 14 design)

| Home (dark) | Player profile |
|---|---|
| ![Home page, dark theme](docs/screenshots/home-dark-desktop-en.png) | ![Public player profile](docs/screenshots/profile-dark-desktop-en.png) |
| **Director dashboard (light theme)** | **Phone (360 px)** |
| ![Director dashboard, light theme](docs/screenshots/director-dashboard-light-desktop-en.png) | ![Home page on a phone](docs/screenshots/home-dark-mobile-en.png) |

All screenshots (dark / light, desktop / phone, English / Amharic): `docs/screenshots/`.

## 1. Run it on your computer (dev profile)

Needs: JDK 17 or newer, MySQL 8, Docker (only for the tests).

```bash
# once: database + users (run in the project folder, choose your own passwords)
mysql -u root -p -e "SET @app_pw='DevApp2026', @migrator_pw='DevMig2026', @backup_pw='DevBak2026'; SOURCE db/create_database.sql;"

# every time
export DB_PASSWORD='DevApp2026' FLYWAY_USER=epl_migrator FLYWAY_PASSWORD='DevMig2026'
./mvnw spring-boot:run
```

Open http://localhost:8080. On an EMPTY database Flyway creates the tables (V1–V9) and, in the dev profile only,
the demo data (`db/demo/V9_1__demo_data.sql`). Demo logins, password `1234`:

| Role | Users |
|---|---|
| Admin (league) | `admin` |
| Government | `gov` |
| Club director | `director1` (Saint George), `director2`, `director3` |
| Team manager | `manager1`, `manager2` |
| Player | `player1`, `player5` |

An existing database built with the old `schema.sql` + `migration_v2…v9.sql` is recognised automatically
(baseline 9.1 in dev, 9 in prod) and nothing is run again. The old scripts are kept in `db/legacy/` for history only.

## 2. Profiles and settings

| Profile | Used for | Differences |
|---|---|---|
| `dev` (default) | developer machine | SQL in the console, Hibernate statistics + query count per page, templates not cached, DevTools, demo data + demo accounts on the login page |
| `prod` | the server (`SPRING_PROFILES_ACTIVE=prod`) | no SQL logging, caches on, Secure cookies, HSTS, log file `logs/epl.log` (30 days), no demo data / accounts, first admin from the environment |
| `test` | `./mvnw verify` | Testcontainers MySQL 8.4, demo data, real database rights |

Secrets come ONLY from environment variables, never from files in the repository. All of them: `.env.example`.

| Variable | Meaning |
|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | application database user (insert-only rights) |
| `FLYWAY_USER`, `FLYWAY_PASSWORD` | migration user (creates tables, gives the application user its rights) |
| `ADMIN_USERNAME`, `ADMIN_INITIAL_PASSWORD`, `ADMIN_FULL_NAME` | first administrator, created only if no active administrator exists; must change the password at the first login |
| `EPL_UPLOAD_DIR` | photos, logos, receipts (default `~/epl-uploads`) |
| `LOG_DIR` | prod log folder (default `logs`) |
| `DB_APP_HOST` | host part of the application user for the grants (`localhost`, Docker `%`) |

## 3. Tests

```bash
./mvnw clean verify          # needs Docker: starts MySQL 8.4, runs Flyway V1..V9 + demo data, all tests, coverage
```
* 275 tests: unit tests of the business rules, integration flows (MockMvc + real MySQL), the role access matrix
  over every URL, IDOR tests, database-rights tests, security headers, i18n keys.
* Coverage report: `target/site/jacoco/index.html`. The build fails if the service layer (`et.epl.service`) has
  less than 70 % line coverage.
* Known vulnerable libraries: `./mvnw -Psecurity verify -DnvdApiKey=YOUR_KEY` (docs/SECURITY.md).

## 4. Deployment, operation, documentation

| Document | Content |
|---|---|
| [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md) | Ubuntu server: Docker Compose OR systemd, MySQL, Nginx + HTTPS, backups, restore, health check, updates |
| [docs/USER_GUIDE.md](docs/USER_GUIDE.md) | how each role uses the system |
| [docs/SECURITY.md](docs/SECURITY.md) | security measures (OWASP Top 10), test evidence, remaining risks |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | layers, packages, ER diagram, events and payment extension points |
| [docs/UAT_CHECKLIST.md](docs/UAT_CHECKLIST.md) | acceptance test per role, every page |
| `STAGE*.md` | what each development stage added (history) |

## 5. Project layout

```
src/main/java/et/epl/
  config/       security, web, i18n, settings, scheduling
  controller/   one controller per page area (thin: form -> service -> redirect)
  dto/          form objects with Bean Validation
  entity/       JPA entities (+ enums)
  repository/   Spring Data repositories and read-only query classes
  service/      business rules, audit, alerts (service/alert), reports
  security/     login, lockout, password rules, first administrator, current user
  event/        domain events + logging listener + daily notification scheduler
  payment/      payment gateway extension point (manual payments today)
  report/       PDF / Excel writers
src/main/resources/
  db/migration/ Flyway V1..V9 + afterMigrateApplied.sql (rights of the application user)
  db/demo/      demo data (dev and test only)
  templates/    Thymeleaf pages, static/ CSS + JS, messages*.properties (en, am)
db/             create_database.sql, verify_grants.sql, legacy/ (old scripts)
deploy/         docker, nginx, systemd, mysql, backup scripts
```
