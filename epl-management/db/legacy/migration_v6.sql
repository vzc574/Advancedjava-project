-- =====================================================================
--  Ethiopian Premier League Management System
--  migration_v6.sql  (Stage 9) - travel quotes, per diems for players, inventory movements, trip expenses
--
--  Runs on the database after migration_v5.sql. Nothing is dropped, no data is lost.
--  Run ONCE as root:   mysql -u root -p epl_management < migration_v6.sql
--  A second run stops at the first statement with a "Duplicate ..." error and changes nothing.
-- =====================================================================

USE epl_management;

-- ---------------------------------------------------------------------
-- 1. Hotel and transport QUOTES: several per trip, one is selected; actual cost + receipt after the trip
-- ---------------------------------------------------------------------
ALTER TABLE hotel_bookings
    ADD COLUMN is_selected BOOLEAN NOT NULL DEFAULT FALSE AFTER cost,
    ADD COLUMN quote_note  VARCHAR(255) NULL AFTER is_selected,
    ADD COLUMN actual_cost DECIMAL(12,2) NULL AFTER quote_note,
    ADD COLUMN receipt_url VARCHAR(255) NULL AFTER receipt_no,           -- key of the receipt file (uploads/private)
    ADD CONSTRAINT chk_hotel_cost CHECK (cost >= 0 AND nights > 0 AND rooms > 0);

ALTER TABLE transport_bookings
    ADD COLUMN is_selected BOOLEAN NOT NULL DEFAULT FALSE AFTER cost,
    ADD COLUMN quote_note  VARCHAR(255) NULL AFTER is_selected,
    ADD COLUMN actual_cost DECIMAL(12,2) NULL AFTER quote_note,
    ADD COLUMN receipt_url VARCHAR(255) NULL AFTER receipt_no,
    ADD CONSTRAINT chk_transport_cost CHECK (cost >= 0);

-- ---------------------------------------------------------------------
-- 2. Trips: justification for not taking the cheapest quote, totals, completion
-- ---------------------------------------------------------------------
ALTER TABLE trips
    ADD COLUMN selection_justification VARCHAR(255) NULL AFTER status,
    ADD COLUMN rejection_reason        VARCHAR(255) NULL AFTER selection_justification,
    ADD COLUMN planned_total           DECIMAL(14,2) NULL AFTER rejection_reason,
    ADD COLUMN actual_total            DECIMAL(14,2) NULL AFTER planned_total,
    ADD COLUMN travelling_count        INT NULL AFTER actual_total,
    ADD COLUMN completion_note         VARCHAR(255) NULL AFTER travelling_count,   -- required explanation when over budget
    ADD CONSTRAINT chk_trip_dates CHECK (return_date >= departure_date);

-- ---------------------------------------------------------------------
-- 3. Per diems: for a player OR a staff user (exactly one of the two)
-- ---------------------------------------------------------------------
ALTER TABLE per_diems
    MODIFY COLUMN user_id INT NULL,
    ADD COLUMN player_id INT NULL AFTER user_id,
    ADD CONSTRAINT fk_per_diems_player FOREIGN KEY (player_id) REFERENCES players(id),
    ADD CONSTRAINT uq_per_diems_player UNIQUE (trip_id, player_id),
    ADD CONSTRAINT chk_per_diems_person CHECK ((user_id IS NULL) <> (player_id IS NULL));

-- ---------------------------------------------------------------------
-- 4. Stock movements: items can be issued to players; reason (LOST, stock check); link to the purchase
-- ---------------------------------------------------------------------
ALTER TABLE stock_movements
    ADD COLUMN issued_to_player_id INT NULL AFTER issued_to,
    ADD COLUMN reason              VARCHAR(255) NULL AFTER note,
    ADD COLUMN expense_id          INT NULL AFTER reason,               -- IN: the paid EQUIPMENT expense it came from
    ADD CONSTRAINT fk_stock_player  FOREIGN KEY (issued_to_player_id) REFERENCES players(id),
    ADD CONSTRAINT fk_stock_expense FOREIGN KEY (expense_id) REFERENCES expenses(id),
    ADD CONSTRAINT chk_stock_quantity CHECK (quantity > 0);

-- ---------------------------------------------------------------------
-- 5. Expenses created by an approved trip point to it
-- ---------------------------------------------------------------------
ALTER TABLE expenses
    ADD COLUMN trip_id INT NULL AFTER club_id,
    ADD CONSTRAINT fk_expenses_trip FOREIGN KEY (trip_id) REFERENCES trips(id);

CREATE INDEX idx_stock_item_date ON stock_movements(item_id, date);
CREATE INDEX idx_trips_club_status ON trips(club_id, status);

-- ---------------------------------------------------------------------
-- 6. Sample inventory for club 1 (Saint George) so the inventory page has something to show.
-- ---------------------------------------------------------------------
INSERT INTO inventory_items (club_id, item_name, category, quantity, min_quantity) VALUES
(1, 'Match balls (size 5)',     'BALLS',    18, 20),
(1, 'Home shirts',              'KITS',     40, 25),
(1, 'Training bibs',            'TRAINING', 30, 15),
(1, 'First aid kit',            'MEDICAL',   2,  4),
(1, 'Football boots (size 42)', 'BOOTS',     6,  2);

-- ---------------------------------------------------------------------
-- 7. Permissions: nothing new. trips, hotel_bookings, transport_bookings, per_diems, inventory_items already
--    have UPDATE; meal_plans UPDATE and DELETE; stock_movements stays INSERT ONLY.
-- ---------------------------------------------------------------------
