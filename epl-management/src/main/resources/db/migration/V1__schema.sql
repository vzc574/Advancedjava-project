-- =====================================================================
--  Flyway V1: schema
--  Generated from schema.sql (Stage 12B). Structure and reference data only: the demo data is in
--  db/demo/V9_1__demo_data.sql (dev and test profiles), the database user and grants in db/grants.sql.
--  NEVER edit an applied migration: add V10__... for the next change.
-- =====================================================================

-- =====================================================================
--  Ethiopian Premier League Management System
--  MySQL 8 database schema  (Stage 1)
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. CORE: stadiums, clubs, users
-- ---------------------------------------------------------------------
CREATE TABLE stadiums (
    id                    INT AUTO_INCREMENT PRIMARY KEY,
    name                  VARCHAR(120) NOT NULL,
    city                  VARCHAR(80)  NOT NULL,
    owner_name            VARCHAR(120),                 -- e.g. city administration
    capacity              INT,
    rental_fee            DECIMAL(12,2) DEFAULT 0,
    revenue_share_percent DECIMAL(5,2)  DEFAULT 0       -- % of ticket money to stadium owner
);

CREATE TABLE clubs (
    id            INT AUTO_INCREMENT PRIMARY KEY,
    name          VARCHAR(120) NOT NULL UNIQUE,
    city          VARCHAR(80)  NOT NULL,
    stadium_id    INT,
    president     VARCHAR(120),
    founded_year  INT,
    logo_url      VARCHAR(255),
    licence_status ENUM('LICENSED','PENDING','NOT_LICENSED') DEFAULT 'PENDING',
    created_at    TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (stadium_id) REFERENCES stadiums(id)
);

CREATE TABLE players (
    id             INT AUTO_INCREMENT PRIMARY KEY,
    first_name     VARCHAR(60)  NOT NULL,
    last_name      VARCHAR(60)  NOT NULL,
    date_of_birth  DATE         NOT NULL,
    national_id    VARCHAR(40)  NOT NULL UNIQUE,          -- stops double registration / fake identity
    nationality    VARCHAR(60)  DEFAULT 'Ethiopian',
    position       ENUM('GK','DEF','MID','FWD') NOT NULL,
    shirt_number   INT,
    club_id        INT,
    status         ENUM('PENDING','ACTIVE','INJURED','SUSPENDED','REJECTED','RELEASED') DEFAULT 'PENDING',
    registered_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    approved_by    INT NULL,                              -- league admin user id
    FOREIGN KEY (club_id) REFERENCES clubs(id)
);

CREATE TABLE users (
    id             INT AUTO_INCREMENT PRIMARY KEY,
    username       VARCHAR(60)  NOT NULL UNIQUE,
    password_hash  VARCHAR(100) NOT NULL,                 -- BCrypt, never plain text
    full_name      VARCHAR(120) NOT NULL,
    email          VARCHAR(120),
    phone          VARCHAR(30),
    role           ENUM('PLAYER','MANAGER','DIRECTOR','ADMIN','GOVERNMENT') NOT NULL,
    club_id        INT NULL,                              -- NULL for ADMIN and GOVERNMENT
    player_id      INT NULL,                              -- only for PLAYER role
    active         BOOLEAN DEFAULT TRUE,
    created_at     TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (club_id)   REFERENCES clubs(id),
    FOREIGN KEY (player_id) REFERENCES players(id)
);

ALTER TABLE players ADD FOREIGN KEY (approved_by) REFERENCES users(id);

-- ---------------------------------------------------------------------
-- 2. CONTRACTS AND WAGES  (Phase 1)
-- ---------------------------------------------------------------------
CREATE TABLE contracts (
    id              INT AUTO_INCREMENT PRIMARY KEY,
    player_id       INT NOT NULL,
    club_id         INT NOT NULL,
    start_date      DATE NOT NULL,
    end_date        DATE NOT NULL,
    monthly_wage    DECIMAL(12,2) NOT NULL,
    signing_bonus   DECIMAL(12,2) DEFAULT 0,
    bonus_terms     VARCHAR(255),
    release_clause  DECIMAL(14,2),
    status          ENUM('ACTIVE','EXPIRED','TERMINATED') DEFAULT 'ACTIVE',
    created_at      TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (player_id) REFERENCES players(id),
    FOREIGN KEY (club_id)   REFERENCES clubs(id),
    CHECK (end_date > start_date)
);

CREATE TABLE wage_payments (
    id                 INT AUTO_INCREMENT PRIMARY KEY,
    contract_id        INT  NOT NULL,
    month              DATE NOT NULL,                    -- first day of the month, e.g. 2026-11-01
    amount_due         DECIMAL(12,2) NOT NULL,
    amount_paid        DECIMAL(12,2) DEFAULT 0,
    payment_date       DATE,
    payment_method     ENUM('BANK','TELEBIRR','CHAPA','CASH'),
    payment_reference  VARCHAR(80),                      -- bank / mobile money transaction no.
    status             ENUM('PAID','PARTIAL','LATE','UNPAID') DEFAULT 'UNPAID',
    FOREIGN KEY (contract_id) REFERENCES contracts(id),
    UNIQUE (contract_id, month)
);

CREATE TABLE complaints (
    id           INT AUTO_INCREMENT PRIMARY KEY,
    player_id    INT NOT NULL,
    subject      VARCHAR(150) NOT NULL,
    description  TEXT,
    amount_owed  DECIMAL(12,2) DEFAULT 0,
    status       ENUM('OPEN','IN_REVIEW','RESOLVED') DEFAULT 'OPEN',
    created_at   TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    resolved_by  INT NULL,
    FOREIGN KEY (player_id)   REFERENCES players(id),
    FOREIGN KEY (resolved_by) REFERENCES users(id)
);

-- ---------------------------------------------------------------------
-- 3. CLUB FINANCE  (Phase 1)
-- ---------------------------------------------------------------------
CREATE TABLE government_funding (
    id           INT AUTO_INCREMENT PRIMARY KEY,
    club_id      INT NOT NULL,
    amount       DECIMAL(14,2) NOT NULL,
    date         DATE NOT NULL,
    budget_year  VARCHAR(9) NOT NULL,                    -- e.g. 2026/27
    purpose      VARCHAR(255),
    recorded_by  INT NOT NULL,
    FOREIGN KEY (club_id)     REFERENCES clubs(id),
    FOREIGN KEY (recorded_by) REFERENCES users(id)
);

CREATE TABLE incomes (
    id           INT AUTO_INCREMENT PRIMARY KEY,
    club_id      INT NOT NULL,
    source       ENUM('TICKETS','SPONSOR','GOVERNMENT','TV','MERCHANDISE','ADVERTISING','TRANSFER','OTHER') NOT NULL,
    amount       DECIMAL(14,2) NOT NULL,
    date         DATE NOT NULL,
    reference    VARCHAR(80),                            -- receipt / bank reference
    description  VARCHAR(255),
    recorded_by  INT NOT NULL,
    created_at   TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (club_id)     REFERENCES clubs(id),
    FOREIGN KEY (recorded_by) REFERENCES users(id),
    CHECK (amount > 0)
);

CREATE TABLE expenses (
    id             INT AUTO_INCREMENT PRIMARY KEY,
    club_id        INT NOT NULL,
    category       ENUM('WAGES','TRAVEL','HOTEL','TRANSPORT','NUTRITION','EQUIPMENT','STADIUM','MEDICAL','ADMIN','OTHER') NOT NULL,
    description    VARCHAR(255) NOT NULL,
    amount         DECIMAL(14,2) NOT NULL,
    payment_method ENUM('BANK','TELEBIRR','CHAPA','CASH') DEFAULT 'BANK',
    receipt_no     VARCHAR(80),
    requested_by   INT NOT NULL,
    approved_by    INT NULL,
    status         ENUM('PENDING','APPROVED','REJECTED','PAID') DEFAULT 'PENDING',
    request_date   TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    decision_date  TIMESTAMP NULL,
    FOREIGN KEY (club_id)      REFERENCES clubs(id),
    FOREIGN KEY (requested_by) REFERENCES users(id),
    FOREIGN KEY (approved_by)  REFERENCES users(id),
    CHECK (amount > 0),
    CHECK (approved_by IS NULL OR approved_by <> requested_by)   -- anti-corruption rule
);

CREATE TABLE budgets (
    id              INT AUTO_INCREMENT PRIMARY KEY,
    club_id         INT NOT NULL,
    season          VARCHAR(9) NOT NULL,
    category        VARCHAR(40) NOT NULL,                -- same names as expenses.category
    planned_amount  DECIMAL(14,2) NOT NULL,
    FOREIGN KEY (club_id) REFERENCES clubs(id),
    UNIQUE (club_id, season, category)
    -- actual amount is calculated from expenses, not stored
);

-- Audit log: the Java code only INSERTs here. No UPDATE / DELETE permission is given (see bottom).
CREATE TABLE audit_log (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id     INT,
    action      ENUM('CREATE','UPDATE','DELETE','APPROVE','REJECT','LOGIN','LOGOUT') NOT NULL,
    table_name  VARCHAR(60),
    record_id   INT,
    old_value   TEXT,
    new_value   TEXT,
    ip_address  VARCHAR(45),
    timestamp   TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (user_id) REFERENCES users(id)
);

-- ---------------------------------------------------------------------
-- 4. COMMERCIAL: sponsorship, advertising, TV, kit supplier  (Phase 2)
-- ---------------------------------------------------------------------
CREATE TABLE sponsorship_contracts (
    id                INT AUTO_INCREMENT PRIMARY KEY,
    club_id           INT NULL,                          -- NULL = league-wide deal (e.g. TV rights)
    sponsor_name      VARCHAR(120) NOT NULL,
    type              ENUM('SHIRT','STADIUM','TV','KIT_SUPPLIER','ADVERTISING') NOT NULL,
    value             DECIMAL(14,2) NOT NULL,
    start_date        DATE NOT NULL,
    end_date          DATE NOT NULL,
    payment_schedule  ENUM('ONCE','MONTHLY','QUARTERLY','YEARLY') DEFAULT 'YEARLY',
    document_url      VARCHAR(255),                      -- scanned signed contract
    FOREIGN KEY (club_id) REFERENCES clubs(id)
);

CREATE TABLE commercial_payments (
    id            INT AUTO_INCREMENT PRIMARY KEY,
    contract_id   INT NOT NULL,
    amount        DECIMAL(14,2) NOT NULL,
    due_date      DATE NOT NULL,
    received_date DATE NULL,                             -- NULL = not yet received
    reference     VARCHAR(80),
    FOREIGN KEY (contract_id) REFERENCES sponsorship_contracts(id)
);

CREATE TABLE ad_spaces (
    id        INT AUTO_INCREMENT PRIMARY KEY,
    club_id   INT NOT NULL,
    location  ENUM('STADIUM_BOARD','SHIRT_SLEEVE','SHIRT_BACK','DIGITAL','PROGRAMME') NOT NULL,
    price     DECIMAL(12,2) NOT NULL,
    buyer     VARCHAR(120),
    status    ENUM('AVAILABLE','SOLD') DEFAULT 'AVAILABLE',
    FOREIGN KEY (club_id) REFERENCES clubs(id)
);

-- ---------------------------------------------------------------------
-- 5. LEAGUE OPERATIONS: fixtures, discipline, stadium bookings  (Phase 3)
-- ---------------------------------------------------------------------
CREATE TABLE fixtures (
    id            INT AUTO_INCREMENT PRIMARY KEY,
    season        VARCHAR(9) NOT NULL,
    week          INT NOT NULL,
    home_club_id  INT NOT NULL,
    away_club_id  INT NOT NULL,
    stadium_id    INT,
    match_date    DATETIME NOT NULL,
    home_score    INT NULL,
    away_score    INT NULL,
    attendance    INT NULL,
    status        ENUM('SCHEDULED','PLAYED','POSTPONED') DEFAULT 'SCHEDULED',
    FOREIGN KEY (home_club_id) REFERENCES clubs(id),
    FOREIGN KEY (away_club_id) REFERENCES clubs(id),
    FOREIGN KEY (stadium_id)   REFERENCES stadiums(id),
    CHECK (home_club_id <> away_club_id)
);

CREATE TABLE discipline_records (
    id                  INT AUTO_INCREMENT PRIMARY KEY,
    player_id           INT NOT NULL,
    fixture_id          INT NOT NULL,
    card_type           ENUM('YELLOW','RED') NOT NULL,
    minute              INT,
    suspension_matches  INT DEFAULT 0,
    FOREIGN KEY (player_id)  REFERENCES players(id),
    FOREIGN KEY (fixture_id) REFERENCES fixtures(id)
);

CREATE TABLE stadium_bookings (
    id          INT AUTO_INCREMENT PRIMARY KEY,
    stadium_id  INT NOT NULL,
    club_id     INT NOT NULL,
    fixture_id  INT NULL,                                -- NULL = training booking
    start_time  DATETIME NOT NULL,
    end_time    DATETIME NOT NULL,
    fee         DECIMAL(12,2) DEFAULT 0,
    FOREIGN KEY (stadium_id) REFERENCES stadiums(id),
    FOREIGN KEY (club_id)    REFERENCES clubs(id),
    FOREIGN KEY (fixture_id) REFERENCES fixtures(id)
);

-- ---------------------------------------------------------------------
-- 6. TEAM OPERATIONS: travel, nutrition, inventory  (Phase 2 / 3)
-- ---------------------------------------------------------------------
CREATE TABLE trips (
    id              INT AUTO_INCREMENT PRIMARY KEY,
    club_id         INT NOT NULL,
    fixture_id      INT NULL,
    destination     VARCHAR(80) NOT NULL,
    departure_date  DATE NOT NULL,
    return_date     DATE NOT NULL,
    requested_by    INT NOT NULL,
    approved_by     INT NULL,
    status          ENUM('PENDING','APPROVED','REJECTED','COMPLETED') DEFAULT 'PENDING',
    FOREIGN KEY (club_id)      REFERENCES clubs(id),
    FOREIGN KEY (fixture_id)   REFERENCES fixtures(id),
    FOREIGN KEY (requested_by) REFERENCES users(id),
    FOREIGN KEY (approved_by)  REFERENCES users(id),
    CHECK (approved_by IS NULL OR approved_by <> requested_by)
);

CREATE TABLE hotel_bookings (
    id          INT AUTO_INCREMENT PRIMARY KEY,
    trip_id     INT NOT NULL,
    hotel_name  VARCHAR(120) NOT NULL,
    nights      INT NOT NULL,
    rooms       INT NOT NULL,
    cost        DECIMAL(12,2) NOT NULL,
    receipt_no  VARCHAR(80),
    status      ENUM('REQUESTED','BOOKED','PAID','CANCELLED') DEFAULT 'REQUESTED',
    FOREIGN KEY (trip_id) REFERENCES trips(id)
);

CREATE TABLE transport_bookings (
    id          INT AUTO_INCREMENT PRIMARY KEY,
    trip_id     INT NOT NULL,
    type        ENUM('BUS','FLIGHT') NOT NULL,
    provider    VARCHAR(120) NOT NULL,
    cost        DECIMAL(12,2) NOT NULL,
    receipt_no  VARCHAR(80),
    status      ENUM('REQUESTED','BOOKED','PAID','CANCELLED') DEFAULT 'REQUESTED',
    FOREIGN KEY (trip_id) REFERENCES trips(id)
);

CREATE TABLE per_diems (
    id            INT AUTO_INCREMENT PRIMARY KEY,
    trip_id       INT NOT NULL,
    user_id       INT NOT NULL,                          -- player or staff member
    daily_amount  DECIMAL(10,2) NOT NULL,
    days          INT NOT NULL,
    status        ENUM('PAID','UNPAID') DEFAULT 'UNPAID',
    paid_date     DATE NULL,
    FOREIGN KEY (trip_id) REFERENCES trips(id),
    FOREIGN KEY (user_id) REFERENCES users(id),
    UNIQUE (trip_id, user_id)
);

CREATE TABLE meal_plans (
    id               INT AUTO_INCREMENT PRIMARY KEY,
    club_id          INT NOT NULL,
    week_start       DATE NOT NULL,
    day              ENUM('MON','TUE','WED','THU','FRI','SAT','SUN') NOT NULL,
    breakfast        VARCHAR(150),
    lunch            VARCHAR(150),
    dinner           VARCHAR(150),
    cost_per_player  DECIMAL(10,2) NOT NULL,
    FOREIGN KEY (club_id) REFERENCES clubs(id),
    UNIQUE (club_id, week_start, day)
);

CREATE TABLE inventory_items (
    id            INT AUTO_INCREMENT PRIMARY KEY,
    club_id       INT NOT NULL,
    item_name     VARCHAR(120) NOT NULL,
    category      ENUM('BALLS','KITS','BOOTS','MEDICAL','TRAINING') NOT NULL,
    quantity      INT NOT NULL DEFAULT 0,
    min_quantity  INT NOT NULL DEFAULT 0,
    FOREIGN KEY (club_id) REFERENCES clubs(id),
    CHECK (quantity >= 0)
);

CREATE TABLE stock_movements (
    id           INT AUTO_INCREMENT PRIMARY KEY,
    item_id      INT NOT NULL,
    type         ENUM('IN','ISSUED','RETURNED','LOST') NOT NULL,
    quantity     INT NOT NULL,
    issued_to    INT NULL,                               -- user who received the item
    recorded_by  INT NOT NULL,
    date         TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    note         VARCHAR(255),
    FOREIGN KEY (item_id)     REFERENCES inventory_items(id),
    FOREIGN KEY (issued_to)   REFERENCES users(id),
    FOREIGN KEY (recorded_by) REFERENCES users(id)
);

-- ---------------------------------------------------------------------
-- 7. TRANSFER MARKET AND AUCTION  (Phase 2)
-- ---------------------------------------------------------------------
CREATE TABLE agents (
    id          INT AUTO_INCREMENT PRIMARY KEY,
    full_name   VARCHAR(120) NOT NULL,
    licence_no  VARCHAR(40) NOT NULL UNIQUE,
    phone       VARCHAR(30),
    email       VARCHAR(120),
    status      ENUM('REGISTERED','SUSPENDED') DEFAULT 'REGISTERED'
);

CREATE TABLE transfer_listings (
    id               INT AUTO_INCREMENT PRIMARY KEY,
    player_id        INT NOT NULL,
    selling_club_id  INT NOT NULL,
    starting_price   DECIMAL(14,2) NOT NULL,
    start_time       DATETIME NOT NULL,
    end_time         DATETIME NOT NULL,
    status           ENUM('OPEN','CLOSED','CANCELLED') DEFAULT 'OPEN',
    FOREIGN KEY (player_id)       REFERENCES players(id),
    FOREIGN KEY (selling_club_id) REFERENCES clubs(id),
    CHECK (end_time > start_time)
);

CREATE TABLE bids (
    id               INT AUTO_INCREMENT PRIMARY KEY,
    listing_id       INT NOT NULL,
    bidding_club_id  INT NOT NULL,
    placed_by        INT NOT NULL,
    amount           DECIMAL(14,2) NOT NULL,
    bid_time         TIMESTAMP(3) DEFAULT CURRENT_TIMESTAMP(3),
    FOREIGN KEY (listing_id)      REFERENCES transfer_listings(id),
    FOREIGN KEY (bidding_club_id) REFERENCES clubs(id),
    FOREIGN KEY (placed_by)       REFERENCES users(id)
    -- "bid must be higher than current highest" is checked in Java (BidService) inside a transaction
);

CREATE TABLE transfers (
    id                 INT AUTO_INCREMENT PRIMARY KEY,
    player_id          INT NOT NULL,
    from_club_id       INT NULL,                         -- NULL = free agent
    to_club_id         INT NOT NULL,
    listing_id         INT NULL,                         -- if it came from an auction
    fee                DECIMAL(14,2) NOT NULL DEFAULT 0,
    agent_id           INT NULL,
    agent_commission   DECIMAL(12,2) DEFAULT 0,
    transfer_date      DATE NOT NULL,
    status             ENUM('PENDING','APPROVED','REJECTED') DEFAULT 'PENDING',
    approved_by        INT NULL,
    FOREIGN KEY (player_id)    REFERENCES players(id),
    FOREIGN KEY (from_club_id) REFERENCES clubs(id),
    FOREIGN KEY (to_club_id)   REFERENCES clubs(id),
    FOREIGN KEY (listing_id)   REFERENCES transfer_listings(id),
    FOREIGN KEY (agent_id)     REFERENCES agents(id),
    FOREIGN KEY (approved_by)  REFERENCES users(id)
);

-- ---------------------------------------------------------------------
-- 8. INDEXES for common searches
-- ---------------------------------------------------------------------
CREATE INDEX idx_players_club      ON players(club_id);
CREATE INDEX idx_contracts_player  ON contracts(player_id);
CREATE INDEX idx_contracts_end     ON contracts(end_date);
CREATE INDEX idx_wages_status      ON wage_payments(status);
CREATE INDEX idx_incomes_club_date ON incomes(club_id, date);
CREATE INDEX idx_expenses_club     ON expenses(club_id, status);
CREATE INDEX idx_audit_time        ON audit_log(timestamp);
CREATE INDEX idx_fixtures_season   ON fixtures(season, week);
CREATE INDEX idx_bids_listing      ON bids(listing_id, amount);

-- ---------------------------------------------------------------------
-- 9. VIEWS (ready-made reports for dashboards)
-- ---------------------------------------------------------------------

-- Club finance summary (director dashboard, government dashboard, transparency page)
CREATE VIEW v_club_finance AS
SELECT c.id AS club_id, c.name AS club_name,
       COALESCE((SELECT SUM(amount) FROM government_funding g WHERE g.club_id = c.id), 0) AS government_funding,
       COALESCE((SELECT SUM(amount) FROM incomes i WHERE i.club_id = c.id), 0)            AS total_income,
       COALESCE((SELECT SUM(amount) FROM expenses e WHERE e.club_id = c.id
                 AND e.status IN ('APPROVED','PAID')), 0)                                AS total_expenses,
       COALESCE((SELECT COUNT(*) FROM expenses e WHERE e.club_id = c.id
                 AND e.status = 'PENDING'), 0)                                           AS pending_approvals
FROM clubs c;

-- Unpaid wages per player (player dashboard, government alerts)
CREATE VIEW v_unpaid_wages AS
SELECT p.id AS player_id, CONCAT(p.first_name,' ',p.last_name) AS player_name,
       ct.club_id,
       SUM(w.amount_due - w.amount_paid) AS amount_owed,
       COUNT(*) AS months_unpaid
FROM wage_payments w
JOIN contracts ct ON ct.id = w.contract_id
JOIN players p    ON p.id = ct.player_id
WHERE w.amount_paid < w.amount_due
GROUP BY p.id, player_name, ct.club_id;

-- League table calculated from played fixtures
CREATE VIEW v_standings AS
SELECT club_id, season,
       COUNT(*) AS played,
       SUM(gf > ga) AS won, SUM(gf = ga) AS drawn, SUM(gf < ga) AS lost,
       SUM(gf) AS goals_for, SUM(ga) AS goals_against, SUM(gf) - SUM(ga) AS goal_difference,
       SUM(CASE WHEN gf > ga THEN 3 WHEN gf = ga THEN 1 ELSE 0 END) AS points
FROM (
    SELECT home_club_id AS club_id, season, home_score AS gf, away_score AS ga FROM fixtures WHERE status = 'PLAYED'
    UNION ALL
    SELECT away_club_id, season, away_score, home_score FROM fixtures WHERE status = 'PLAYED'
) r
GROUP BY club_id, season;

-- Highest bid per open auction
CREATE VIEW v_auction_status AS
SELECT l.id AS listing_id, l.player_id, l.selling_club_id, l.starting_price, l.end_time, l.status,
       COALESCE(MAX(b.amount), l.starting_price) AS current_price,
       COUNT(b.id) AS bid_count
FROM transfer_listings l
LEFT JOIN bids b ON b.listing_id = l.id
GROUP BY l.id;
