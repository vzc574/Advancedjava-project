-- =====================================================================
--  Ethiopian Premier League Management System
--  migration_v7.sql  (Stage 10) - transfer windows, transfer workflow, auction settings, transfer expenses
--
--  Runs on the database after migration_v6.sql. Nothing is dropped, no data is lost.
--  Run ONCE as root:   mysql -u root -p epl_management < migration_v7.sql
--  A second run stops at the first statement with a "Table already exists" error and changes nothing.
-- =====================================================================

USE epl_management;

-- ---------------------------------------------------------------------
-- 1. Transfer windows: listings, bids and approvals are only allowed while a window is open
-- ---------------------------------------------------------------------
CREATE TABLE transfer_windows (
    id          INT AUTO_INCREMENT PRIMARY KEY,
    season      VARCHAR(9)   NOT NULL,                 -- e.g. 2026/27
    name        VARCHAR(80)  NOT NULL,                 -- e.g. Summer window
    start_date  DATE         NOT NULL,
    end_date    DATE         NOT NULL,                 -- the window is open until the END of this day
    created_by  INT          NOT NULL,
    created_at  TIMESTAMP    DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (created_by) REFERENCES users(id),
    CHECK (end_date > start_date)
);
CREATE INDEX idx_windows_dates ON transfer_windows(start_date, end_date);

-- ---------------------------------------------------------------------
-- 2. Transfers: the full workflow
--    AWAITING_SELLER (direct offer for a player under contract) -> AWAITING_PLAYER -> PENDING (league) -> APPROVED
--    REJECTED (by the seller, the player or the league), CANCELLED (by the buyer)
--    The existing rows (PENDING / APPROVED / REJECTED) stay valid.
-- ---------------------------------------------------------------------
ALTER TABLE transfers
    MODIFY COLUMN status ENUM('AWAITING_SELLER','AWAITING_PLAYER','PENDING','APPROVED','REJECTED','CANCELLED')
        NOT NULL DEFAULT 'PENDING',
    ADD COLUMN proposed_monthly_wage   DECIMAL(12,2) NULL AFTER agent_commission,
    ADD COLUMN proposed_start_date     DATE          NULL AFTER proposed_monthly_wage,
    ADD COLUMN proposed_end_date       DATE          NULL AFTER proposed_start_date,
    ADD COLUMN proposed_release_clause DECIMAL(14,2) NULL AFTER proposed_end_date,
    ADD COLUMN player_decision  ENUM('PENDING','ACCEPTED','REJECTED') NOT NULL DEFAULT 'PENDING' AFTER status,
    ADD COLUMN seller_decision  ENUM('NOT_NEEDED','PENDING','ACCEPTED','REJECTED') NOT NULL DEFAULT 'NOT_NEEDED' AFTER player_decision,
    ADD COLUMN player_decision_note VARCHAR(255) NULL AFTER seller_decision,   -- admin decided for a player without account
    ADD COLUMN rejection_reason VARCHAR(255) NULL AFTER player_decision_note,
    ADD COLUMN fee_explanation  VARCHAR(255) NULL AFTER rejection_reason,       -- required: fee 0 for a player under contract
    ADD COLUMN requested_by     INT NULL AFTER fee_explanation,                 -- buying club user (winning bid / offer)
    ADD COLUMN created_at       TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    ADD CONSTRAINT fk_transfers_requested_by FOREIGN KEY (requested_by) REFERENCES users(id),
    ADD CONSTRAINT uq_transfers_listing UNIQUE (listing_id),                    -- one auction -> at most ONE transfer
    ADD CONSTRAINT chk_transfers_money CHECK (fee >= 0 AND agent_commission >= 0),
    ADD CONSTRAINT chk_transfers_dates CHECK (proposed_end_date IS NULL OR proposed_end_date > proposed_start_date),
    ADD CONSTRAINT chk_transfers_clubs CHECK (from_club_id IS NULL OR from_club_id <> to_club_id);

CREATE INDEX idx_transfers_status ON transfers(status);

-- ---------------------------------------------------------------------
-- 3. Expenses: two new categories (all old values kept, in the same order)
-- ---------------------------------------------------------------------
ALTER TABLE expenses
    MODIFY COLUMN category ENUM('WAGES','TRAVEL','HOTEL','TRANSPORT','NUTRITION','EQUIPMENT','STADIUM','MEDICAL','ADMIN',
        'OTHER','TRANSFER','AGENT_FEE') NOT NULL;

-- ---------------------------------------------------------------------
-- 4. Listings: minimum increment per auction, reason when the seller cancels
-- ---------------------------------------------------------------------
ALTER TABLE transfer_listings
    ADD COLUMN min_increment    DECIMAL(12,2) NOT NULL DEFAULT 10000.00 AFTER starting_price,
    ADD COLUMN cancelled_reason VARCHAR(255)  NULL AFTER status,
    ADD CONSTRAINT chk_listing_money CHECK (starting_price > 0 AND min_increment > 0);

CREATE INDEX idx_listings_status_end ON transfer_listings(status, end_time);
CREATE INDEX idx_bids_listing_amount ON bids(listing_id, amount);

-- ---------------------------------------------------------------------
-- 5. Sample data for testing with two clubs (password 1234, the same hash as the other demo users)
--    director2 = Ethiopian Coffee, director3 = Bahir Dar Kenema, player5 = Surafel Haile (Ethiopian Coffee)
-- ---------------------------------------------------------------------
INSERT INTO users (username, password_hash, full_name, role, club_id, player_id)
SELECT 'director2', password_hash, 'Coffee Director', 'DIRECTOR', 2, NULL FROM users WHERE username = 'director1';
INSERT INTO users (username, password_hash, full_name, role, club_id, player_id)
SELECT 'director3', password_hash, 'Kenema Director', 'DIRECTOR', 3, NULL FROM users WHERE username = 'director1';
INSERT INTO users (username, password_hash, full_name, role, club_id, player_id)
SELECT 'player5', password_hash, 'Surafel Haile', 'PLAYER', 2, 5 FROM users WHERE username = 'director1';

-- The government funding of clubs 2 and 3 was never booked as income (club 1's was), so they had no money to bid with.
INSERT INTO incomes (club_id, source, amount, date, reference, description, recorded_by)
SELECT g.club_id, 'GOVERNMENT', g.amount, g.date, CONCAT('GOV-', g.budget_year), g.purpose, g.recorded_by
FROM government_funding g
WHERE g.club_id IN (2, 3)
  AND NOT EXISTS (SELECT 1 FROM incomes i WHERE i.club_id = g.club_id AND i.source = 'GOVERNMENT');

-- Windows of the season (the winter window covers the testing period)
INSERT INTO transfer_windows (season, name, start_date, end_date, created_by) VALUES
('2026/27', 'Summer window', '2026-07-01', '2026-09-30', 1),
('2026/27', 'Winter window', '2026-11-15', '2027-01-31', 1);

-- The old sample auction (listing 1) gets the default increment from the column default.

-- ---------------------------------------------------------------------
-- 6. The "system" user: the auction scheduler writes its audit rows as this user.
--    It cannot log in (inactive, no valid BCrypt hash). Its id is app.system-user-id (999).
--    Inserted AFTER the demo users so they keep small ids; new users created later get ids from 1000.
-- ---------------------------------------------------------------------
INSERT INTO users (id, username, password_hash, full_name, role, club_id, player_id, active)
VALUES (999, 'system', 'NO-LOGIN', 'System (scheduler)', 'ADMIN', NULL, NULL, FALSE);

-- ---------------------------------------------------------------------
-- 7. Permissions
--    transfer_windows: SELECT and INSERT only (written explicitly, although epl_management.* from schema.sql already
--    covers them). Windows are never changed or deleted by the application.
--    agents: are never deleted (suspend / reactivate) -> DELETE is taken away.
--    bids stays INSERT ONLY. transfers and transfer_listings already have UPDATE.
-- ---------------------------------------------------------------------
GRANT SELECT, INSERT ON epl_management.transfer_windows TO 'epl_app'@'localhost';
REVOKE DELETE ON epl_management.agents FROM 'epl_app'@'localhost';
FLUSH PRIVILEGES;
