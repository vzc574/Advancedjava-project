-- =====================================================================
--  DEMO DATA (dev and test profiles only, never in production)
--  Flyway location classpath:db/demo, applied after V9 when spring.flyway.locations includes it.
--  Logins: admin, gov, director1..3, manager1, manager2, player1, player5 - password 1234.
--  Generated from schema.sql and migration_v2..v9.sql in their original order.
-- =====================================================================

-- ---- from schema.sql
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

INSERT INTO users (id, username, password_hash, full_name, role, club_id, player_id) VALUES
(1, 'admin',     '$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6', 'League Administrator', 'ADMIN',      NULL, NULL),
(2, 'gov',       '$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6', 'Ministry Auditor',     'GOVERNMENT', NULL, NULL),
(3, 'director1', '$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6', 'Club Director',        'DIRECTOR',   1,    NULL),
(4, 'manager2',   '$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6', 'Assistant Team Manager','MANAGER',    1,    NULL),
(5, 'manager1',  '$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6', 'Team Manager',         'MANAGER',    1,    NULL),
(6, 'player1',   '$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6', 'Abel Tesfaye',         'PLAYER',     1,    1);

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

-- ---- from migration_v2.sql
INSERT INTO club_trophies (club_id, trophy_id, season) VALUES
(1, 1, '2023/24'),
(1, 3, '2024/25'),
(4, 1, '2024/25'),
(5, 2, '2024/25'),
(2, 2, '2023/24');

INSERT INTO player_match_stats (fixture_id, player_id, club_id, started, minutes_played, goals, assists,
                                shots_on_target, saves, own_goals, yellow_cards, red_card, clean_sheet,
                                calculated_rating, entered_by) VALUES
-- fixture 1: club 1 won 2-1 against club 2
(1, 1, 1, TRUE, 90, 2, 0, 4, 0, 0, 0, FALSE, FALSE, 9.1, 1),   -- 6 +2.0 +0.8 +0.3
(1, 2, 1, TRUE, 90, 0, 2, 1, 0, 0, 1, FALSE, FALSE, 7.2, 1),   -- 6 +1.2 +0.2 -0.5 +0.3
(1, 3, 1, TRUE, 90, 0, 0, 0, 3, 0, 0, FALSE, FALSE, 7.2, 1),   -- 6 +0.9 +0.3
(1, 4, 1, TRUE, 90, 0, 0, 0, 0, 0, 0, FALSE, FALSE, 6.3, 1),   -- 6 +0.3
(1, 5, 2, TRUE, 90, 1, 0, 2, 0, 0, 0, FALSE, FALSE, 7.1, 1),   -- 6 +1.0 +0.4 -0.3
-- fixture 2: club 3 0-0 club 4
(2, 6, 3, TRUE, 90, 0, 0, 0, 0, 0, 1, FALSE, TRUE,  6.5, 1),   -- 6 +1.0 (clean sheet, DEF) -0.5
-- fixture 3: club 1 won 3-1 at club 4 (club 4's goal was an own goal by Yared)
(3, 1, 1, TRUE, 90, 2, 1, 4, 0, 0, 0, FALSE, FALSE, 9.7, 1),   -- 6 +2.0 +0.6 +0.8 +0.3
(3, 2, 1, TRUE, 90, 1, 0, 2, 0, 0, 0, FALSE, FALSE, 7.7, 1),   -- 6 +1.0 +0.4 +0.3
(3, 3, 1, TRUE, 90, 0, 0, 0, 2, 0, 0, FALSE, FALSE, 6.9, 1),   -- 6 +0.6 +0.3
(3, 4, 1, TRUE, 90, 0, 0, 0, 0, 1, 0, FALSE, FALSE, 5.3, 1);

INSERT INTO match_goals (fixture_id, scorer_id, assist_player_id, club_id, minute, type) VALUES
(1, 1, 2,    1, 23, 'NORMAL'),
(1, 5, NULL, 2, 51, 'PENALTY'),
(1, 1, 2,    1, 78, 'HEADER'),
(3, 2, 1,    1, 12, 'NORMAL'),
(3, 4, NULL, 4, 40, 'OWN_GOAL'),
(3, 1, NULL, 1, 67, 'PENALTY'),
(3, 1, NULL, 1, 85, 'FREE_KICK');

INSERT INTO player_awards (player_id, award, season, month, club_id, given_by) VALUES
(1, 'TOP_SCORER',          '2025/26', NULL, 1, 1),
(1, 'PLAYER_OF_THE_MONTH', '2026/27', 10,   1, 1);

INSERT INTO player_club_history (player_id, club_id, from_date, to_date)
SELECT player_id, club_id, start_date, CASE WHEN status = 'ACTIVE' THEN NULL ELSE end_date END
FROM contracts;

-- ---- from migration_v4.sql
INSERT INTO news (title, summary, body, club_id, status, published_at, author_id) VALUES
('Season 2026/27 is under way',
 'Sixteen clubs, thirty match weeks and a new transparency portal: the new Ethiopian Premier League season has started.',
 'The 2026/27 season kicked off in October.\nEvery club now publishes its income and spending totals on the transparency page.\n\nFixtures and the league table are updated after every match week.',
 NULL, 'PUBLISHED', '2026-10-01 09:00:00', 1),
('Saint George top the table after week 2',
 'Two wins out of two: Saint George lead the league after a 3-1 away win in Gondar.',
 'Abel Tesfaye scored twice in Gondar and leads the scoring chart with four goals.\nDawit Bekele added a goal and two assists in the first two weeks.',
 1, 'PUBLISHED', '2026-11-09 18:30:00', 1),
('Clubs must pay wages by the end of each month',
 'From this season the league checks every month that players are paid on time. Players can report unpaid wages directly.',
 'Wages that are not paid by the last day of the month are marked as late.\nPlayers who are not paid for two months or more can send a complaint to the league from their own account.',
 NULL, 'PUBLISHED', '2026-11-20 10:00:00', 1);

INSERT INTO fixtures (season, week, home_club_id, away_club_id, stadium_id, match_date, status) VALUES
('2026/27', 3, 2, 1, 1, '2026-12-13 16:00:00', 'SCHEDULED'),
('2026/27', 3, 5, 3, 3, '2026-12-13 19:00:00', 'SCHEDULED'),
('2026/27', 4, 1, 3, 1, '2026-12-20 16:00:00', 'SCHEDULED'),
('2026/27', 4, 4, 2, 4, '2026-12-20 19:00:00', 'SCHEDULED');

-- ---- from migration_v6.sql
INSERT INTO inventory_items (club_id, item_name, category, quantity, min_quantity) VALUES
(1, 'Match balls (size 5)',     'BALLS',    18, 20),
(1, 'Home shirts',              'KITS',     40, 25),
(1, 'Training bibs',            'TRAINING', 30, 15),
(1, 'First aid kit',            'MEDICAL',   2,  4),
(1, 'Football boots (size 42)', 'BOOTS',     6,  2);

-- ---- from migration_v7.sql
INSERT INTO users (id, username, password_hash, full_name, role, club_id, player_id)
SELECT 7, 'director2', password_hash, 'Coffee Director', 'DIRECTOR', 2, NULL FROM users WHERE username = 'director1';

INSERT INTO users (id, username, password_hash, full_name, role, club_id, player_id)
SELECT 8, 'director3', password_hash, 'Kenema Director', 'DIRECTOR', 3, NULL FROM users WHERE username = 'director1';

INSERT INTO users (id, username, password_hash, full_name, role, club_id, player_id)
SELECT 9, 'player5', password_hash, 'Surafel Haile', 'PLAYER', 2, 5 FROM users WHERE username = 'director1';

INSERT INTO incomes (club_id, source, amount, date, reference, description, recorded_by)
SELECT g.club_id, 'GOVERNMENT', g.amount, g.date, CONCAT('GOV-', g.budget_year), g.purpose, g.recorded_by
FROM government_funding g
WHERE g.club_id IN (2, 3)
  AND NOT EXISTS (SELECT 1 FROM incomes i WHERE i.club_id = g.club_id AND i.source = 'GOVERNMENT');

INSERT INTO transfer_windows (season, name, start_date, end_date, created_by) VALUES
('2026/27', 'Summer window', '2026-07-01', '2026-09-30', 1),
('2026/27', 'Winter window', '2026-11-15', '2027-01-31', 1);

-- ---- from migration_v8.sql
INSERT INTO players (first_name, last_name, date_of_birth, national_id, nationality, position, shirt_number, club_id,
                     status, preferred_foot, approved_by)
WITH RECURSIVE n AS (SELECT 1 AS k UNION ALL SELECT k + 1 FROM n WHERE k < 74),
squad AS (
    SELECT k,
           CASE WHEN k <= 17 THEN 1 WHEN k <= 32 THEN 2 WHEN k <= 46 THEN 3 WHEN k <= 60 THEN 4 ELSE 5 END AS club_id,
           CASE WHEN k <= 17 THEN k WHEN k <= 32 THEN k - 17 WHEN k <= 46 THEN k - 32 WHEN k <= 60 THEN k - 46 ELSE k - 60 END AS idx
    FROM n)
SELECT ELT(1 + (k * 7) % 20, 'Abebe', 'Bereket', 'Chala', 'Dagim', 'Elias', 'Fitsum', 'Getaneh', 'Habtamu', 'Israel',
           'Kaleab', 'Lidetu', 'Mesfin', 'Nahom', 'Robel', 'Samuel', 'Tewodros', 'Yonas', 'Zerihun', 'Amanuel', 'Kidus'),
       ELT(1 + (k * 11) % 20, 'Assefa', 'Bekele', 'Desta', 'Fikre', 'Gebre', 'Hailu', 'Kebede', 'Lemma', 'Mengistu',
           'Negash', 'Shiferaw', 'Tadesse', 'Wolde', 'Yohannes', 'Zewdu', 'Ayele', 'Birhanu', 'Demissie', 'Gizaw', 'Mulugeta'),
       DATE_ADD('1994-01-15', INTERVAL k * 53 DAY),
       CONCAT('S11-', LPAD(k, 4, '0')),
       'Ethiopian',
       ELT(1 + (idx - 1) % 14, 'GK', 'DEF', 'DEF', 'DEF', 'DEF', 'MID', 'MID', 'MID', 'MID', 'FWD', 'FWD', 'GK', 'DEF', 'MID'),
       11 + idx,
       club_id,
       'ACTIVE',
       ELT(1 + k % 3, 'RIGHT', 'LEFT', 'BOTH'),
       1
FROM squad;

INSERT INTO contracts (player_id, club_id, start_date, end_date, monthly_wage, signing_bonus, status)
SELECT p.id, p.club_id, '2026-07-01', '2028-06-30', 25000 + (p.id % 5) * 5000, 0, 'ACTIVE'
FROM players p
WHERE p.national_id LIKE 'S11-%';

INSERT INTO player_club_history (player_id, club_id, from_date)
SELECT p.id, p.club_id, '2026-07-01' FROM players p WHERE p.national_id LIKE 'S11-%';

-- ---- from migration_v9.sql
UPDATE clubs SET primary_color = '#C8102E', secondary_color = '#FFD100' WHERE id = 1;

UPDATE clubs SET primary_color = '#6F4E37', secondary_color = '#F2E6D8' WHERE id = 2;

UPDATE clubs SET primary_color = '#0057B8', secondary_color = '#FFFFFF' WHERE id = 3;

UPDATE clubs SET primary_color = '#00843D', secondary_color = '#FFD100' WHERE id = 4;

UPDATE clubs SET primary_color = '#1D428A', secondary_color = '#E4002B' WHERE id = 5;
