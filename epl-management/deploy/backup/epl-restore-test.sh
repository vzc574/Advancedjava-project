#!/bin/bash
# =====================================================================
#  EPL Management - RESTORE TEST (monthly cron): a backup is only good if it can be restored.
#  Loads the NEWEST backup into a temporary database epl_restore_test (the live database is not touched),
#  compares the tables and the Flyway version with the live database, checks the uploads archive, drops the copy.
#  Exit code 0 = the backup can be restored.
# =====================================================================
set -euo pipefail
CONFIG="${1:-/etc/epl/backup.env}"
# shellcheck disable=SC1090
source "$CONFIG"
MYSQL_ROOT_CMD="${MYSQL_ROOT_CMD:?MYSQL_ROOT_CMD required}"
LIVE="${DB_NAME:-epl_management}"
TEST_DB=epl_restore_test
log() { echo "$(date '+%F %T') restore-test: $*"; }
fail() { log "FAILED: $*"; [ -n "${ALERT_EMAIL:-}" ] && command -v mail >/dev/null && echo "$*" | mail -s "EPL restore test FAILED on $(hostname)" "$ALERT_EMAIL"; $MYSQL_ROOT_CMD -e "DROP DATABASE IF EXISTS $TEST_DB" >/dev/null 2>&1 || true; exit 1; }

DB_FILE=$(ls -1t "$BACKUP_DIR"/daily/epl-db-*.sql.gz 2>/dev/null | head -1)
[ -n "$DB_FILE" ] || fail "no backup found in $BACKUP_DIR/daily"
STAMP=$(basename "$DB_FILE" .sql.gz); STAMP=${STAMP#epl-db-}
UP_FILE="$BACKUP_DIR/daily/epl-uploads-$STAMP.tar.gz"
log "testing $DB_FILE"

( cd "$BACKUP_DIR/daily" && sha256sum -c --quiet "epl-$STAMP.sha256" ) || fail "checksum"
$MYSQL_ROOT_CMD -e "DROP DATABASE IF EXISTS $TEST_DB; CREATE DATABASE $TEST_DB CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci"
# without DEFINER: the views of the copy run as root (their definer epl_migrator has rights on the live database only)
{ echo "SET NAMES utf8mb4; USE $TEST_DB;"; zcat "$DB_FILE" | sed -E 's/DEFINER=`[^`]+`@`[^`]+`//g'; } | $MYSQL_ROOT_CMD \
  || fail "the dump could not be loaded"

count() { $MYSQL_ROOT_CMD -N -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = '$1'"; }
version() { $MYSQL_ROOT_CMD -N -e "SELECT MAX(version) FROM $1.flyway_schema_history WHERE success = 1"; }
rows() { $MYSQL_ROOT_CMD -N -e "SELECT COUNT(*) FROM $1.$2"; }
[ "$(count $TEST_DB)" = "$(count "$LIVE")" ] || fail "tables: backup $(count $TEST_DB), live $(count "$LIVE")"
[ "$(version $TEST_DB)" = "$(version "$LIVE")" ] || fail "Flyway version: backup $(version $TEST_DB), live $(version "$LIVE")"
for t in users clubs players audit_log incomes expenses; do
  b=$(rows $TEST_DB $t); l=$(rows "$LIVE" $t)
  [ "$b" -le "$l" ] || fail "$t has more rows in the backup ($b) than live ($l)"
  log "  $t: backup $b rows, live $l rows"
done
$MYSQL_ROOT_CMD -e "SELECT COUNT(*) INTO @n FROM $TEST_DB.v_standings" >/dev/null || fail "views do not work in the copy"
if [ -f "$UP_FILE" ]; then
  n=$(tar -tzf "$UP_FILE" | grep -vc '/$' || true)
  log "  uploads archive: $n files"
fi
$MYSQL_ROOT_CMD -e "DROP DATABASE $TEST_DB"
log "OK: backup $STAMP can be restored ($(count "$LIVE") tables, Flyway $(version "$LIVE"))"
