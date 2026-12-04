#!/bin/bash
# =====================================================================
#  EPL Management - nightly backup (cron, see deploy/backup/epl-cron)
#   1. database: mysqldump --single-transaction (consistent, no lock of the running application), gzip
#   2. uploads (photos, logos, receipts): tar.gz
#   3. checks both files, writes SHA-256 checksums
#   4. keeps KEEP_DAILY daily and KEEP_WEEKLY weekly backups, deletes older ones
#   5. copies everything to SECOND_LOCATION (other disk or other server)
#  Settings: /etc/epl/backup.env (or the file given as $1). Exit code 0 = OK.
# =====================================================================
set -euo pipefail
umask 077
CONFIG="${1:-/etc/epl/backup.env}"
# shellcheck disable=SC1090
source "$CONFIG"
: "${BACKUP_DIR:?}" "${MYSQL_DUMP_CMD:?}" "${DB_NAME:=epl_management}" "${KEEP_DAILY:=14}" "${KEEP_WEEKLY:=8}" "${WEEKLY_DAY:=7}"

log() { echo "$(date '+%F %T') backup: $*"; }
fail() { log "FAILED: $*"; [ -n "${ALERT_EMAIL:-}" ] && command -v mail >/dev/null && echo "$*" | mail -s "EPL backup FAILED on $(hostname)" "$ALERT_EMAIL"; exit 1; }
trap 'fail "line $LINENO"' ERR

STAMP=$(date +%F_%H%M)
DAILY="$BACKUP_DIR/daily"; WEEKLY="$BACKUP_DIR/weekly"
mkdir -p "$DAILY" "$WEEKLY"
DB_FILE="$DAILY/epl-db-$STAMP.sql.gz"
UP_FILE="$DAILY/epl-uploads-$STAMP.tar.gz"

log "database $DB_NAME -> $DB_FILE"
# --single-transaction: InnoDB snapshot, the application keeps working; --no-tablespaces: no PROCESS-only tablespace info
$MYSQL_DUMP_CMD --single-transaction --quick --routines --triggers --events --no-tablespaces \
  --set-gtid-purged=OFF --default-character-set=utf8mb4 --hex-blob "$DB_NAME" | gzip -9 > "$DB_FILE.part"
gzip -t "$DB_FILE.part" || fail "database dump is not a valid gzip file"
zcat "$DB_FILE.part" | tail -n 1 | grep -q "Dump completed" || fail "database dump is incomplete"
mv "$DB_FILE.part" "$DB_FILE"

if [ -n "${UPLOAD_DIR:-}" ] && [ -d "$UPLOAD_DIR" ]; then
  log "uploads $UPLOAD_DIR -> $UP_FILE"
  tar -czf "$UP_FILE.part" -C "$UPLOAD_DIR" .
  tar -tzf "$UP_FILE.part" > /dev/null || fail "uploads archive is damaged"
  mv "$UP_FILE.part" "$UP_FILE"
else
  log "uploads folder '${UPLOAD_DIR:-}' not found, skipped"
fi
( cd "$DAILY" && sha256sum "$(basename "$DB_FILE")" $( [ -f "$UP_FILE" ] && basename "$UP_FILE") > "epl-$STAMP.sha256" )

# weekly copy (hard link: no extra space)
if [ "$(date +%u)" = "$WEEKLY_DAY" ]; then
  for f in "$DAILY"/epl-*-"$STAMP".* "$DAILY/epl-$STAMP.sha256"; do
    [ -f "$f" ] && ln -f "$f" "$WEEKLY/$(basename "$f")"
  done
  log "kept as weekly backup"
fi

# retention: newest KEEP_DAILY / KEEP_WEEKLY backups (counted by their database file)
prune() {
  local dir=$1 keep=$2
  ls -1t "$dir"/epl-db-*.sql.gz 2>/dev/null | tail -n +"$((keep + 1))" | while read -r old; do
    s=$(basename "$old" .sql.gz); s=${s#epl-db-}
    rm -f "$dir/epl-db-$s.sql.gz" "$dir/epl-uploads-$s.tar.gz" "$dir/epl-$s.sha256"
    log "deleted old backup $dir ($s)"
  done
}
prune "$DAILY" "$KEEP_DAILY"
prune "$WEEKLY" "$KEEP_WEEKLY"

# second location: a mirror of BACKUP_DIR (same retention)
if [ -n "${SECOND_LOCATION:-}" ]; then
  if command -v rsync >/dev/null; then
    rsync -a --delete "$BACKUP_DIR/" "$SECOND_LOCATION/"
  elif [[ "$SECOND_LOCATION" == *:* ]]; then
    fail "SECOND_LOCATION $SECOND_LOCATION is another server: install rsync (apt install rsync)"
  else
    # local disk without rsync: build a fresh mirror, then swap it in (old backups disappear there too)
    rm -rf "$SECOND_LOCATION.new"
    mkdir -p "$SECOND_LOCATION.new"
    cp -a "$BACKUP_DIR/." "$SECOND_LOCATION.new/"
    rm -rf "$SECOND_LOCATION"
    mv "$SECOND_LOCATION.new" "$SECOND_LOCATION"
  fi
  log "copied to second location $SECOND_LOCATION"
else
  log "WARNING: no SECOND_LOCATION set - the backups are only on this server"
fi
log "OK ($(du -h "$DB_FILE" | cut -f1) database, $( [ -f "$UP_FILE" ] && du -h "$UP_FILE" | cut -f1 || echo 0) uploads)"
