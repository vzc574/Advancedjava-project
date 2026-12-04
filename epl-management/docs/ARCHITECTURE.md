# Architecture

## 1. Overview

```mermaid
flowchart LR
    B[Browser<br/>Thymeleaf pages + /js/*.js] -- HTTPS --> N[Nginx<br/>TLS, gzip, /ws upgrade, rate limit]
    N -- HTTP + X-Forwarded-* --> A[Spring Boot application<br/>Java 17]
    A -- JDBC epl_app --> M[(MySQL 8<br/>epl_management)]
    A -- Flyway epl_migrator --> M
    A -- files --> U[/uploads folder<br/>public + private/]
    A -. STOMP over WebSocket .-> B
    C[cron: backup, restore test, health check] --> M
    C --> U
```

One deployable jar (a "modular monolith"), server-side rendered pages, one MySQL database. No external services
are needed to run it.

## 2. Layers

| Layer | Package | Rules |
|---|---|---|
| Web | `controller` | One controller per page area. Reads the logged-in user from `CurrentUser` (never ids of the own user / club from the form), validates the DTO (`@Valid`), calls ONE service method, POST → redirect → GET with a flash message. No business rules, no repositories for writing. |
| Forms | `dto` | Form objects with Bean Validation; texts as `{validation.…}` keys. |
| Business | `service` | All rules (who may do what to which record, amounts, states, four-eyes, limits), transactions (`@Transactional`), audit log (`AuditService`), domain events. Returns records / DTOs that contain everything the page needs (`open-in-view=false`: no lazy loading while rendering). |
| Data | `repository`, `entity` | Spring Data JPA repositories, JPQL with `JOIN FETCH` / `@EntityGraph` where a page shows related rows; read-only reporting queries (`OversightQueries`, `PublicQueries`, `DashboardQueries`) with `JdbcTemplate` and the database views (`v_standings`, `v_club_finance`, …). |
| Cross-cutting | `config`, `security`, `event`, `payment`, `report` | see below |

Money is always `BigDecimal` (DECIMAL(14,2) in MySQL), dates are `java.time`. Display formats come from `ViewFormat`
(`@fmt` in templates): `ETB 25,000`, `dd/MM/yyyy`.

## 3. Packages

```
et.epl
├── EplManagementApplication   start, JVM time zone Africa/Addis_Ababa
├── config        SecurityConfig (URL rules, headers, session), WebSocket(+Security)Config, I18nConfig,
│                 SiteAdvice (settings in every page), ViewFormat (@fmt), AppProperties (app.*),
│                 QueryCountInterceptor (dev: SQL statements per page)
├── security      CustomUserDetailsService, UserPrincipal, CurrentUser, RoleBasedSuccessHandler,
│                 LoginAttemptService + LoginFailureHandler (lockout), PasswordPolicy, PasswordGenerator,
│                 PasswordChangeRequiredFilter, AuditLogoutHandler, FirstAdminCreator
├── controller    Public*, Player*, Manager*, Director*, Admin*, Government*, Market*, Profile, Receipt, errors
├── dto           forms
├── entity        Club, Player, User, Contract, WagePayment, Income, Expense, Budget, Trip, Transfer, Fixture, …
├── repository    Spring Data repositories + *Queries classes
├── service       one service per area (WagePaymentService, ExpenseService, TransferService, BidService, …),
│                 Msg (texts from messages*.properties in Java code), Money, BusinessRuleException
│   └── alert     AlertRule implementations (12 rules), AlertService, JdbcAlertData, AlertPdfWriter
├── event         domain events, LoggingNotificationListener, NotificationScheduler
├── payment       PaymentGateway, PaymentGateways, ManualPaymentGateway, PaymentRequest / PaymentResult
└── report        PdfReportWriter (OpenPDF), ExcelReportWriter (POI), report models
```

Database: `src/main/resources/db/migration` (Flyway `V1`–`V10` + `afterMigrateApplied.sql` for the rights),
`db/demo` (demo data V9_1 + the complete demo season 2025/26 V10_1, dev / test only).

## 4. Data model

The core of the 41 tables (helper tables such as bookings, meal plans, awards and settings are left out).
Every table also has `id`; finance tables are insert-only for the application.

```mermaid
erDiagram
    STADIUMS ||--o{ CLUBS : "home of"
    CLUBS ||--o{ PLAYERS : "registers"
    CLUBS ||--o{ USERS : "staff (director, manager)"
    PLAYERS |o--o| USERS : "player login"
    PLAYERS ||--o{ CONTRACTS : "signs"
    CLUBS ||--o{ CONTRACTS : "employs"
    CONTRACTS ||--o{ WAGE_PAYMENTS : "monthly wage"
    PLAYERS ||--o{ COMPLAINTS : "files"
    PLAYERS ||--o{ PLAYER_CLUB_HISTORY : "career"

    CLUBS ||--o{ INCOMES : "receives"
    INCOMES |o--o| INCOMES : "reversal of"
    CLUBS ||--o{ EXPENSES : "spends"
    USERS ||--o{ EXPENSES : "requests / approves"
    CLUBS ||--o{ BUDGETS : "plans"
    CLUBS ||--o{ GOVERNMENT_FUNDING : "funded by"
    CLUBS ||--o{ SPONSORSHIP_CONTRACTS : "sponsored"
    SPONSORSHIP_CONTRACTS ||--o{ COMMERCIAL_PAYMENTS : "schedule"
    COMMERCIAL_PAYMENTS |o--o| INCOMES : "booked as"
    CLUBS ||--o{ TV_DISTRIBUTIONS : "TV share"

    CLUBS ||--o{ TRIPS : "travels"
    FIXTURES |o--o{ TRIPS : "away match"
    TRIPS ||--o{ PER_DIEMS : "allowances"
    TRIPS ||--o{ EXPENSES : "creates"
    CLUBS ||--o{ INVENTORY_ITEMS : "owns"
    INVENTORY_ITEMS ||--o{ STOCK_MOVEMENTS : "moves"

    CLUBS ||--o{ FIXTURES : "home / away"
    STADIUMS ||--o{ FIXTURES : "venue"
    FIXTURES ||--o{ MATCH_GOALS : "goals"
    FIXTURES ||--o{ PLAYER_MATCH_STATS : "line-ups, ratings"
    FIXTURES ||--o{ DISCIPLINE_RECORDS : "cards, bans"
    PLAYERS ||--o{ DISCIPLINE_RECORDS : "suspended"

    PLAYERS ||--o{ TRANSFER_LISTINGS : "auctioned"
    TRANSFER_LISTINGS ||--o{ BIDS : "receives"
    CLUBS ||--o{ BIDS : "bids"
    PLAYERS ||--o{ TRANSFERS : "moves"
    CLUBS ||--o{ TRANSFERS : "from / to"
    AGENTS |o--o{ TRANSFERS : "commission"
    TRANSFER_LISTINGS |o--o{ TRANSFERS : "sold through"

    USERS ||--o{ AUDIT_LOG : "every change"
    CLUBS ||--o{ ALERT_REVIEWS : "reviewed alerts"

    CLUBS {
        varchar name UK
        enum licence_status
        char primary_color
    }
    PLAYERS {
        varchar national_id UK
        enum position
        enum status "PENDING ACTIVE INJURED SUSPENDED ..."
    }
    USERS {
        varchar username UK
        varchar password_hash "BCrypt"
        enum role "PLAYER MANAGER DIRECTOR ADMIN GOVERNMENT"
        boolean must_change_password
    }
    CONTRACTS {
        date start_date
        date end_date
        decimal monthly_wage
        decimal release_clause
    }
    WAGE_PAYMENTS {
        date month
        decimal amount_due
        decimal amount_paid
        enum status "UNPAID PARTIAL PAID LATE"
    }
    INCOMES {
        decimal amount
        boolean is_reversal
        int reverses_income_id
    }
    EXPENSES {
        enum category
        decimal amount
        enum status "PENDING APPROVED REJECTED PAID"
        int requested_by
        int approved_by "CHECK != requested_by"
    }
    TRANSFERS {
        decimal fee
        enum status
        decimal agent_commission
    }
    AUDIT_LOG {
        enum action
        varchar table_name
        int record_id
        text old_value
        text new_value
        varchar ip_address
    }
```

Views used by the pages and reports: `v_standings`, `v_top_scorers`, `v_player_season_stats`, `v_player_form`,
`v_player_career_stats`, `v_club_finance`, `v_unpaid_wages`, `v_auction_status`.

## 5. Important flows

* **Wages:** `PayrollScheduler` (1st of the month) creates one `wage_payments` row per running contract →
  director records payments (`WagePaymentService.recordPayment` → `PaymentGateways` → audit → `SalaryPaidEvent`).
* **Expenses:** manager requests → director (not the requester) approves / rejects → marks paid with reference →
  budget use and alert rules see it.
* **Corrections:** never UPDATE / DELETE of money rows; `incomes` gets a reversal row pointing to the original,
  `government_funding` a correction row.
* **Transfer market:** listing → bids over WebSocket (`/topic/auction/{id}`, anti-sniping) → `AuctionCloseScheduler`
  closes → seller / player decisions → league approval moves the player, closes and creates contracts, books fee
  income / expense.
* **Match result:** match sheet → goals, stats, ratings → standings (view) → `SuspensionCalculator` bans.
* **Oversight:** `AlertService` evaluates 12 `AlertRule`s on demand (data loaded once per evaluation, two queries
  for the budget lines of all clubs); government reviews alerts; `RiskCalculator` colours each club.

* **Player ratings (Stage 13):** `OverallRatingCalculator` = 50 % form (v_player_form, last 10 rated matches) +
  30 % season average + 20 % career average, null below 5 rated matches; tiers Bronze / Silver / Gold / Elite.
  `PlayerStatsQueries` (JdbcTemplate) reads every number from the views and GROUP BY queries; `PlayerStatsService`
  caches all public cards of a season (`playerCards`), `StatsHubService` the /stats tables (`statsHub`); both are
  cleared by `PublicCacheService.evictResults()` when a match sheet is saved or edited. `PlayerProfileService` (list,
  profile, compare, club-side editing), `TrophyService`, `AwardService`, `AwardSuggestionService` (pure ranking rules).

## 6. Extension points (Phase 2)

### 6.1 Events → notifications
Services publish records from `et.epl.event` through Spring's `ApplicationEventPublisher`:
`SalaryPaidEvent`, `WageOverdueEvent`, `ExpenseSubmittedEvent`, `ExpenseDecidedEvent`, `ContractEndingSoonEvent`,
`TransferStatusChangedEvent`, `ComplaintStatusChangedEvent`, `AuctionOutbidEvent`, `AlertRaisedEvent`
(`NotificationScheduler` raises the time-based ones daily at 07:00). Today `LoggingNotificationListener` writes one
line per event to the logger `et.epl.notifications`, **after the commit** (a rolled-back change sends nothing).

To add SMS / e-mail / push: a new `@Component` with
```java
@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
public void on(SalaryPaidEvent e) { smsGateway.send(phoneOf(e.playerId()), Msg.t("sms.salaryPaid", e.amount())); }
```
No service changes. Events carry ids and amounts, never personal data; the listener loads what it needs.
Use `@Async` for slow channels.

### 6.2 Payments
`WagePaymentService`, `ExpenseService.markPaid` and commercial payments call `PaymentGateways.process(PaymentRequest)`.
`PaymentGateways` asks every `PaymentGateway` bean in `@Order` and uses the first whose `supports(request)` is true;
`ManualPaymentGateway` (lowest order) accepts everything and returns COMPLETED with the reference typed by the user.
`PENDING` / `FAILED` results stop the booking with a message; the audit log stores the gateway name.

To add Telebirr / CBE Birr / Chapa: implement `PaymentGateway` (`name()`, `supports()` e.g. for method TELEBIRR,
`process()` calls the provider and returns the provider reference), annotate `@Component @Order(10)`. For
asynchronous confirmations add a webhook controller that verifies the provider signature and completes the
PENDING payment.

## 7. Other technical decisions

| Topic | Decision |
|---|---|
| Schema | Flyway only; Hibernate `ddl-auto=validate` checks entities against the tables at start-up |
| Rendering | Thymeleaf server-side; JavaScript only for menu, confirmations, live auction (STOMP), file size checks |
| i18n | `messages.properties` / `messages_am.properties` (same keys, test-checked), cookie `EPL_LANG` |
| Caching | `SettingsService` keeps the settings table in memory (reloaded on save); league table, top scorers and transparency in a `ConcurrentMapCacheManager`, cleared every 5 minutes and after results / news change |
| Time | Africa/Addis_Ababa in JVM, JDBC, MySQL, cron; `Clock` bean injected for testable "today" |
| Files | outside the jar (`EPL_UPLOAD_DIR`); new files deleted if the transaction rolls back, old files deleted after commit |
| Tests | Testcontainers MySQL 8.4 with the real migrations and real rights; MockMvc for flows; JaCoCo gate 70 % on services |
