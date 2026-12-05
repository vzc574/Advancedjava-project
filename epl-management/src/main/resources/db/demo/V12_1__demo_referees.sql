-- =====================================================================
--  DEMO DATA (dev and test profiles only), Stage 16A: eight referees (password 1234), one declared conflict.
-- =====================================================================

INSERT INTO users (username, password_hash, full_name, role, club_id, player_id) VALUES
('ref1', '$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6', 'Bamlak Tessema',   'REFEREE', NULL, NULL),
('ref2', '$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6', 'Lidya Tafesse',    'REFEREE', NULL, NULL),
('ref3', '$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6', 'Haileyesus Bazezew','REFEREE', NULL, NULL),
('ref4', '$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6', 'Tewodros Mitiku',  'REFEREE', NULL, NULL),
('ref5', '$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6', 'Sintayehu Welde',  'REFEREE', NULL, NULL),
('ref6', '$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6', 'Kinfe Yilma',      'REFEREE', NULL, NULL),
('ref7', '$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6', 'Weyzerit Gebre',   'REFEREE', NULL, NULL),
('ref8', '$2a$10$t61s2hQTeLuV5aJeptwqreYkqms4ZA5xIVUVyXcJ3/6GahdzuoUK6', 'Abebe Hailu',      'REFEREE', NULL, NULL);

INSERT INTO referees (user_id, licence_no, grade, home_city, status)
SELECT u.id, CONCAT('ETH-REF-', LPAD(SUBSTRING(u.username, 4), 3, '0')),
       ELT(SUBSTRING(u.username, 4), 'FIFA', 'NATIONAL_A', 'NATIONAL_A', 'NATIONAL_B', 'NATIONAL_B', 'REGIONAL', 'FIFA', 'REGIONAL'),
       ELT(SUBSTRING(u.username, 4), 'Adama', 'Dire Dawa', 'Mekelle', 'Addis Ababa', 'Jimma', 'Hawassa', 'Bahir Dar', 'Dessie'),
       'ACTIVE'
FROM users u WHERE u.username IN ('ref1','ref2','ref3','ref4','ref5','ref6','ref7','ref8');

-- ref3 played youth football at Fasil Kenema
INSERT INTO referee_conflicts (referee_id, club_id, reason, declared_by, declared_at)
SELECT r.id, 4, 'Former youth player of the club', u.id, NOW()
FROM referees r JOIN users u ON u.id = r.user_id WHERE u.username = 'ref3';
