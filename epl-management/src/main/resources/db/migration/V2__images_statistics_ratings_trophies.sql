-- =====================================================================
--  Flyway V2: images statistics ratings trophies
--  Generated from migration_v2.sql (Stage 12B). Structure and reference data only: the demo data is in
--  db/demo/V9_1__demo_data.sql (dev and test profiles), the database user and grants in db/grants.sql.
--  NEVER edit an applied migration: add V10__... for the next change.
-- =====================================================================

-- =====================================================================
--  Ethiopian Premier League Management System
--  migration_v2.sql  (Stage 4.5) - images, player statistics, ratings, trophies
--
--  Runs on the EXISTING database from schema.sql. Nothing is dropped, no data is lost.
--  Running it a second time stops at the very first statement with an error
--  ("Duplicate check constraint name ..." / "Duplicate column name ...") and changes nothing,
--  because a MySQL ALTER TABLE is all-or-nothing. A double run is harmless.
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. New columns on existing tables
-- ---------------------------------------------------------------------
ALTER TABLE players
    ADD COLUMN photo_url            VARCHAR(255) NULL AFTER nationality,
    ADD COLUMN height_cm            INT          NULL AFTER photo_url,
    ADD COLUMN weight_kg            INT          NULL AFTER height_cm,
    ADD COLUMN preferred_foot       ENUM('LEFT','RIGHT','BOTH') NULL AFTER weight_kg,
    ADD COLUMN injury_description   VARCHAR(255) NULL AFTER status,
    ADD COLUMN expected_return_date DATE         NULL AFTER injury_description,
    ADD CONSTRAINT chk_players_height CHECK (height_cm IS NULL OR height_cm BETWEEN 120 AND 230),
    ADD CONSTRAINT chk_players_weight CHECK (weight_kg IS NULL OR weight_kg BETWEEN 40 AND 150);

ALTER TABLE stadiums
    ADD COLUMN photo_url VARCHAR(255) NULL AFTER revenue_share_percent;
-- clubs already has logo_url

-- ---------------------------------------------------------------------
-- 2. Player statistics per match
-- ---------------------------------------------------------------------
-- RATING FORMULA (same as et.epl.service.RatingCalculator):
--   start at 6.0
--   + 1.0 per goal          + 0.6 per assist         + 0.2 per shot on target
--   + 1.0 clean sheet       (only GK and DEF, only if they played 60+ minutes)
--   + 0.3 per save          (only GK)
--   - 0.5 per yellow card   - 2.0 red card           - 1.0 per own goal
--   + 0.3 if the team won   - 0.3 if the team lost
--   less than 20 minutes played -> no rating (NULL)
--   the result is limited to 1.0 .. 10.0 and rounded to one decimal
-- calculated_rating is set by the system and never changed.
-- adjusted_rating may be set later by the league (with a reason); reports use
-- COALESCE(adjusted_rating, calculated_rating).
CREATE TABLE player_match_stats (
    id                 INT AUTO_INCREMENT PRIMARY KEY,
    fixture_id         INT NOT NULL,
    player_id          INT NOT NULL,
    club_id            INT NOT NULL,                     -- the club he played for in this match
    started            BOOLEAN NOT NULL DEFAULT FALSE,
    minutes_played     INT NOT NULL DEFAULT 0,
    goals              INT NOT NULL DEFAULT 0,
    assists            INT NOT NULL DEFAULT 0,
    shots_on_target    INT NOT NULL DEFAULT 0,
    saves              INT NOT NULL DEFAULT 0,
    own_goals          INT NOT NULL DEFAULT 0,
    yellow_cards       INT NOT NULL DEFAULT 0,
    red_card           BOOLEAN NOT NULL DEFAULT FALSE,
    clean_sheet        BOOLEAN NOT NULL DEFAULT FALSE,
    calculated_rating  DECIMAL(3,1) NULL,                -- NULL when he played less than 20 minutes
    adjusted_rating    DECIMAL(3,1) NULL,
    adjustment_reason  VARCHAR(255) NULL,
    entered_by         INT NOT NULL,
    entered_at         TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (fixture_id) REFERENCES fixtures(id),
    FOREIGN KEY (player_id)  REFERENCES players(id),
    FOREIGN KEY (club_id)    REFERENCES clubs(id),
    FOREIGN KEY (entered_by) REFERENCES users(id),
    UNIQUE (fixture_id, player_id),
    CHECK (minutes_played BETWEEN 0 AND 120),
    CHECK (yellow_cards BETWEEN 0 AND 2),
    CHECK (goals >= 0 AND assists >= 0 AND shots_on_target >= 0 AND saves >= 0 AND own_goals >= 0),
    CHECK (calculated_rating IS NULL OR calculated_rating BETWEEN 1.0 AND 10.0),
    CHECK (adjusted_rating IS NULL OR adjusted_rating BETWEEN 1.0 AND 10.0),
    CHECK (adjusted_rating IS NULL OR adjustment_reason IS NOT NULL)      -- every adjustment needs a reason
);

-- Every goal of a match. club_id = the club the goal COUNTS FOR
-- (for an OWN_GOAL that is the opponent of the scorer's club).
CREATE TABLE match_goals (
    id                INT AUTO_INCREMENT PRIMARY KEY,
    fixture_id        INT NOT NULL,
    scorer_id         INT NOT NULL,
    assist_player_id  INT NULL,
    club_id           INT NOT NULL,
    minute            INT NOT NULL,
    type              ENUM('NORMAL','PENALTY','OWN_GOAL','FREE_KICK','HEADER') NOT NULL DEFAULT 'NORMAL',
    FOREIGN KEY (fixture_id)       REFERENCES fixtures(id),
    FOREIGN KEY (scorer_id)        REFERENCES players(id),
    FOREIGN KEY (assist_player_id) REFERENCES players(id),
    FOREIGN KEY (club_id)          REFERENCES clubs(id),
    CHECK (minute BETWEEN 1 AND 130),
    CHECK (assist_player_id IS NULL OR assist_player_id <> scorer_id)
);

-- ---------------------------------------------------------------------
-- 3. Trophies and awards
-- ---------------------------------------------------------------------
CREATE TABLE trophies (
    id           INT AUTO_INCREMENT PRIMARY KEY,
    name         VARCHAR(120) NOT NULL UNIQUE,
    type         ENUM('LEAGUE','CUP','SUPER_CUP','OTHER') NOT NULL,
    description  VARCHAR(255)
);

CREATE TABLE club_trophies (
    id         INT AUTO_INCREMENT PRIMARY KEY,
    club_id    INT NOT NULL,
    trophy_id  INT NOT NULL,
    season     VARCHAR(9) NOT NULL,                      -- e.g. 2024/25
    FOREIGN KEY (club_id)   REFERENCES clubs(id),
    FOREIGN KEY (trophy_id) REFERENCES trophies(id),
    UNIQUE (trophy_id, season)                           -- one winner per trophy per season
);

CREATE TABLE player_awards (
    id         INT AUTO_INCREMENT PRIMARY KEY,
    player_id  INT NOT NULL,
    award      ENUM('TOP_SCORER','PLAYER_OF_THE_SEASON','PLAYER_OF_THE_MONTH','BEST_GOALKEEPER',
                    'YOUNG_PLAYER','TEAM_OF_THE_SEASON') NOT NULL,
    season     VARCHAR(9) NOT NULL,
    month      TINYINT NULL,                             -- 1-12, only for PLAYER_OF_THE_MONTH
    club_id    INT NOT NULL,                             -- his club at the time of the award
    given_by   INT NOT NULL,
    FOREIGN KEY (player_id) REFERENCES players(id),
    FOREIGN KEY (club_id)   REFERENCES clubs(id),
    FOREIGN KEY (given_by)  REFERENCES users(id),
    CHECK (month IS NULL OR month BETWEEN 1 AND 12),
    CHECK ((award = 'PLAYER_OF_THE_MONTH') = (month IS NOT NULL))
);

-- Career history: one row per spell at a club. to_date NULL = still there.
-- The application adds/closes rows when a contract starts or ends and when a transfer is approved.
CREATE TABLE player_club_history (
    id         INT AUTO_INCREMENT PRIMARY KEY,
    player_id  INT NOT NULL,
    club_id    INT NOT NULL,
    from_date  DATE NOT NULL,
    to_date    DATE NULL,
    FOREIGN KEY (player_id) REFERENCES players(id),
    FOREIGN KEY (club_id)   REFERENCES clubs(id),
    CHECK (to_date IS NULL OR to_date >= from_date)
);

CREATE INDEX idx_pms_player       ON player_match_stats(player_id);
CREATE INDEX idx_pms_fixture      ON player_match_stats(fixture_id);
CREATE INDEX idx_goals_fixture    ON match_goals(fixture_id);
CREATE INDEX idx_goals_scorer     ON match_goals(scorer_id);
CREATE INDEX idx_awards_player    ON player_awards(player_id);
CREATE INDEX idx_history_player   ON player_club_history(player_id);

-- ---------------------------------------------------------------------
-- 4. Views
--    SUM() and AVG() return DECIMAL in MySQL, so the counts are CAST to whole numbers here.
--    Each view has a text "id" column so the Java code can read it as a read-only entity.
-- ---------------------------------------------------------------------

-- One row per player, club and season
CREATE VIEW v_player_season_stats AS
SELECT CONCAT(s.player_id, '-', s.club_id, '-', f.season)          AS id,
       s.player_id,
       CONCAT(p.first_name, ' ', p.last_name)                       AS player_name,
       s.club_id,
       c.name                                                       AS club_name,
       f.season,
       CAST(SUM(s.minutes_played > 0) AS SIGNED)                    AS appearances,
       CAST(SUM(s.started) AS SIGNED)                               AS starts,
       CAST(SUM(s.minutes_played) AS SIGNED)                        AS minutes,
       CAST(SUM(s.goals) AS SIGNED)                                 AS goals,
       CAST(SUM(s.assists) AS SIGNED)                               AS assists,
       CAST(SUM(s.yellow_cards) AS SIGNED)                          AS yellow_cards,
       CAST(SUM(s.red_card) AS SIGNED)                              AS red_cards,
       CAST(SUM(s.clean_sheet) AS SIGNED)                           AS clean_sheets,
       CAST(AVG(COALESCE(s.adjusted_rating, s.calculated_rating)) AS DECIMAL(4,2)) AS average_rating
FROM player_match_stats s
JOIN fixtures f ON f.id = s.fixture_id
JOIN players  p ON p.id = s.player_id
JOIN clubs    c ON c.id = s.club_id
GROUP BY s.player_id, player_name, s.club_id, club_name, f.season;

-- One row per player, all seasons and clubs together
CREATE VIEW v_player_career_stats AS
SELECT s.player_id                                                  AS id,
       CONCAT(p.first_name, ' ', p.last_name)                       AS player_name,
       CAST(COUNT(DISTINCT f.season) AS SIGNED)                     AS seasons,
       CAST(COUNT(DISTINCT s.club_id) AS SIGNED)                    AS clubs,
       CAST(SUM(s.minutes_played > 0) AS SIGNED)                    AS appearances,
       CAST(SUM(s.started) AS SIGNED)                               AS starts,
       CAST(SUM(s.minutes_played) AS SIGNED)                        AS minutes,
       CAST(SUM(s.goals) AS SIGNED)                                 AS goals,
       CAST(SUM(s.assists) AS SIGNED)                               AS assists,
       CAST(SUM(s.yellow_cards) AS SIGNED)                          AS yellow_cards,
       CAST(SUM(s.red_card) AS SIGNED)                              AS red_cards,
       CAST(SUM(s.clean_sheet) AS SIGNED)                           AS clean_sheets,
       CAST(AVG(COALESCE(s.adjusted_rating, s.calculated_rating)) AS DECIMAL(4,2)) AS average_rating
FROM player_match_stats s
JOIN fixtures f ON f.id = s.fixture_id
JOIN players  p ON p.id = s.player_id
GROUP BY s.player_id, player_name;

-- Form: average rating of the player's last 10 RATED matches (newest first)
CREATE VIEW v_player_form AS
SELECT r.player_id                                                  AS id,
       CAST(COUNT(*) AS SIGNED)                                     AS matches,
       CAST(AVG(r.rating) AS DECIMAL(4,2))                          AS form_rating,
       MAX(r.match_date)                                            AS last_match_date
FROM (
    SELECT s.player_id,
           COALESCE(s.adjusted_rating, s.calculated_rating)         AS rating,
           f.match_date,
           ROW_NUMBER() OVER (PARTITION BY s.player_id ORDER BY f.match_date DESC, f.id DESC) AS rn
    FROM player_match_stats s
    JOIN fixtures f ON f.id = s.fixture_id
    WHERE COALESCE(s.adjusted_rating, s.calculated_rating) IS NOT NULL
) r
WHERE r.rn <= 10
GROUP BY r.player_id;

-- Top scorers per season. "position" is the rank (1 = top scorer); query with ORDER BY position.
CREATE VIEW v_top_scorers AS
SELECT CONCAT(t.player_id, '-', t.club_id, '-', t.season)          AS id,
       t.season, t.player_id, t.player_name, t.club_id, t.club_name, t.goals, t.assists, t.appearances,
       CAST(RANK() OVER (PARTITION BY t.season ORDER BY t.goals DESC, t.assists DESC) AS SIGNED) AS position
FROM (
    SELECT f.season,
           s.player_id,
           CONCAT(p.first_name, ' ', p.last_name)                   AS player_name,
           s.club_id,
           c.name                                                   AS club_name,
           CAST(SUM(s.goals) AS SIGNED)                             AS goals,
           CAST(SUM(s.assists) AS SIGNED)                           AS assists,
           CAST(SUM(s.minutes_played > 0) AS SIGNED)                AS appearances
    FROM player_match_stats s
    JOIN fixtures f ON f.id = s.fixture_id
    JOIN players  p ON p.id = s.player_id
    JOIN clubs    c ON c.id = s.club_id
    GROUP BY f.season, s.player_id, player_name, s.club_id, club_name
    HAVING SUM(s.goals) > 0
) t;

-- ---------------------------------------------------------------------
-- 5. Permissions for the application user
--    SELECT and INSERT on every table and view already come from
--    "GRANT SELECT, INSERT ON epl_management.*" in schema.sql.
-- ---------------------------------------------------------------------
-- stats: only the two adjustment columns may be changed (column-level privilege)

-- corrections are done by deleting the wrong row and inserting a new one

-- career history: to_date is filled in when a spell at a club ends

-- trophies: insert only (SELECT, INSERT from above). audit_log stays insert-only.

-- ---------------------------------------------------------------------
-- 6. Sample data (fits the sample fixtures, players and users of schema.sql)
--    Users: 1 = admin.  Players: 1 Abel (FWD), 2 Dawit (MID), 3 Henok (GK), 4 Yared (DEF) - club 1,
--    5 Surafel (MID) - club 2, 6 Biniam (DEF) - club 3.
--    Fixtures: 1 = club 1 2-1 club 2,  2 = club 3 0-0 club 4,  3 = club 4 1-3 club 1.
--    Trophy history is EXAMPLE data - replace it with the real history.
-- ---------------------------------------------------------------------
INSERT INTO trophies (name, type, description) VALUES
('Ethiopian Premier League', 'LEAGUE',    'League champion of the season'),
('Ethiopian Cup',            'CUP',       'National knockout cup'),
('Ethiopian Super Cup',      'SUPER_CUP', 'League champion against cup winner');
