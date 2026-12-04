-- =====================================================================
--  Ethiopian Premier League Management System
--  migration_v4.sql  (Stage 7) - news for the public home page
--
--  Runs on the database after migration_v3.sql. Nothing is dropped, no data is lost.
--  Run ONCE as root:   mysql -u root -p epl_management < migration_v4.sql
--  A second run stops at the first statement ("Table 'news' already exists") and changes nothing.
-- =====================================================================

USE epl_management;

CREATE TABLE news (
    id            INT AUTO_INCREMENT PRIMARY KEY,
    title         VARCHAR(150) NOT NULL,
    summary       VARCHAR(300) NOT NULL,
    body          TEXT NULL,                               -- plain text; shown escaped, never as HTML
    image_url     VARCHAR(255) NULL,                       -- /uploads/news/....jpg (ImageStorageService)
    club_id       INT NULL,                                -- NULL = news about the whole league
    status        ENUM('DRAFT','PUBLISHED') NOT NULL DEFAULT 'DRAFT',
    published_at  DATETIME NULL,
    author_id     INT NOT NULL,
    created_at    TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (club_id)   REFERENCES clubs(id),
    FOREIGN KEY (author_id) REFERENCES users(id),
    CHECK (status = 'DRAFT' OR published_at IS NOT NULL)   -- published news always has a date
);

CREATE INDEX idx_news_published ON news(status, published_at);

-- news is edited and deleted by the league admin
GRANT SELECT, INSERT, UPDATE, DELETE ON epl_management.news TO 'epl_app'@'localhost';
FLUSH PRIVILEGES;

-- ---------------------------------------------------------------------
-- Sample data (user 1 = admin)
-- ---------------------------------------------------------------------
INSERT INTO news (title, summary, body, club_id, status, published_at, author_id) VALUES
('Season 2026/27 is under way',
 'Sixteen clubs, thirty match weeks and a new transparency portal: the new Ethiopian Premier League season has started.',
 'The 2026/27 season kicked off in October.\nEvery club now publishes its income and spending totals on the transparency page.\n\nFixtures and the league table are updated after every match week.',
 NULL, 'PUBLISHED', '2026-10-01 09:00:00', 1),
('Saint George top the table after week 2',
 'Two wins out of two: Saint George lead the league after a 3-1 away win in Gondar.',
 'Abel Tesfaye scored twice in Gondar and leads the scoring chart with four goals.\nDawit Bekele added a goal and two assists in the first two weeks.',
 1, 'PUBLISHED', '2026-11-09 18:30:00', 1),
('Clubs must pay wages by the end of each month',
 'From this season the league checks every month that players are paid on time. Players can report unpaid wages directly.',
 'Wages that are not paid by the last day of the month are marked as late.\nPlayers who are not paid for two months or more can send a complaint to the league from their own account.',
 NULL, 'PUBLISHED', '2026-11-20 10:00:00', 1);

-- ---------------------------------------------------------------------
-- SAMPLE fixtures in the future, so "next match" and "next fixtures" have something to show.
-- Delete these rows if you load the real fixture list:
--   DELETE FROM fixtures WHERE season = '2026/27' AND week IN (3, 4) AND status = 'SCHEDULED';
-- ---------------------------------------------------------------------
INSERT INTO fixtures (season, week, home_club_id, away_club_id, stadium_id, match_date, status) VALUES
('2026/27', 3, 2, 1, 1, '2026-12-13 16:00:00', 'SCHEDULED'),
('2026/27', 3, 5, 3, 3, '2026-12-13 19:00:00', 'SCHEDULED'),
('2026/27', 4, 1, 3, 1, '2026-12-20 16:00:00', 'SCHEDULED'),
('2026/27', 4, 4, 2, 4, '2026-12-20 19:00:00', 'SCHEDULED');
