-- =====================================================================
--  Flyway V11: digital ticketing (Stage 15A)
--  - role GATE: gate staff of a club, scan tickets at the stadium entrance
--  - fixtures.ticket_sales_open: the home club's director opens / closes the sale of a fixture
--  - ticket_categories: price and seats per fixture; sold is raised with a conditional UPDATE (never oversold)
--  - ticket_orders: one purchase (one category); PENDING_PAYMENT expires after 15 minutes
--  - tickets: one seat each, ticket_code = random 128 bit (hex); USED only once (conditional UPDATE)
--  - ticket_settlements: ticket revenue of a played fixture, once per fixture, INSERT ONLY
--  - settings: anti-scalping limits
--  The rights of the application user are in afterMigrateApplied.sql.
-- =====================================================================

ALTER TABLE users MODIFY role ENUM('PLAYER','MANAGER','DIRECTOR','ADMIN','GOVERNMENT','GATE') NOT NULL;

ALTER TABLE fixtures ADD COLUMN ticket_sales_open BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE ticket_categories (
    id          INT AUTO_INCREMENT PRIMARY KEY,
    fixture_id  INT NOT NULL,
    name        VARCHAR(40) NOT NULL,
    price       DECIMAL(10,2) NOT NULL,
    capacity    INT NOT NULL,
    sold        INT NOT NULL DEFAULT 0,
    created_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_ticket_categories_fixture FOREIGN KEY (fixture_id) REFERENCES fixtures(id),
    CONSTRAINT uq_ticket_categories_name UNIQUE (fixture_id, name),
    CONSTRAINT chk_ticket_categories_price CHECK (price > 0),
    CONSTRAINT chk_ticket_categories_sold CHECK (capacity > 0 AND sold >= 0 AND sold <= capacity)
);

CREATE TABLE ticket_orders (
    id                INT AUTO_INCREMENT PRIMARY KEY,
    order_code        VARCHAR(32) NOT NULL,
    fixture_id        INT NOT NULL,
    category_id       INT NOT NULL,
    buyer_name        VARCHAR(120) NOT NULL,
    buyer_phone       VARCHAR(13) NOT NULL,
    buyer_email       VARCHAR(120) NULL,
    quantity          INT NOT NULL,
    total             DECIMAL(12,2) NOT NULL,
    status            ENUM('PENDING_PAYMENT','PAID','EXPIRED','CANCELLED','REFUNDED') NOT NULL DEFAULT 'PENDING_PAYMENT',
    payment_method    VARCHAR(20) NOT NULL,
    payment_reference VARCHAR(80) NULL,
    confirmed_by      INT NULL,
    created_at        DATETIME NOT NULL,
    expires_at        DATETIME NOT NULL,
    paid_at           DATETIME NULL,
    CONSTRAINT uq_ticket_orders_code UNIQUE (order_code),
    CONSTRAINT fk_ticket_orders_fixture FOREIGN KEY (fixture_id) REFERENCES fixtures(id),
    CONSTRAINT fk_ticket_orders_category FOREIGN KEY (category_id) REFERENCES ticket_categories(id),
    CONSTRAINT fk_ticket_orders_confirmed_by FOREIGN KEY (confirmed_by) REFERENCES users(id),
    CONSTRAINT chk_ticket_orders_quantity CHECK (quantity > 0),
    CONSTRAINT chk_ticket_orders_total CHECK (total > 0),
    INDEX idx_ticket_orders_phone (fixture_id, buyer_phone),
    INDEX idx_ticket_orders_expiry (status, expires_at)
);

CREATE TABLE tickets (
    id          INT AUTO_INCREMENT PRIMARY KEY,
    order_id    INT NOT NULL,
    category_id INT NOT NULL,
    ticket_code VARCHAR(32) NOT NULL,
    status      ENUM('VALID','USED','CANCELLED') NOT NULL DEFAULT 'VALID',
    scanned_at  DATETIME NULL,
    scanned_by  INT NULL,
    gate        VARCHAR(30) NULL,
    CONSTRAINT uq_tickets_code UNIQUE (ticket_code),
    CONSTRAINT fk_tickets_order FOREIGN KEY (order_id) REFERENCES ticket_orders(id),
    CONSTRAINT fk_tickets_category FOREIGN KEY (category_id) REFERENCES ticket_categories(id),
    CONSTRAINT fk_tickets_scanned_by FOREIGN KEY (scanned_by) REFERENCES users(id)
);

CREATE TABLE ticket_settlements (
    id              INT AUTO_INCREMENT PRIMARY KEY,
    fixture_id      INT NOT NULL,
    gross_amount    DECIMAL(14,2) NOT NULL,
    stadium_share   DECIMAL(14,2) NOT NULL,
    net_amount      DECIMAL(14,2) NOT NULL,
    tickets_sold    INT NOT NULL,
    tickets_scanned INT NOT NULL,
    income_id       INT NULL,
    settled_by      INT NOT NULL,
    settled_at      DATETIME NOT NULL,
    CONSTRAINT uq_ticket_settlements_fixture UNIQUE (fixture_id),
    CONSTRAINT fk_ticket_settlements_fixture FOREIGN KEY (fixture_id) REFERENCES fixtures(id),
    CONSTRAINT fk_ticket_settlements_income FOREIGN KEY (income_id) REFERENCES incomes(id),
    CONSTRAINT fk_ticket_settlements_user FOREIGN KEY (settled_by) REFERENCES users(id),
    CONSTRAINT chk_ticket_settlements_amounts CHECK (gross_amount >= 0 AND stadium_share >= 0
        AND net_amount = gross_amount - stadium_share)
);

INSERT INTO system_settings (setting_key, setting_value) VALUES ('ticket_max_per_order', '6'), ('ticket_max_per_phone', '10');
