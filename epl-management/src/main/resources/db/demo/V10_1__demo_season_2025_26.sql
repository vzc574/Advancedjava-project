-- =====================================================================
--  DEMO DATA (dev and test profiles only): a complete previous season 2025/26 with match statistics,
--  so ratings, career tables, the statistics hub, awards and the champion suggestion have data.
--  20 matches (double round robin of the five demo clubs), all PLAYED. Line-ups are picked in SQL from the
--  players who were at the club before the season (player_club_history): 1 GK, 4 DEF, 4 MID, 2 FWD.
-- =====================================================================

SET @admin = (SELECT id FROM users WHERE username = 'admin');

-- the squad players of the demo data joined on 2026-07-01: let them be at their clubs since 2025-07-01,
-- so they can play the 2025/26 season (only open history rows without an earlier spell are moved)
UPDATE player_club_history h
SET h.from_date = '2025-07-01'
WHERE h.from_date = '2026-07-01' AND h.to_date IS NULL
  AND NOT EXISTS (SELECT 1 FROM (SELECT player_id FROM player_club_history WHERE from_date < '2026-07-01') e
                  WHERE e.player_id = h.player_id);

INSERT INTO fixtures (season, week, home_club_id, away_club_id, stadium_id, match_date, home_score, away_score,
                      attendance, status, result_entered_by, result_entered_at) VALUES
('2025/26', 1, 2, 5, (SELECT stadium_id FROM clubs WHERE id = 2), '2025-09-14 16:00:00', 1, 1, 19872, 'PLAYED', @admin, '2025-09-15 10:00:00'),
('2025/26', 1, 3, 4, (SELECT stadium_id FROM clubs WHERE id = 3), '2025-09-14 19:00:00', 0, 0, 7677, 'PLAYED', @admin, '2025-09-15 10:00:00'),
('2025/26', 2, 5, 1, (SELECT stadium_id FROM clubs WHERE id = 5), '2025-10-05 16:00:00', 2, 0, 16307, 'PLAYED', @admin, '2025-10-06 10:00:00'),
('2025/26', 2, 3, 2, (SELECT stadium_id FROM clubs WHERE id = 3), '2025-10-05 19:00:00', 2, 2, 16130, 'PLAYED', @admin, '2025-10-06 10:00:00'),
('2025/26', 3, 1, 4, (SELECT stadium_id FROM clubs WHERE id = 1), '2025-10-26 16:00:00', 1, 1, 17429, 'PLAYED', @admin, '2025-10-27 10:00:00'),
('2025/26', 3, 5, 3, (SELECT stadium_id FROM clubs WHERE id = 5), '2025-10-26 19:00:00', 2, 2, 13964, 'PLAYED', @admin, '2025-10-27 10:00:00'),
('2025/26', 4, 3, 1, (SELECT stadium_id FROM clubs WHERE id = 3), '2025-11-16 16:00:00', 1, 0, 18135, 'PLAYED', @admin, '2025-11-17 10:00:00'),
('2025/26', 4, 2, 4, (SELECT stadium_id FROM clubs WHERE id = 2), '2025-11-16 19:00:00', 0, 0, 4079, 'PLAYED', @admin, '2025-11-17 10:00:00'),
('2025/26', 5, 1, 2, (SELECT stadium_id FROM clubs WHERE id = 1), '2025-12-07 16:00:00', 4, 0, 15063, 'PLAYED', @admin, '2025-12-08 10:00:00'),
('2025/26', 5, 4, 5, (SELECT stadium_id FROM clubs WHERE id = 4), '2025-12-07 19:00:00', 2, 1, 4404, 'PLAYED', @admin, '2025-12-08 10:00:00'),
('2025/26', 6, 5, 2, (SELECT stadium_id FROM clubs WHERE id = 5), '2025-12-28 16:00:00', 3, 0, 6321, 'PLAYED', @admin, '2025-12-29 10:00:00'),
('2025/26', 6, 4, 3, (SELECT stadium_id FROM clubs WHERE id = 4), '2025-12-28 19:00:00', 2, 0, 14588, 'PLAYED', @admin, '2025-12-29 10:00:00'),
('2025/26', 7, 1, 5, (SELECT stadium_id FROM clubs WHERE id = 1), '2026-01-18 16:00:00', 1, 0, 6369, 'PLAYED', @admin, '2026-01-19 10:00:00'),
('2025/26', 7, 2, 3, (SELECT stadium_id FROM clubs WHERE id = 2), '2026-01-18 19:00:00', 1, 3, 19793, 'PLAYED', @admin, '2026-01-19 10:00:00'),
('2025/26', 8, 4, 1, (SELECT stadium_id FROM clubs WHERE id = 4), '2026-02-08 16:00:00', 1, 2, 5540, 'PLAYED', @admin, '2026-02-09 10:00:00'),
('2025/26', 8, 3, 5, (SELECT stadium_id FROM clubs WHERE id = 3), '2026-02-08 19:00:00', 4, 2, 21221, 'PLAYED', @admin, '2026-02-09 10:00:00'),
('2025/26', 9, 1, 3, (SELECT stadium_id FROM clubs WHERE id = 1), '2026-03-01 16:00:00', 0, 2, 14794, 'PLAYED', @admin, '2026-03-02 10:00:00'),
('2025/26', 9, 4, 2, (SELECT stadium_id FROM clubs WHERE id = 4), '2026-03-01 19:00:00', 2, 3, 18311, 'PLAYED', @admin, '2026-03-02 10:00:00'),
('2025/26', 10, 2, 1, (SELECT stadium_id FROM clubs WHERE id = 2), '2026-03-22 16:00:00', 1, 1, 21869, 'PLAYED', @admin, '2026-03-23 10:00:00'),
('2025/26', 10, 5, 4, (SELECT stadium_id FROM clubs WHERE id = 5), '2026-03-22 19:00:00', 2, 2, 12104, 'PLAYED', @admin, '2026-03-23 10:00:00');

-- line-ups: both teams of every 2025/26 match
INSERT INTO player_match_stats (fixture_id, player_id, club_id, started, minutes_played, saves, yellow_cards, clean_sheet,
                                calculated_rating, entered_by)
SELECT f.id, l.player_id, l.club_id, 1, 90,
       CASE WHEN l.position = 'GK' THEN 1 + (f.id + l.player_id) % 5 ELSE 0 END,
       CASE WHEN (l.player_id + f.id) % 9 = 0 THEN 1 ELSE 0 END,
       CASE WHEN l.position IN ('GK','DEF') AND (CASE WHEN l.club_id = f.home_club_id THEN f.away_score ELSE f.home_score END) = 0
            THEN 1 ELSE 0 END,
       5.0, @admin
FROM fixtures f
JOIN (SELECT p.id AS player_id, p.club_id, p.position,
             ROW_NUMBER() OVER (PARTITION BY p.club_id, p.position ORDER BY p.id) AS rn
      FROM players p
      JOIN player_club_history h ON h.player_id = p.id AND h.club_id = p.club_id AND h.from_date <= '2025-09-01'
      WHERE p.status IN ('ACTIVE','INJURED','SUSPENDED')) l
  ON l.club_id IN (f.home_club_id, f.away_club_id)
 AND ((l.position = 'GK' AND l.rn = 1) OR (l.position IN ('DEF','MID') AND l.rn <= 4) OR (l.position = 'FWD' AND l.rn <= 2))
WHERE f.season = '2025/26';

-- goals: the forwards share the team's goals (the extra one alternates), a midfielder scores the 4th
UPDATE player_match_stats s
JOIN fixtures f ON f.id = s.fixture_id AND f.season = '2025/26'
JOIN (SELECT p.id, p.position, ROW_NUMBER() OVER (PARTITION BY p.club_id, p.position ORDER BY p.id) AS rn
      FROM players p
      JOIN player_club_history h ON h.player_id = p.id AND h.club_id = p.club_id AND h.from_date <= '2025-09-01'
      WHERE p.status IN ('ACTIVE','INJURED','SUSPENDED')) r
  ON r.id = s.player_id
SET s.goals = CASE
        WHEN r.position = 'FWD' THEN
            FLOOR((LEAST(CASE WHEN s.club_id = f.home_club_id THEN f.home_score ELSE f.away_score END, 3)
                   + CASE WHEN (r.rn + f.id) % 2 = 0 THEN 1 ELSE 0 END) / 2)
        WHEN r.position = 'MID' AND r.rn = 1 THEN
            GREATEST(CASE WHEN s.club_id = f.home_club_id THEN f.home_score ELSE f.away_score END - 3, 0)
        ELSE 0 END,
    s.assists = CASE
        WHEN r.position = 'MID' AND r.rn IN (1, 2)
            AND CASE WHEN s.club_id = f.home_club_id THEN f.home_score ELSE f.away_score END >= r.rn THEN 1
        ELSE 0 END;

-- ratings: a stable base per player and match, plus goals, assists, clean sheet and the result
UPDATE player_match_stats s
JOIN fixtures f ON f.id = s.fixture_id AND f.season = '2025/26'
SET s.calculated_rating = LEAST(10.0, ROUND(5.6 + ((s.player_id * 7 + s.fixture_id * 3) % 25) / 10
        + s.goals * 0.8 + s.assists * 0.4 + s.clean_sheet * 0.5
        + CASE WHEN (s.club_id = f.home_club_id AND f.home_score > f.away_score)
                 OR (s.club_id = f.away_club_id AND f.away_score > f.home_score) THEN 0.3 ELSE 0 END, 1));

-- one goal row per goal (minute spread over the match), assists left empty
INSERT INTO match_goals (fixture_id, scorer_id, club_id, minute, type)
SELECT s.fixture_id, s.player_id, s.club_id, 8 + n.n * 23 + (s.player_id % 11), 'NORMAL'
FROM player_match_stats s
JOIN fixtures f ON f.id = s.fixture_id AND f.season = '2025/26'
JOIN (SELECT 0 AS n UNION ALL SELECT 1 UNION ALL SELECT 2) n ON n.n < s.goals;

-- a goalkeeper award of that season (the top scorer award of 2025/26 already exists in the demo data)
INSERT INTO player_awards (player_id, award, season, month, club_id, given_by)
SELECT s.player_id, 'BEST_GOALKEEPER', '2025/26', NULL, s.club_id, @admin
FROM player_match_stats s JOIN fixtures f ON f.id = s.fixture_id AND f.season = '2025/26'
JOIN players p ON p.id = s.player_id AND p.position = 'GK'
GROUP BY s.player_id, s.club_id
ORDER BY SUM(s.clean_sheet) DESC, AVG(s.calculated_rating) DESC, s.player_id
LIMIT 1;
