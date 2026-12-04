-- =====================================================================
--  Ethiopian Premier League Management System
--  migration_v3.sql  (Stage 5) - income reversals, expense payment details, complaint resolution
--
--  Runs on the database after migration_v2.sql. Nothing is dropped, no data is lost.
--  Run ONCE as root:   mysql -u root -p epl_management < migration_v3.sql
--  A second run stops at the first statement with a "Duplicate ..." error and changes nothing
--  (a MySQL ALTER TABLE is all-or-nothing).
-- =====================================================================

USE epl_management;

-- ---------------------------------------------------------------------
-- 1. Income reversals
--    incomes is INSERT ONLY. A wrong income is never edited or deleted: a REVERSAL row is inserted
--    (same positive amount, is_reversal = TRUE, reverses_income_id = the wrong row, a reason).
--    Totals = normal incomes MINUS reversals.
-- ---------------------------------------------------------------------
ALTER TABLE incomes
    ADD COLUMN is_reversal        BOOLEAN      NOT NULL DEFAULT FALSE AFTER description,
    ADD COLUMN reverses_income_id INT          NULL AFTER is_reversal,
    ADD COLUMN reversal_reason    VARCHAR(255) NULL AFTER reverses_income_id,
    ADD CONSTRAINT fk_incomes_reverses FOREIGN KEY (reverses_income_id) REFERENCES incomes(id),
    -- an income can be reversed only ONCE (several NULLs are allowed by a UNIQUE key)
    ADD CONSTRAINT uq_incomes_reverses UNIQUE (reverses_income_id),
    -- a reversal row must point to a row and give a reason; a normal row must not
    ADD CONSTRAINT chk_incomes_reversal CHECK (
        (is_reversal = FALSE AND reverses_income_id IS NULL AND reversal_reason IS NULL)
        OR (is_reversal = TRUE AND reverses_income_id IS NOT NULL AND reversal_reason IS NOT NULL));

-- ---------------------------------------------------------------------
-- 2. Expenses: receipt file, rejection reason, payment details
-- ---------------------------------------------------------------------
ALTER TABLE expenses
    ADD COLUMN receipt_url       VARCHAR(255) NULL AFTER receipt_no,   -- key of the file in uploads/private
    ADD COLUMN rejection_reason  VARCHAR(255) NULL AFTER decision_date,
    ADD COLUMN payment_reference VARCHAR(80)  NULL AFTER rejection_reason,
    ADD COLUMN paid_date         DATE         NULL AFTER payment_reference;
-- "reject needs a reason" and "paid needs a reference and date" are checked in ExpenseService
-- (no CHECK here, because the older sample rows of schema.sql have no reason / paid date).

-- ---------------------------------------------------------------------
-- 3. Complaints: how and when they were resolved
-- ---------------------------------------------------------------------
ALTER TABLE complaints
    ADD COLUMN resolution_note VARCHAR(255) NULL AFTER status,
    ADD COLUMN resolved_at     TIMESTAMP    NULL AFTER resolved_by;

-- ---------------------------------------------------------------------
-- 4. v_club_finance: total_income = normal incomes MINUS reversals
-- ---------------------------------------------------------------------
CREATE OR REPLACE VIEW v_club_finance AS
SELECT c.id AS club_id, c.name AS club_name,
       COALESCE((SELECT SUM(amount) FROM government_funding g WHERE g.club_id = c.id), 0) AS government_funding,
       COALESCE((SELECT SUM(CASE WHEN i.is_reversal THEN -i.amount ELSE i.amount END)
                 FROM incomes i WHERE i.club_id = c.id), 0)                              AS total_income,
       COALESCE((SELECT SUM(amount) FROM expenses e WHERE e.club_id = c.id
                 AND e.status IN ('APPROVED','PAID')), 0)                                AS total_expenses,
       COALESCE((SELECT COUNT(*) FROM expenses e WHERE e.club_id = c.id
                 AND e.status = 'PENDING'), 0)                                           AS pending_approvals
FROM clubs c;

-- ---------------------------------------------------------------------
-- 5. Permissions: nothing new is needed.
--    incomes stays INSERT ONLY (reversals are inserts). expenses, complaints and wage_payments
--    already have UPDATE (schema.sql). The payroll uses INSERT IGNORE on wage_payments (INSERT right).
-- ---------------------------------------------------------------------
