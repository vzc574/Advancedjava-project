-- =====================================================================
--  Flyway V4: news
--  Generated from migration_v4.sql (Stage 12B). Structure and reference data only: the demo data is in
--  db/demo/V9_1__demo_data.sql (dev and test profiles), the database user and grants in db/grants.sql.
--  NEVER edit an applied migration: add V10__... for the next change.
-- =====================================================================

-- =====================================================================
--  Ethiopian Premier League Management System
--  migration_v4.sql  (Stage 7) - news for the public home page
--
-- =====================================================================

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
