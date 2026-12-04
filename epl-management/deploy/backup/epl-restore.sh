#!/bin/bash
# =====================================================================
#  EPL Management - restore a backup (by hand, after a disaster or a wrong change)
#    sudo deploy/backup/epl-restore.sh /var/backups/epl/daily/epl-db-2026-12-03_0230.sql.gz \
#                                      [/var/backups/epl/daily/epl-uploads-2026-12-03_0230.tar.gz] [--yes]
#  1. checks the checksums, 2. stops the application (systemd), 3. replaces the database epl_management,
#  4. replaces the uploads (the old folder is kept as uploads.before-restore-<time>), 5. starts the application.
#  Settings: /etc/epl/backup.env (MYSQL_ROOT_CMD, UPLOAD_DIR, SERVICE_NAME). Variable CONFIG changes the file.
# =====================================================================
set -euo pipefail
CONFIG="${CONFIG:-/etc/epl/backup.env}"
# shellcheck disable=SC1090
source "$CONFIG"
DB_FILE="${1:?database backup file (.sql.gz) required}"
UP_FILE="${2:-}"
[ "$UP_FILE" = "--yes" ] && UP_FILE=""
TARGET_DB="${TARGET_DB:-${DB_NAME:-epl_management}}"
MYSQL_ROOT_CMD="${MYSQL_ROOT_CMD:-mysql -u root -p}"

log() { echo "$(date '+%F %T') restore: $*"; }

# checksums (written by epl-backup.sh)
SUM="$(dirname "$DB_FILE")/epl-$(basename "$DB_FILE" .sql.gz | sed 's/^epl-db-//').sha256"
if [ -f "$SUM" ]; then
  ( cd "$(dirname "$DB_FILE")" && sha256sum -c --ignore-missing "$(basename "$SUM")" ) || { log "checksum WRONG, stopped"; exit 1; }
fi
gzip -t "$DB_FILE"
[ -z "$UP_FILE" ] || tar -tzf "$UP_FILE" > /dev/null

if [[ " $* " != *" --yes "* ]]; then
  read -r -p "Replace database '$TARGET_DB'${UP_FILE:+ and the uploads in $UPLOAD_DIR} with this backup? Type YES: " answer
  [ "$answer" = "YES" ] || { log "cancelled"; exit 1; }
fi

STOPPED=no
if [ "$TARGET_DB" = "${DB_NAME:-epl_management}" ] && command -v systemctl >/dev/null && systemctl is-active --quiet "${SERVICE_NAME:-epl}"; then
  log "stopping ${SERVICE_NAME:-epl}"; systemctl stop "${SERVICE_NAME:-epl}"; STOPPED=yes
fi

log "database $DB_FILE -> $TARGET_DB"
echo "DROP DATABASE IF EXISTS \`$TARGET_DB\`; CREATE DATABASE \`$TARGET_DB\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;" | $MYSQL_ROOT_CMD
# the dump names no database: it is loaded into TARGET_DB
{ echo "SET NAMES utf8mb4; USE \`$TARGET_DB\`;"; zcat "$DB_FILE"; } | $MYSQL_ROOT_CMD

if [ -n "$UP_FILE" ]; then
  if [ -d "$UPLOAD_DIR" ]; then
    mv "$UPLOAD_DIR" "$UPLOAD_DIR.before-restore-$(date +%F_%H%M)"
  fi
  mkdir -p "$UPLOAD_DIR"
  tar -xzf "$UP_FILE" -C "$UPLOAD_DIR"
  id epl >/dev/null 2>&1 && chown -R epl:epl "$UPLOAD_DIR"
  log "uploads restored to $UPLOAD_DIR"
fi

if [ "$STOPPED" = yes ]; then
  log "starting ${SERVICE_NAME:-epl}"; systemctl start "${SERVICE_NAME:-epl}"
fi
log "done. Check: the application log, /actuator/health, a login, the latest audit log rows."
