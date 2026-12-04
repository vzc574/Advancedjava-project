#!/bin/bash
# =====================================================================
#  EPL Management - health check (cron every 5 minutes)
#  GET /actuator/health must answer {"status":"UP"} within 10 seconds. After RESTART_AFTER failures in a row the
#  systemd service is restarted (Docker: "restart: unless-stopped" + the container HEALTHCHECK do this).
#  Writes to syslog (tag epl-health) and sends an e-mail if ALERT_EMAIL is set.
# =====================================================================
set -uo pipefail
CONFIG="${1:-/etc/epl/backup.env}"
# shellcheck disable=SC1090
[ -f "$CONFIG" ] && source "$CONFIG"
URL="${HEALTH_URL:-http://127.0.0.1:8080/actuator/health}"
STATE=/var/tmp/epl-health.failures
fails=$(cat "$STATE" 2>/dev/null || echo 0)

if curl -fsS --max-time 10 "$URL" | grep -q '"status":"UP"'; then
  if [ "$fails" -gt 0 ]; then
    logger -t epl-health "OK again after $fails failed check(s)"
    [ -n "${ALERT_EMAIL:-}" ] && command -v mail >/dev/null && echo "EPL is UP again" | mail -s "EPL UP on $(hostname)" "$ALERT_EMAIL"
  fi
  echo 0 > "$STATE"
  exit 0
fi

fails=$((fails + 1)); echo "$fails" > "$STATE"
logger -t epl-health "health check FAILED ($fails in a row): $URL"
if [ "$fails" = 1 ] && [ -n "${ALERT_EMAIL:-}" ] && command -v mail >/dev/null; then
  echo "GET $URL failed at $(date)" | mail -s "EPL DOWN on $(hostname)" "$ALERT_EMAIL"
fi
if [ -n "${RESTART_AFTER:-}" ] && [ "$fails" -ge "$RESTART_AFTER" ] && command -v systemctl >/dev/null \
   && systemctl list-unit-files "${SERVICE_NAME:-epl}.service" >/dev/null 2>&1; then
  logger -t epl-health "restarting ${SERVICE_NAME:-epl}"
  systemctl restart "${SERVICE_NAME:-epl}"
  echo 0 > "$STATE"
fi
exit 1
