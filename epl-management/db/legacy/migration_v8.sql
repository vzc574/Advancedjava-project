-- =====================================================================
--  Ethiopian Premier League Management System
--  migration_v8.sql  (Stage 11) - match results, discipline, licensing, government funding corrections, alerts
--
--  Runs on the database after migration_v7.sql. Nothing is dropped, no data is lost.
--  Run ONCE as root:   mysql -u root -p epl_management < migration_v8.sql
--  A second run stops at the first statement with a "Duplicate check constraint name" error and changes nothing.
-- =====================================================================

USE epl_management;

-- ---------------------------------------------------------------------
-- 1. Fixtures: who entered the result and when; why it was edited.
--    schedule_note: the reason of the last reschedule / postponement (shown in the fixture list).
-- ---------------------------------------------------------------------
ALTER TABLE fixtures
    ADD COLUMN result_entered_by  INT          NULL,
    ADD COLUMN result_entered_at  TIMESTAMP    NULL,
    ADD COLUMN result_edit_reason VARCHAR(255) NULL,
    ADD COLUMN schedule_note      VARCHAR(255) NULL,
    ADD CONSTRAINT fk_fixtures_result_by FOREIGN KEY (result_entered_by) REFERENCES users(id),
    ADD CONSTRAINT chk_fixtures_scores CHECK ((home_score IS NULL OR home_score >= 0) AND (away_score IS NULL OR away_score >= 0));

CREATE INDEX idx_fixtures_status_date ON fixtures(status, match_date);

-- ---------------------------------------------------------------------
-- 2. Discipline: reason, manual bans / reductions added by the admin.
--    card_type becomes NULL-able: a manual ban (violent conduct, appeal result) or a reduction has no card.
--    A reduction is a manual row with a NEGATIVE suspension_matches.
-- ---------------------------------------------------------------------
ALTER TABLE discipline_records
    MODIFY COLUMN card_type ENUM('YELLOW','RED') NULL,
    ADD COLUMN reason     VARCHAR(255) NULL,
    ADD COLUMN is_manual  BOOLEAN      NOT NULL DEFAULT FALSE,
    ADD COLUMN added_by   INT          NULL,
    ADD COLUMN created_at TIMESTAMP    DEFAULT CURRENT_TIMESTAMP,
    ADD CONSTRAINT fk_discipline_added_by FOREIGN KEY (added_by) REFERENCES users(id),
    ADD CONSTRAINT chk_discipline_card CHECK (is_manual OR card_type IS NOT NULL),
    ADD CONSTRAINT chk_discipline_manual_reason CHECK (NOT is_manual OR (reason IS NOT NULL AND added_by IS NOT NULL));

-- ---------------------------------------------------------------------
-- 3. Clubs: the note of the last licence decision
-- ---------------------------------------------------------------------
ALTER TABLE clubs
    ADD COLUMN licence_note       VARCHAR(255) NULL,
    ADD COLUMN licence_updated_at TIMESTAMP    NULL;

-- ---------------------------------------------------------------------
-- 4. Government funding stays INSERT ONLY. A mistake is fixed by a correcting row with a NEGATIVE amount
--    that points to the wrong row (corrects_funding_id) and explains it (note).
-- ---------------------------------------------------------------------
ALTER TABLE government_funding
    ADD COLUMN corrects_funding_id INT          NULL,
    ADD COLUMN note                VARCHAR(255) NULL,
    ADD CONSTRAINT fk_funding_corrects FOREIGN KEY (corrects_funding_id) REFERENCES government_funding(id),
    ADD CONSTRAINT chk_funding_amount CHECK (amount > 0 OR (corrects_funding_id IS NOT NULL AND amount < 0)),
    ADD CONSTRAINT chk_funding_note CHECK (corrects_funding_id IS NULL OR note IS NOT NULL);

-- ---------------------------------------------------------------------
-- 5. Alert reviews (INSERT ONLY): the government marks an alert as reviewed with a note.
--    alert_key is the stable key of the alert, e.g. UNPAID_WAGES:club3:player12. club_id is NULL for league alerts.
-- ---------------------------------------------------------------------
CREATE TABLE alert_reviews (
    id           INT AUTO_INCREMENT PRIMARY KEY,
    alert_key    VARCHAR(120) NOT NULL UNIQUE,
    club_id      INT          NULL,
    reviewed_by  INT          NOT NULL,
    note         VARCHAR(255) NOT NULL,
    reviewed_at  TIMESTAMP    DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (club_id) REFERENCES clubs(id),
    FOREIGN KEY (reviewed_by) REFERENCES users(id)
);

-- ---------------------------------------------------------------------
-- 6. Stadium bookings: at most one booking per fixture (it is updated when the match is rescheduled)
-- ---------------------------------------------------------------------
ALTER TABLE stadium_bookings ADD CONSTRAINT uq_booking_fixture UNIQUE (fixture_id);

-- ---------------------------------------------------------------------
-- 7. Sample squads, so every club can name 11 starters + substitutes and the licence check
--    "at least 20 players with ACTIVE contracts" can pass (Saint George: 4 + 17 = 21).
--    New players: shirt numbers from 12, ACTIVE, contract 01/07/2026 - 30/06/2028.
--    Per club: Saint George 17, Ethiopian Coffee 15, Bahir Dar Kenema 14, Fasil Kenema 14, Hawassa City 14.
-- ---------------------------------------------------------------------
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

-- ---------------------------------------------------------------------
-- 8. Permissions
--    match_goals, discipline_records, player_match_stats: DELETE, because an edited result deletes and re-creates
--    the goals, stats and card records of that fixture (in one transaction, audited).
--    discipline_records: UPDATE (the 5th-yellow ban is recalculated after an edit).
--    alert_reviews: SELECT and INSERT only (insert-only table).
--    clubs: a club is never deleted -> DELETE is taken away. government_funding stays INSERT ONLY.
-- ---------------------------------------------------------------------
GRANT DELETE ON epl_management.match_goals TO 'epl_app'@'localhost';
GRANT UPDATE, DELETE ON epl_management.discipline_records TO 'epl_app'@'localhost';
GRANT DELETE ON epl_management.player_match_stats TO 'epl_app'@'localhost';
GRANT SELECT, INSERT ON epl_management.alert_reviews TO 'epl_app'@'localhost';
REVOKE DELETE ON epl_management.clubs FROM 'epl_app'@'localhost';
FLUSH PRIVILEGES;
