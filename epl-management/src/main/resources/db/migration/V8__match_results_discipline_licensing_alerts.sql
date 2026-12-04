-- =====================================================================
--  Flyway V8: match results discipline licensing alerts
--  Generated from migration_v8.sql (Stage 12B). Structure and reference data only: the demo data is in
--  db/demo/V9_1__demo_data.sql (dev and test profiles), the database user and grants in db/grants.sql.
--  NEVER edit an applied migration: add V10__... for the next change.
-- =====================================================================

-- =====================================================================
--  Ethiopian Premier League Management System
--  migration_v8.sql  (Stage 11) - match results, discipline, licensing, government funding corrections, alerts
--
-- =====================================================================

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
