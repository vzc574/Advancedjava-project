-- =====================================================================
--  DEMO DATA (dev and test profiles only), Stage 15A: one gate-staff account for Saint George (club 1)
--  and one for Ethiopian Coffee (club 2). Password 1234, like every demo account.
-- =====================================================================

INSERT INTO users (username, password_hash, full_name, role, club_id, player_id) VALUES
('gate1', '$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6', 'Gate Steward Saint George', 'GATE', 1, NULL),
('gate2', '$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6', 'Gate Steward Coffee',       'GATE', 2, NULL);
