-- =====================================================================
--  ONCE, as MySQL root, on a NEW server: the database and its three users. Flyway creates every table when the
--  application starts for the first time and then gives epl_app its rights (db/migration/afterMigrateApplied.sql).
--
--    mysql -u root -p \
--      -e "SET @app_pw='...', @migrator_pw='...', @backup_pw='...'; SOURCE db/create_database.sql;"
--
--  'localhost' = the application runs on the database server. Docker Compose uses '%' (docker/mysql-init.sh).
-- =====================================================================

CREATE DATABASE IF NOT EXISTS epl_management CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

-- Flyway (FLYWAY_USER): creates and changes tables, and gives the application user its rights.
SET @sql = CONCAT('CREATE USER IF NOT EXISTS ''epl_migrator''@''localhost'' IDENTIFIED BY ', QUOTE(@migrator_pw));
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;
GRANT ALL PRIVILEGES ON epl_management.* TO 'epl_migrator'@'localhost' WITH GRANT OPTION;

-- The application (DB_USERNAME): rights come from Flyway (insert-only finance tables).
SET @sql = CONCAT('CREATE USER IF NOT EXISTS ''epl_app''@''localhost'' IDENTIFIED BY ', QUOTE(@app_pw));
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;

-- Backups (deploy/backup/epl-backup.sh): read-only, enough for mysqldump --single-transaction.
SET @sql = CONCAT('CREATE USER IF NOT EXISTS ''epl_backup''@''localhost'' IDENTIFIED BY ', QUOTE(@backup_pw));
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;
GRANT SELECT, SHOW VIEW, TRIGGER, EVENT, LOCK TABLES ON epl_management.* TO 'epl_backup'@'localhost';
GRANT PROCESS ON *.* TO 'epl_backup'@'localhost';

-- Ethiopian time for NOW() / CURRENT_TIMESTAMP (also set default-time-zone in mysqld.cnf, see docs/DEPLOYMENT.md)
SET GLOBAL time_zone = '+03:00';
