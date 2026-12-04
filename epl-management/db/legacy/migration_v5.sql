-- =====================================================================
--  Ethiopian Premier League Management System
--  migration_v5.sql  (Stage 8) - commercial contracts, ad sales, TV rights, user management
--
--  Runs on the database after migration_v4.sql. Nothing is dropped, no data is lost.
--  Run ONCE as root:   mysql -u root -p epl_management < migration_v5.sql
--  A second run stops at the first statement with a "Duplicate ..." error and changes nothing.
-- =====================================================================

USE epl_management;

-- ---------------------------------------------------------------------
-- 1. Advertising: what an ad space was sold for, for how long, and the income of that sale
-- ---------------------------------------------------------------------
ALTER TABLE ad_spaces
    ADD COLUMN sold_price DECIMAL(12,2) NULL AFTER buyer,
    ADD COLUMN sold_from  DATE NULL AFTER sold_price,
    ADD COLUMN sold_until DATE NULL AFTER sold_from,
    ADD COLUMN income_id  INT NULL AFTER sold_until,          -- set when the buyer's payment is recorded (once per sale)
    ADD CONSTRAINT fk_ad_spaces_income FOREIGN KEY (income_id) REFERENCES incomes(id),
    ADD CONSTRAINT chk_ad_spaces_period CHECK (sold_until IS NULL OR sold_from IS NULL OR sold_until >= sold_from);

-- ---------------------------------------------------------------------
-- 2. Sponsorship contracts: ending a contract early (contracts are never deleted)
-- ---------------------------------------------------------------------
ALTER TABLE sponsorship_contracts
    ADD COLUMN ended_on   DATE NULL AFTER end_date,
    ADD COLUMN end_reason VARCHAR(255) NULL AFTER ended_on,
    ADD CONSTRAINT chk_contract_end CHECK (end_date > start_date),
    ADD CONSTRAINT chk_contract_ended CHECK (ended_on IS NULL OR end_reason IS NOT NULL);

-- ---------------------------------------------------------------------
-- 3. Commercial payments: the income row created when the money arrives (once)
-- ---------------------------------------------------------------------
ALTER TABLE commercial_payments
    ADD COLUMN income_id      INT NULL AFTER reference,
    ADD COLUMN is_cancelled   BOOLEAN NOT NULL DEFAULT FALSE AFTER income_id,  -- future payments of a contract ended early
    ADD COLUMN distributed_at DATETIME NULL AFTER is_cancelled,                -- league TV payments: when shared out
    ADD CONSTRAINT fk_commercial_payments_income FOREIGN KEY (income_id) REFERENCES incomes(id),
    ADD CONSTRAINT uq_commercial_payments_income UNIQUE (income_id);

-- ---------------------------------------------------------------------
-- 4. TV rights distribution: one row per club per league TV payment.
--    UNIQUE(payment_id, club_id) makes a second distribution of the same payment impossible.
-- ---------------------------------------------------------------------
CREATE TABLE tv_distributions (
    id                INT AUTO_INCREMENT PRIMARY KEY,
    payment_id        INT NOT NULL,
    club_id           INT NOT NULL,
    league_position   INT NOT NULL,
    equal_share       DECIMAL(14,2) NOT NULL,
    performance_share DECIMAL(14,2) NOT NULL,
    amount            DECIMAL(14,2) NOT NULL,
    income_id         INT NOT NULL,
    distributed_by    INT NOT NULL,
    created_at        TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (payment_id)     REFERENCES commercial_payments(id),
    FOREIGN KEY (club_id)        REFERENCES clubs(id),
    FOREIGN KEY (income_id)      REFERENCES incomes(id),
    FOREIGN KEY (distributed_by) REFERENCES users(id),
    UNIQUE (payment_id, club_id),
    CHECK (amount = equal_share + performance_share)
);

-- ---------------------------------------------------------------------
-- 5. Users: forced password change and last login
-- ---------------------------------------------------------------------
ALTER TABLE users
    ADD COLUMN must_change_password BOOLEAN NOT NULL DEFAULT FALSE AFTER active,
    ADD COLUMN last_login_at        TIMESTAMP NULL AFTER must_change_password;

-- ---------------------------------------------------------------------
-- 6. Audit log: two new actions (all old values kept, in the same order)
-- ---------------------------------------------------------------------
ALTER TABLE audit_log
    MODIFY COLUMN action ENUM('CREATE','UPDATE','DELETE','APPROVE','REJECT','LOGIN','LOGOUT','EXPORT','PASSWORD_RESET') NOT NULL;

-- ---------------------------------------------------------------------
-- 7. Permissions. SELECT/INSERT on every table (also tv_distributions) already come from schema.sql;
--    ad_spaces, sponsorship_contracts, commercial_payments and users already have UPDATE.
--    tv_distributions stays insert-only like incomes. No change needed.
-- ---------------------------------------------------------------------
