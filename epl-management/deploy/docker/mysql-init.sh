#!/bin/bash
# =====================================================================
#  Runs ONCE when the MySQL container starts with an EMPTY data volume (docker-entrypoint-initdb.d).
#  Same users as db/create_database.sql, but for host '%' (the application runs in another container).
#  The tables are created by Flyway when the application starts.
# =====================================================================
set -euo pipefail
mysql -uroot -p"${MYSQL_ROOT_PASSWORD}" <<SQL
CREATE DATABASE IF NOT EXISTS epl_management CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER IF NOT EXISTS 'epl_migrator'@'%' IDENTIFIED BY '${FLYWAY_PASSWORD}';
GRANT ALL PRIVILEGES ON epl_management.* TO 'epl_migrator'@'%' WITH GRANT OPTION;
CREATE USER IF NOT EXISTS 'epl_app'@'%' IDENTIFIED BY '${DB_PASSWORD}';
CREATE USER IF NOT EXISTS 'epl_backup'@'%' IDENTIFIED BY '${BACKUP_DB_PASSWORD}';
GRANT SELECT, SHOW VIEW, TRIGGER, EVENT, LOCK TABLES ON epl_management.* TO 'epl_backup'@'%';
GRANT PROCESS ON *.* TO 'epl_backup'@'%';
SQL
echo "epl: users epl_migrator, epl_app, epl_backup created"
