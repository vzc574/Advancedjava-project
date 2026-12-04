-- =====================================================================
--  Flyway V10: player profiles (Stage 13)
--  - players.bio: short public text, written by the club (director / manager), max 500 characters
--  - setting stats_min_appearances: minimum appearances for the "best average rating" table of /stats
--  The rights of the application user (UPDATE on trophies for admin/trophies) are in afterMigrateApplied.sql.
-- =====================================================================

ALTER TABLE players ADD COLUMN bio VARCHAR(500) NULL AFTER preferred_foot;

INSERT INTO system_settings (setting_key, setting_value) VALUES ('stats_min_appearances', '5');
