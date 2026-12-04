-- =====================================================================
--  Ethiopian Premier League Management System
--  MySQL 8 database schema  (Stage 1)
--  Run:  mysql -u root -p < schema.sql
--  Demo login for every user below: password = 1234 (BCrypt hashed)
-- =====================================================================

DROP DATABASE IF EXISTS epl_management;
CREATE DATABASE epl_management CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE epl_management;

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

-- =====================================================================
-- 10. SAMPLE DATA  (small; enough to log in and test every role)
--     Club names are examples - check them against the current season.
-- =====================================================================
INSERT INTO stadiums (name, city, owner_name, capacity, rental_fee, revenue_share_percent) VALUES
('Addis Ababa Stadium', 'Addis Ababa', 'Addis Ababa City Administration', 35000, 50000, 15),
('Bahir Dar Stadium',   'Bahir Dar',   'Amhara Regional Government',      60000, 40000, 10),
('Hawassa Stadium',     'Hawassa',     'Sidama Regional Government',      30000, 30000, 10),
('Fasiledes Stadium',   'Gondar',      'Gondar City Administration',      20000, 25000, 10);

INSERT INTO clubs (name, city, stadium_id, president, founded_year, licence_status) VALUES
('Saint George',      'Addis Ababa', 1, 'Club President A', 1935, 'LICENSED'),
('Ethiopian Coffee',  'Addis Ababa', 1, 'Club President B', 1976, 'LICENSED'),
('Bahir Dar Kenema',  'Bahir Dar',   2, 'Club President C', 1998, 'PENDING'),
('Fasil Kenema',      'Gondar',      4, 'Club President D', 1968, 'LICENSED'),
('Hawassa City',      'Hawassa',     3, 'Club President E', 1977, 'PENDING');

INSERT INTO players (first_name, last_name, date_of_birth, national_id, position, shirt_number, club_id, status) VALUES
('Abel',     'Tesfaye',  '1999-03-14', 'ETH-0001', 'FWD', 9,  1, 'ACTIVE'),
('Dawit',    'Bekele',   '2001-07-02', 'ETH-0002', 'MID', 8,  1, 'ACTIVE'),
('Henok',    'Girma',    '1997-11-20', 'ETH-0003', 'GK',  1,  1, 'INJURED'),
('Yared',    'Alemu',    '2000-01-09', 'ETH-0004', 'DEF', 4,  1, 'ACTIVE'),
('Surafel',  'Haile',    '2002-05-30', 'ETH-0005', 'MID', 10, 2, 'ACTIVE'),
('Biniam',   'Tadesse',  '1998-09-12', 'ETH-0006', 'DEF', 5,  3, 'ACTIVE'),
('Natnael',  'Worku',    '2004-02-18', 'ETH-0007', 'FWD', 11, 1, 'PENDING');

-- password for all demo users: 1234
INSERT INTO users (username, password_hash, full_name, role, club_id, player_id) VALUES
('admin',     '$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6', 'League Administrator', 'ADMIN',      NULL, NULL),
('gov',       '$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6', 'Ministry Auditor',     'GOVERNMENT', NULL, NULL),
('director1', '$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6', 'Club Director',        'DIRECTOR',   1,    NULL),
('manager2',   '$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6', 'Assistant Team Manager','MANAGER',    1,    NULL),
('manager1',  '$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6', 'Team Manager',         'MANAGER',    1,    NULL),
('player1',   '$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6', 'Abel Tesfaye',         'PLAYER',     1,    1);

UPDATE players SET approved_by = 1 WHERE status <> 'PENDING';

INSERT INTO contracts (player_id, club_id, start_date, end_date, monthly_wage, signing_bonus, release_clause) VALUES
(1, 1, '2025-07-01', '2027-06-30', 120000, 200000, 5000000),
(2, 1, '2024-07-01', '2027-02-28',  90000, 100000, 3000000),
(3, 1, '2023-07-01', '2026-12-31',  80000,      0, 1500000),
(4, 1, '2025-07-01', '2028-06-30',  70000,  50000, 2000000),
(5, 2, '2025-07-01', '2027-06-30', 110000, 150000, 4000000),
(6, 3, '2024-07-01', '2026-06-30',  60000,      0, 1000000);

INSERT INTO wage_payments (contract_id, month, amount_due, amount_paid, payment_date, payment_method, payment_reference, status) VALUES
(1, '2026-08-01', 120000, 120000, '2026-08-30', 'BANK',     'CBE-88231', 'PAID'),
(1, '2026-09-01', 120000, 120000, '2026-10-12', 'BANK',     'CBE-89102', 'LATE'),
(1, '2026-10-01', 120000,  60000, '2026-11-05', 'TELEBIRR', 'TB-55120',  'PARTIAL'),
(1, '2026-11-01', 120000,      0, NULL,          NULL,       NULL,        'UNPAID'),
(2, '2026-10-01',  90000,  90000, '2026-10-30', 'BANK',     'CBE-89990', 'PAID'),
(2, '2026-11-01',  90000,      0, NULL,          NULL,       NULL,        'UNPAID');

INSERT INTO government_funding (club_id, amount, date, budget_year, purpose, recorded_by) VALUES
(1, 25000000, '2026-07-15', '2026/27', 'Annual club budget', 2),
(2, 22000000, '2026-07-15', '2026/27', 'Annual club budget', 2),
(3, 30000000, '2026-07-20', '2026/27', 'Annual club budget', 2);

INSERT INTO incomes (club_id, source, amount, date, reference, description, recorded_by) VALUES
(1, 'GOVERNMENT', 25000000, '2026-07-15', 'GOV-2026-01', 'Annual government budget',   4),
(1, 'TICKETS',      450000, '2026-10-05', 'TKT-W1',      'Home match week 1 tickets',  4),
(1, 'SPONSOR',     2000000, '2026-09-01', 'SP-0091',     'Shirt sponsor first payment', 4),
(1, 'TV',           800000, '2026-10-30', 'TV-Q1',       'League TV share Q1',         4);

INSERT INTO expenses (club_id, category, description, amount, payment_method, receipt_no, requested_by, approved_by, status, decision_date) VALUES
(1, 'HOTEL',     'Hotel for away match in Bahir Dar', 180000, 'BANK',     'R-1001', 4, 3,    'PAID',     '2026-10-10 10:00:00'),
(1, 'TRANSPORT', 'Bus hire to Gondar',                 95000, 'TELEBIRR', 'R-1002', 5, 3,    'APPROVED', '2026-11-02 09:30:00'),
(1, 'EQUIPMENT', 'Training balls x40',                 60000, 'BANK',     NULL,     4, NULL, 'PENDING',  NULL),
(1, 'OTHER',     'Consultancy fee',                   500000, 'CASH',     NULL,     5, 3,    'REJECTED', '2026-11-15 14:00:00');

INSERT INTO budgets (club_id, season, category, planned_amount) VALUES
(1, '2026/27', 'WAGES',     14000000),
(1, '2026/27', 'TRAVEL',     2000000),
(1, '2026/27', 'HOTEL',      1500000),
(1, '2026/27', 'EQUIPMENT',   800000);

INSERT INTO sponsorship_contracts (club_id, sponsor_name, type, value, start_date, end_date, payment_schedule) VALUES
(1,    'Example Bank',           'SHIRT',        8000000, '2026-07-01', '2028-06-30', 'QUARTERLY'),
(NULL, 'Example Broadcaster',    'TV',          60000000, '2026-07-01', '2029-06-30', 'QUARTERLY'),
(1,    'Example Sportswear Co.', 'KIT_SUPPLIER', 1500000, '2026-07-01', '2027-06-30', 'ONCE');

INSERT INTO commercial_payments (contract_id, amount, due_date, received_date, reference) VALUES
(1, 2000000, '2026-09-01', '2026-09-01', 'SP-0091'),
(1, 2000000, '2026-12-01', NULL,          NULL);

INSERT INTO fixtures (season, week, home_club_id, away_club_id, stadium_id, match_date, home_score, away_score, status) VALUES
('2026/27', 1, 1, 2, 1, '2026-10-05 16:00:00', 2, 1, 'PLAYED'),
('2026/27', 1, 3, 4, 2, '2026-10-05 16:00:00', 0, 0, 'PLAYED'),
('2026/27', 2, 4, 1, 4, '2026-11-08 16:00:00', 1, 3, 'PLAYED'),
('2026/27', 2, 2, 5, 1, '2026-11-08 19:00:00', NULL, NULL, 'SCHEDULED');

INSERT INTO agents (full_name, licence_no, phone) VALUES
('Example Agent One', 'ETFF-AG-001', '+251900000001');

INSERT INTO transfer_listings (player_id, selling_club_id, starting_price, start_time, end_time) VALUES
(6, 3, 800000, '2026-12-01 09:00:00', '2026-12-10 18:00:00');

INSERT INTO bids (listing_id, bidding_club_id, placed_by, amount) VALUES
(1, 1, 3, 850000);

INSERT INTO audit_log (user_id, action, table_name, record_id, old_value, new_value) VALUES
(3, 'APPROVE', 'expenses', 1, '{"status":"PENDING"}', '{"status":"APPROVED"}'),
(3, 'REJECT',  'expenses', 4, '{"status":"PENDING"}', '{"status":"REJECTED"}');

-- =====================================================================
-- 11. APPLICATION DATABASE USER
--     The Java app connects as epl_app, NOT root.
--     It cannot UPDATE or DELETE the audit log.
-- =====================================================================
DROP USER IF EXISTS 'epl_app'@'localhost';
CREATE USER 'epl_app'@'localhost' IDENTIFIED BY 'ChangeThisPassword!2026';
GRANT SELECT, INSERT ON epl_management.* TO 'epl_app'@'localhost';
GRANT UPDATE, DELETE ON epl_management.stadiums              TO 'epl_app'@'localhost';
GRANT UPDATE, DELETE ON epl_management.clubs                 TO 'epl_app'@'localhost';
GRANT UPDATE, DELETE ON epl_management.players               TO 'epl_app'@'localhost';
GRANT UPDATE, DELETE ON epl_management.users                 TO 'epl_app'@'localhost';
GRANT UPDATE         ON epl_management.contracts             TO 'epl_app'@'localhost';
GRANT UPDATE         ON epl_management.wage_payments         TO 'epl_app'@'localhost';
GRANT UPDATE         ON epl_management.complaints            TO 'epl_app'@'localhost';
GRANT UPDATE         ON epl_management.expenses              TO 'epl_app'@'localhost';
GRANT UPDATE, DELETE ON epl_management.budgets               TO 'epl_app'@'localhost';
GRANT UPDATE, DELETE ON epl_management.sponsorship_contracts TO 'epl_app'@'localhost';
GRANT UPDATE         ON epl_management.commercial_payments   TO 'epl_app'@'localhost';
GRANT UPDATE, DELETE ON epl_management.ad_spaces             TO 'epl_app'@'localhost';
GRANT UPDATE, DELETE ON epl_management.fixtures              TO 'epl_app'@'localhost';
GRANT UPDATE, DELETE ON epl_management.discipline_records    TO 'epl_app'@'localhost';
GRANT UPDATE, DELETE ON epl_management.stadium_bookings      TO 'epl_app'@'localhost';
GRANT UPDATE         ON epl_management.trips                 TO 'epl_app'@'localhost';
GRANT UPDATE         ON epl_management.hotel_bookings        TO 'epl_app'@'localhost';
GRANT UPDATE         ON epl_management.transport_bookings    TO 'epl_app'@'localhost';
GRANT UPDATE         ON epl_management.per_diems             TO 'epl_app'@'localhost';
GRANT UPDATE, DELETE ON epl_management.meal_plans            TO 'epl_app'@'localhost';
GRANT UPDATE         ON epl_management.inventory_items       TO 'epl_app'@'localhost';
GRANT UPDATE, DELETE ON epl_management.agents                TO 'epl_app'@'localhost';
GRANT UPDATE         ON epl_management.transfer_listings     TO 'epl_app'@'localhost';
GRANT UPDATE         ON epl_management.transfers             TO 'epl_app'@'localhost';
-- No UPDATE/DELETE on: audit_log, incomes, government_funding, bids, stock_movements
-- (money records and history can only be added, never changed - mistakes are fixed with a new correcting entry)
FLUSH PRIVILEGES;
