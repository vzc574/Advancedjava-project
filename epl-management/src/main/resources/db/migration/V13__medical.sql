-- =====================================================================
--  Flyway V13: player medical records and fitness (Stage 16B)
--  MOST SENSITIVE DATA OF THE SYSTEM:
--  - diagnosis_encrypted / treatment_encrypted are encrypted by the application (AES-GCM, MEDICAL_ENCRYPTION_KEY)
--  - documents are stored in the private upload folder, never under /uploads
--  - medical_access_log: every view / create / update / download of a personal record, INSERT ONLY
--  The rights of the application user are in afterMigrateApplied.sql.
-- =====================================================================

ALTER TABLE users MODIFY role ENUM('PLAYER','MANAGER','DIRECTOR','ADMIN','GOVERNMENT','GATE','REFEREE','MEDICAL') NOT NULL;

CREATE TABLE medical_records (
    id                   INT AUTO_INCREMENT PRIMARY KEY,
    player_id            INT NOT NULL,
    club_id              INT NOT NULL,
    type                 ENUM('INJURY','ILLNESS','CHECKUP','SURGERY') NOT NULL,
    record_date          DATE NOT NULL,
    body_part            VARCHAR(60) NULL,
    severity             ENUM('MINOR','MODERATE','SEVERE') NULL,
    diagnosis_encrypted  TEXT NULL,
    treatment_encrypted  TEXT NULL,
    expected_return      DATE NULL,
    actual_return        DATE NULL,
    created_by           INT NOT NULL,
    created_at           DATETIME NOT NULL,
    updated_at           DATETIME NULL,
    CONSTRAINT fk_medical_records_player FOREIGN KEY (player_id) REFERENCES players(id),
    CONSTRAINT fk_medical_records_club FOREIGN KEY (club_id) REFERENCES clubs(id),
    CONSTRAINT fk_medical_records_user FOREIGN KEY (created_by) REFERENCES users(id),
    CONSTRAINT chk_medical_records_return CHECK (actual_return IS NULL OR actual_return >= record_date),
    INDEX idx_medical_records_player (player_id, record_date),
    INDEX idx_medical_records_club (club_id, type)
);

CREATE TABLE medical_documents (
    id             INT AUTO_INCREMENT PRIMARY KEY,
    record_id      INT NOT NULL,
    file_path      VARCHAR(80) NOT NULL,
    original_name  VARCHAR(150) NOT NULL,
    uploaded_by    INT NOT NULL,
    uploaded_at    DATETIME NOT NULL,
    CONSTRAINT fk_medical_documents_record FOREIGN KEY (record_id) REFERENCES medical_records(id),
    CONSTRAINT fk_medical_documents_user FOREIGN KEY (uploaded_by) REFERENCES users(id)
);

CREATE TABLE fitness_tests (
    id           INT AUTO_INCREMENT PRIMARY KEY,
    player_id    INT NOT NULL,
    test_date    DATE NOT NULL,
    test_type    ENUM('SPRINT_30M','YO_YO','VERTICAL_JUMP','WEIGHT','BODY_FAT','RESTING_HR') NOT NULL,
    value        DECIMAL(8,2) NOT NULL,
    unit         VARCHAR(10) NOT NULL,
    recorded_by  INT NOT NULL,
    CONSTRAINT fk_fitness_tests_player FOREIGN KEY (player_id) REFERENCES players(id),
    CONSTRAINT fk_fitness_tests_user FOREIGN KEY (recorded_by) REFERENCES users(id),
    CONSTRAINT chk_fitness_tests_value CHECK (value > 0),
    INDEX idx_fitness_tests_player (player_id, test_type, test_date)
);

CREATE TABLE medical_clearances (
    id              INT AUTO_INCREMENT PRIMARY KEY,
    player_id       INT NOT NULL,
    record_id       INT NULL,
    cleared         BOOLEAN NOT NULL,
    clearance_date  DATE NOT NULL,
    valid_until     DATE NULL,
    cleared_by      INT NOT NULL,
    note            VARCHAR(255) NULL,
    CONSTRAINT fk_medical_clearances_player FOREIGN KEY (player_id) REFERENCES players(id),
    CONSTRAINT fk_medical_clearances_record FOREIGN KEY (record_id) REFERENCES medical_records(id),
    CONSTRAINT fk_medical_clearances_user FOREIGN KEY (cleared_by) REFERENCES users(id),
    CONSTRAINT chk_medical_clearances_valid CHECK (valid_until IS NULL OR valid_until >= clearance_date),
    INDEX idx_medical_clearances_player (player_id, clearance_date)
);

CREATE TABLE medical_access_log (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id    INT NOT NULL,
    player_id  INT NOT NULL,
    record_id  INT NULL,
    action     ENUM('VIEW','CREATE','UPDATE','DOWNLOAD') NOT NULL,
    at         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_medical_access_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT fk_medical_access_player FOREIGN KEY (player_id) REFERENCES players(id),
    INDEX idx_medical_access_player (player_id, at)
);

INSERT INTO system_settings (setting_key, setting_value) VALUES
('medical_checkup_months', '12'),
('medical_checkup_min_percent', '90'),
('medical_retention_years', '5');
