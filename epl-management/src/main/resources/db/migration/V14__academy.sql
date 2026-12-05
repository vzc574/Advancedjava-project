-- =====================================================================
--  Flyway V14: youth academy (Stage 17A)
--  MOST ACADEMY PLAYERS ARE MINORS:
--  - guardian name / phone are encrypted by the application (AES-GCM, ACADEMY_ENCRYPTION_KEY)
--  - birth certificates and consent documents are stored in the private upload folder, never under /uploads
--  - academy_access_log: every view of a youth player's personal record, INSERT ONLY
--  - academy players have no public profile; public pages show team counts and youth results only
--  The rights of the application user are in afterMigrateApplied.sql.
-- =====================================================================

ALTER TABLE users MODIFY role ENUM('PLAYER','MANAGER','DIRECTOR','ADMIN','GOVERNMENT','GATE','REFEREE','MEDICAL','ACADEMY') NOT NULL;

CREATE TABLE academy_teams (
    id             INT AUTO_INCREMENT PRIMARY KEY,
    club_id        INT NOT NULL,
    age_group      ENUM('U13','U15','U17','U20') NOT NULL,
    season         VARCHAR(9) NOT NULL,
    head_coach_id  INT NULL,
    CONSTRAINT fk_academy_teams_club FOREIGN KEY (club_id) REFERENCES clubs(id),
    CONSTRAINT fk_academy_teams_coach FOREIGN KEY (head_coach_id) REFERENCES users(id),
    CONSTRAINT uq_academy_teams UNIQUE (club_id, age_group, season)
);

CREATE TABLE academy_players (
    id                         INT AUTO_INCREMENT PRIMARY KEY,
    club_id                    INT NOT NULL,
    team_id                    INT NOT NULL,
    first_name                 VARCHAR(60) NOT NULL,
    last_name                  VARCHAR(60) NOT NULL,
    date_of_birth              DATE NOT NULL,
    birth_document_path        VARCHAR(80) NOT NULL,
    guardian_name_encrypted    TEXT NULL,
    guardian_phone_encrypted   TEXT NULL,
    school_name                VARCHAR(120) NULL,
    position                   ENUM('GK','DEF','MID','FWD') NOT NULL,
    joined_date                DATE NOT NULL,
    status                     ENUM('ACTIVE','LEFT','PROMOTED') NOT NULL DEFAULT 'ACTIVE',
    consent_given              BOOLEAN NOT NULL DEFAULT FALSE,
    consent_date               DATE NULL,
    consent_document_path      VARCHAR(80) NULL,
    promoted_player_id         INT NULL,
    created_at                 DATETIME NOT NULL,
    CONSTRAINT fk_academy_players_club FOREIGN KEY (club_id) REFERENCES clubs(id),
    CONSTRAINT fk_academy_players_team FOREIGN KEY (team_id) REFERENCES academy_teams(id),
    CONSTRAINT fk_academy_players_player FOREIGN KEY (promoted_player_id) REFERENCES players(id),
    CONSTRAINT chk_academy_players_consent CHECK (consent_given = FALSE OR consent_date IS NOT NULL),
    INDEX idx_academy_players_club (club_id, status),
    INDEX idx_academy_players_name (last_name, first_name)
);

CREATE TABLE academy_evaluations (
    id                 INT AUTO_INCREMENT PRIMARY KEY,
    academy_player_id  INT NOT NULL,
    eval_date          DATE NOT NULL,
    coach_id           INT NOT NULL,
    technical          TINYINT NOT NULL,
    tactical           TINYINT NOT NULL,
    physical           TINYINT NOT NULL,
    mental             TINYINT NOT NULL,
    notes              VARCHAR(500) NULL,
    CONSTRAINT fk_academy_eval_player FOREIGN KEY (academy_player_id) REFERENCES academy_players(id),
    CONSTRAINT fk_academy_eval_coach FOREIGN KEY (coach_id) REFERENCES users(id),
    CONSTRAINT chk_academy_eval_scores CHECK (technical BETWEEN 1 AND 10 AND tactical BETWEEN 1 AND 10
        AND physical BETWEEN 1 AND 10 AND mental BETWEEN 1 AND 10),
    INDEX idx_academy_eval_player (academy_player_id, eval_date)
);

CREATE TABLE academy_sessions (
    id            INT AUTO_INCREMENT PRIMARY KEY,
    team_id       INT NOT NULL,
    session_date  DATE NOT NULL,
    type          ENUM('TRAINING','MATCH') NOT NULL,
    opponent      VARCHAR(120) NULL,
    score         VARCHAR(10) NULL,
    CONSTRAINT fk_academy_sessions_team FOREIGN KEY (team_id) REFERENCES academy_teams(id),
    CONSTRAINT chk_academy_sessions_match CHECK (type = 'MATCH' OR (opponent IS NULL AND score IS NULL)),
    INDEX idx_academy_sessions_team (team_id, session_date)
);

CREATE TABLE academy_attendance (
    id                 INT AUTO_INCREMENT PRIMARY KEY,
    session_id         INT NOT NULL,
    academy_player_id  INT NOT NULL,
    present            BOOLEAN NOT NULL,
    CONSTRAINT fk_academy_att_session FOREIGN KEY (session_id) REFERENCES academy_sessions(id),
    CONSTRAINT fk_academy_att_player FOREIGN KEY (academy_player_id) REFERENCES academy_players(id),
    CONSTRAINT uq_academy_attendance UNIQUE (session_id, academy_player_id)
);

-- person_key = SHA-256 of normalised "first last|date of birth"; name_key = SHA-256 of the normalised name only
-- (same name_key with a different person_key = possible age fraud). No names are stored here.
CREATE TABLE academy_history (
    id          INT AUTO_INCREMENT PRIMARY KEY,
    person_key  CHAR(64) NOT NULL,
    name_key    CHAR(64) NOT NULL,
    club_id     INT NOT NULL,
    from_date   DATE NOT NULL,
    to_date     DATE NULL,
    CONSTRAINT fk_academy_history_club FOREIGN KEY (club_id) REFERENCES clubs(id),
    CONSTRAINT chk_academy_history_dates CHECK (to_date IS NULL OR to_date >= from_date),
    INDEX idx_academy_history_person (person_key),
    INDEX idx_academy_history_name (name_key)
);

-- age-fraud warnings for the league admin (reviewed once)
CREATE TABLE academy_fraud_warnings (
    id                 INT AUTO_INCREMENT PRIMARY KEY,
    academy_player_id  INT NOT NULL,
    club_id            INT NOT NULL,
    detail             VARCHAR(255) NOT NULL,
    created_at         DATETIME NOT NULL,
    reviewed_by        INT NULL,
    reviewed_at        DATETIME NULL,
    review_note        VARCHAR(255) NULL,
    CONSTRAINT fk_academy_fraud_player FOREIGN KEY (academy_player_id) REFERENCES academy_players(id),
    CONSTRAINT fk_academy_fraud_club FOREIGN KEY (club_id) REFERENCES clubs(id),
    CONSTRAINT fk_academy_fraud_user FOREIGN KEY (reviewed_by) REFERENCES users(id)
);

CREATE TABLE academy_access_log (
    id                 BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id            INT NOT NULL,
    academy_player_id  INT NOT NULL,
    action             ENUM('VIEW','CREATE','UPDATE','DOWNLOAD') NOT NULL,
    at                 TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_academy_access_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT fk_academy_access_player FOREIGN KEY (academy_player_id) REFERENCES academy_players(id),
    INDEX idx_academy_access_player (academy_player_id, at)
);

INSERT INTO system_settings (setting_key, setting_value) VALUES
('academy_min_pro_age', '16'),
('academy_comp_max_age', '23'),
('academy_comp_percent', '5'),
('academy_min_teams', '2');
