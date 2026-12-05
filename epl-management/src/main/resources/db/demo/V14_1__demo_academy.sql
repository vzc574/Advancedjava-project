-- =====================================================================
--  DEMO DATA (dev and test profiles only), Stage 17A:
--  academy staff acad1 ... acad5 (one per club, password 1234) and two academy teams (U17, U20) of the current
--  season per club, so the licensing check "at least 2 academy teams" is met by the demo clubs.
--  No demo youth players: they need a birth certificate file and encrypted guardian data (added through the app).
-- =====================================================================

INSERT INTO users (username, password_hash, full_name, role, club_id, player_id)
SELECT CONCAT('acad', c.id), '$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6',
       CONCAT('Academy Coach ', c.name), 'ACADEMY', c.id, NULL
FROM clubs c WHERE c.id BETWEEN 1 AND 5;

INSERT INTO academy_teams (club_id, age_group, season, head_coach_id)
SELECT c.id, g.age_group, s.setting_value, u.id
FROM clubs c
JOIN (SELECT 'U17' AS age_group UNION ALL SELECT 'U20') g
JOIN system_settings s ON s.setting_key = 'current_season'
JOIN users u ON u.username = CONCAT('acad', c.id)
WHERE c.id BETWEEN 1 AND 5;
