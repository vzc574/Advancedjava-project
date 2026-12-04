-- =====================================================================
--  Flyway V9: system settings club branding photos
--  Generated from migration_v9.sql (Stage 12B). Structure and reference data only: the demo data is in
--  db/demo/V9_1__demo_data.sql (dev and test profiles), the database user and grants in db/grants.sql.
--  NEVER edit an applied migration: add V10__... for the next change.
-- =====================================================================

-- =====================================================================
--  Ethiopian Premier League Management System
--  migration_v9.sql  (Stage 12A) - system settings, club branding with approval, user photos
--
-- =====================================================================

-- the file contains UTF-8 characters (the © of the footer): read it as utf8mb4 whatever the client default is

-- ---------------------------------------------------------------------
-- 1. System settings (admin/settings). One row per setting; the application reads them through SettingsService
--    (cached in memory). application.properties only gives the values for the very first start.
-- ---------------------------------------------------------------------
CREATE TABLE system_settings (
    setting_key   VARCHAR(80)  NOT NULL PRIMARY KEY,
    setting_value VARCHAR(500) NULL,
    updated_by    INT          NULL,
    updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_settings_user FOREIGN KEY (updated_by) REFERENCES users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

INSERT INTO system_settings (setting_key, setting_value) VALUES
    ('app.name',          'EPL Manager'),
    ('league.name',       'Ethiopian Premier League'),
    ('league.short_name', 'EPL'),
    ('league.logo_url',   NULL),
    ('favicon_url',       NULL),
    ('footer_text',       '© 2026 Ethiopian Premier League Management System'),
    ('contact_email',     'info@league.example'),
    ('contact_phone',     '+251 11 000 0000'),
    ('current_season',    '2026/27'),
    ('season_start',      '2026-09-01'),
    ('season_end',        '2027-06-30');

-- ---------------------------------------------------------------------
-- 2. Club branding: colours and a short description, shown on the public club page and the club cards.
--    A director REQUESTS a change (club_profile_requests); the admin approves or rejects it.
--    Only one PENDING request per club: pending_club_id is the club id while PENDING and NULL afterwards,
--    and NULLs do not collide in a UNIQUE index.
-- ---------------------------------------------------------------------
ALTER TABLE clubs
    ADD COLUMN primary_color     CHAR(7)      NULL AFTER logo_url,
    ADD COLUMN secondary_color   CHAR(7)      NULL AFTER primary_color,
    ADD COLUMN short_description VARCHAR(500) NULL AFTER secondary_color,
    ADD CONSTRAINT chk_clubs_primary_color   CHECK (primary_color   IS NULL OR primary_color   REGEXP '^#[0-9A-Fa-f]{6}$'),
    ADD CONSTRAINT chk_clubs_secondary_color CHECK (secondary_color IS NULL OR secondary_color REGEXP '^#[0-9A-Fa-f]{6}$');

CREATE TABLE club_profile_requests (
    id                INT          NOT NULL AUTO_INCREMENT PRIMARY KEY,
    club_id           INT          NOT NULL,
    logo_url          VARCHAR(255) NULL,
    primary_color     CHAR(7)      NULL,
    secondary_color   CHAR(7)      NULL,
    short_description VARCHAR(500) NULL,
    status            ENUM ('PENDING','APPROVED','REJECTED') NOT NULL DEFAULT 'PENDING',
    requested_by      INT          NOT NULL,
    reviewed_by       INT          NULL,
    review_note       VARCHAR(255) NULL,
    created_at        TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reviewed_at       TIMESTAMP    NULL,
    pending_club_id   INT GENERATED ALWAYS AS (IF(status = 'PENDING', club_id, NULL)) STORED,
    CONSTRAINT fk_cpr_club      FOREIGN KEY (club_id)      REFERENCES clubs (id),
    CONSTRAINT fk_cpr_requester FOREIGN KEY (requested_by) REFERENCES users (id),
    CONSTRAINT fk_cpr_reviewer  FOREIGN KEY (reviewed_by)  REFERENCES users (id),
    CONSTRAINT uq_cpr_one_pending UNIQUE (pending_club_id),
    CONSTRAINT chk_cpr_primary   CHECK (primary_color   IS NULL OR primary_color   REGEXP '^#[0-9A-Fa-f]{6}$'),
    CONSTRAINT chk_cpr_secondary CHECK (secondary_color IS NULL OR secondary_color REGEXP '^#[0-9A-Fa-f]{6}$'),
    CONSTRAINT chk_cpr_review    CHECK (status = 'PENDING' OR (reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL)),
    CONSTRAINT chk_cpr_reject_note CHECK (status <> 'REJECTED' OR review_note IS NOT NULL),
    INDEX idx_cpr_status (status, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- sample colours for the demo clubs (the public pages show an accent border)

-- ---------------------------------------------------------------------
-- 3. Profile pictures of users (/profile, shown in the header)
-- ---------------------------------------------------------------------
ALTER TABLE users ADD COLUMN photo_url VARCHAR(255) NULL AFTER phone;
