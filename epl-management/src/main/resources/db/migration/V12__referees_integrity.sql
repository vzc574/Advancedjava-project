-- =====================================================================
--  Flyway V12: referees, assignments, match reports, ratings and integrity reporting (Stage 16A)
--  - role REFEREE (portal referee/dashboard)
--  - referee_assignments: one ACTIVE row (ASSIGNED / CONFIRMED) per fixture and role: the generated column
--    active_role is NULL for DECLINED / REPLACED rows, so UNIQUE(fixture_id, active_role) only binds active rows
--  - integrity_reports: reporter contact/identity encrypted by the application (AES-GCM), evidence in the private folder
--  - settings: assignment rules, publication time, fees by grade and role, ratings visibility
--  The rights of the application user are in afterMigrateApplied.sql.
-- =====================================================================

-- every opening of an integrity report by the admin is logged as VIEW
ALTER TABLE audit_log
    MODIFY COLUMN action ENUM('CREATE','UPDATE','DELETE','APPROVE','REJECT','LOGIN','LOGOUT','EXPORT','PASSWORD_RESET','VIEW') NOT NULL;

ALTER TABLE users MODIFY role ENUM('PLAYER','MANAGER','DIRECTOR','ADMIN','GOVERNMENT','GATE','REFEREE') NOT NULL;

CREATE TABLE referees (
    id          INT AUTO_INCREMENT PRIMARY KEY,
    user_id     INT NOT NULL,
    licence_no  VARCHAR(30) NOT NULL,
    grade       ENUM('FIFA','NATIONAL_A','NATIONAL_B','REGIONAL') NOT NULL,
    home_city   VARCHAR(60) NOT NULL,
    status      ENUM('ACTIVE','SUSPENDED','RETIRED') NOT NULL DEFAULT 'ACTIVE',
    created_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_referees_user UNIQUE (user_id),
    CONSTRAINT uq_referees_licence UNIQUE (licence_no),
    CONSTRAINT fk_referees_user FOREIGN KEY (user_id) REFERENCES users(id)
);

CREATE TABLE referee_conflicts (
    id           INT AUTO_INCREMENT PRIMARY KEY,
    referee_id   INT NOT NULL,
    club_id      INT NOT NULL,
    reason       VARCHAR(255) NOT NULL,
    declared_by  INT NOT NULL,
    declared_at  DATETIME NOT NULL,
    CONSTRAINT uq_referee_conflicts UNIQUE (referee_id, club_id),
    CONSTRAINT fk_referee_conflicts_referee FOREIGN KEY (referee_id) REFERENCES referees(id),
    CONSTRAINT fk_referee_conflicts_club FOREIGN KEY (club_id) REFERENCES clubs(id),
    CONSTRAINT fk_referee_conflicts_user FOREIGN KEY (declared_by) REFERENCES users(id)
);

CREATE TABLE referee_assignments (
    id              INT AUTO_INCREMENT PRIMARY KEY,
    fixture_id      INT NOT NULL,
    referee_id      INT NOT NULL,
    role            ENUM('MAIN','ASSISTANT_1','ASSISTANT_2','FOURTH') NOT NULL,
    status          ENUM('ASSIGNED','CONFIRMED','DECLINED','REPLACED') NOT NULL DEFAULT 'ASSIGNED',
    decline_reason  VARCHAR(255) NULL,
    fee             DECIMAL(10,2) NOT NULL,
    fee_paid        BOOLEAN NOT NULL DEFAULT FALSE,
    fee_reference   VARCHAR(80) NULL,
    fee_paid_at     DATETIME NULL,
    assigned_by     INT NOT NULL,
    assigned_at     DATETIME NOT NULL,
    responded_at    DATETIME NULL,
    published       BOOLEAN NOT NULL DEFAULT FALSE,
    active_role     VARCHAR(20) AS (CASE WHEN status IN ('ASSIGNED','CONFIRMED') THEN role ELSE NULL END) STORED,
    CONSTRAINT uq_referee_assignments_active UNIQUE (fixture_id, active_role),
    CONSTRAINT fk_referee_assignments_fixture FOREIGN KEY (fixture_id) REFERENCES fixtures(id),
    CONSTRAINT fk_referee_assignments_referee FOREIGN KEY (referee_id) REFERENCES referees(id),
    CONSTRAINT fk_referee_assignments_by FOREIGN KEY (assigned_by) REFERENCES users(id),
    CONSTRAINT chk_referee_assignments_fee CHECK (fee >= 0),
    CONSTRAINT chk_referee_assignments_paid CHECK (fee_paid = FALSE OR fee_reference IS NOT NULL),
    INDEX idx_referee_assignments_referee (referee_id, status)
);

CREATE TABLE match_reports (
    id            INT AUTO_INCREMENT PRIMARY KEY,
    fixture_id    INT NOT NULL,
    referee_id    INT NOT NULL,
    submitted_at  DATETIME NOT NULL,
    home_score    INT NOT NULL,
    away_score    INT NOT NULL,
    incidents     TEXT NULL,
    crowd_issues  TEXT NULL,
    status        ENUM('SUBMITTED','VERIFIED') NOT NULL DEFAULT 'SUBMITTED',
    verified_by   INT NULL,
    verified_at   DATETIME NULL,
    CONSTRAINT uq_match_reports_fixture UNIQUE (fixture_id),
    CONSTRAINT fk_match_reports_fixture FOREIGN KEY (fixture_id) REFERENCES fixtures(id),
    CONSTRAINT fk_match_reports_referee FOREIGN KEY (referee_id) REFERENCES referees(id),
    CONSTRAINT fk_match_reports_verified FOREIGN KEY (verified_by) REFERENCES users(id),
    CONSTRAINT chk_match_reports_score CHECK (home_score >= 0 AND away_score >= 0)
);

CREATE TABLE match_report_cards (
    id         INT AUTO_INCREMENT PRIMARY KEY,
    report_id  INT NOT NULL,
    player_id  INT NOT NULL,
    minute     INT NOT NULL,
    card_type  ENUM('YELLOW','RED') NOT NULL,
    reason     VARCHAR(150) NULL,
    CONSTRAINT fk_match_report_cards_report FOREIGN KEY (report_id) REFERENCES match_reports(id),
    CONSTRAINT fk_match_report_cards_player FOREIGN KEY (player_id) REFERENCES players(id),
    CONSTRAINT chk_match_report_cards_minute CHECK (minute BETWEEN 1 AND 130)
);

CREATE TABLE referee_ratings (
    id          INT AUTO_INCREMENT PRIMARY KEY,
    fixture_id  INT NOT NULL,
    referee_id  INT NOT NULL,
    rated_by    INT NOT NULL,
    score       DECIMAL(3,1) NOT NULL,
    notes       VARCHAR(500) NULL,
    rated_at    DATETIME NOT NULL,
    CONSTRAINT uq_referee_ratings UNIQUE (fixture_id, referee_id),
    CONSTRAINT fk_referee_ratings_fixture FOREIGN KEY (fixture_id) REFERENCES fixtures(id),
    CONSTRAINT fk_referee_ratings_referee FOREIGN KEY (referee_id) REFERENCES referees(id),
    CONSTRAINT fk_referee_ratings_user FOREIGN KEY (rated_by) REFERENCES users(id),
    CONSTRAINT chk_referee_ratings_score CHECK (score BETWEEN 1.0 AND 10.0)
);

CREATE TABLE integrity_reports (
    id                          INT AUTO_INCREMENT PRIMARY KEY,
    tracking_code               VARCHAR(20) NOT NULL,
    fixture_id                  INT NULL,
    reporter_user_id            INT NULL,
    reporter_contact_encrypted  VARCHAR(1024) NULL,
    category                    ENUM('MATCH_FIXING','BRIBERY','BETTING','THREAT','OTHER') NOT NULL,
    description                 TEXT NOT NULL,
    evidence_path               VARCHAR(80) NULL,
    status                      ENUM('RECEIVED','INVESTIGATING','CLOSED') NOT NULL DEFAULT 'RECEIVED',
    outcome_note                VARCHAR(1000) NULL,
    created_at                  DATETIME NOT NULL,
    updated_at                  DATETIME NULL,
    CONSTRAINT uq_integrity_reports_code UNIQUE (tracking_code),
    CONSTRAINT fk_integrity_reports_fixture FOREIGN KEY (fixture_id) REFERENCES fixtures(id),
    CONSTRAINT fk_integrity_reports_user FOREIGN KEY (reporter_user_id) REFERENCES users(id)
);

INSERT INTO system_settings (setting_key, setting_value) VALUES
('referee_home_city_rule', 'true'),
('referee_rest_days', '3'),
('referee_max_same_club', '2'),
('referee_publish_hours', '24'),
('referee_ratings_visible', 'false'),
('referee_fee_fifa_main', '6000'), ('referee_fee_fifa_assistant', '4000'), ('referee_fee_fifa_fourth', '3000'),
('referee_fee_national_a_main', '5000'), ('referee_fee_national_a_assistant', '3500'), ('referee_fee_national_a_fourth', '2500'),
('referee_fee_national_b_main', '4000'), ('referee_fee_national_b_assistant', '3000'), ('referee_fee_national_b_fourth', '2000'),
('referee_fee_regional_main', '3000'), ('referee_fee_regional_assistant', '2000'), ('referee_fee_regional_fourth', '1500');
