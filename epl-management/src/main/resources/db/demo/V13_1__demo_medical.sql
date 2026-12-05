-- =====================================================================
--  DEMO DATA (dev and test profiles only), Stage 16B:
--  medical staff med1 ... med5 (one per club, password 1234) and a cleared pre-season checkup two months ago for every
--  squad player, so the checkup rule of the match sheet and of licensing is met by the demo squads.
--  (Diagnosis / treatment stay empty here: they are encrypted by the application.)
-- =====================================================================

INSERT INTO users (username, password_hash, full_name, role, club_id, player_id)
SELECT CONCAT('med', c.id), '$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6',
       CONCAT('Club Doctor ', c.name), 'MEDICAL', c.id, NULL
FROM clubs c WHERE c.id BETWEEN 1 AND 5;

INSERT INTO medical_records (player_id, club_id, type, record_date, created_by, created_at)
SELECT p.id, p.club_id, 'CHECKUP', DATE_SUB(CURDATE(), INTERVAL 60 DAY), u.id, NOW()
FROM players p JOIN users u ON u.username = CONCAT('med', p.club_id)
WHERE p.status IN ('ACTIVE','INJURED','SUSPENDED');

INSERT INTO medical_clearances (player_id, record_id, cleared, clearance_date, valid_until, cleared_by, note)
SELECT r.player_id, r.id, TRUE, r.record_date, NULL, r.created_by, 'Pre-season checkup passed'
FROM medical_records r WHERE r.type = 'CHECKUP';
