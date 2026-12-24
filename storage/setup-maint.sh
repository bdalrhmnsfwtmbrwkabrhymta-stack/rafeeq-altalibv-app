#!/bin/bash
# setup-maint v6: read the watchdog self-test result and disarm the cron line
set -u
R="$HOME/rafiq-server"
echo "===== self-test result ====="
cat /tmp/wd-selftest.txt 2>/dev/null || echo "(no result file yet)"
echo "===== service ====="
systemctl is-active mutaalim-storage
systemctl show mutaalim-storage -p ActiveEnterTimestamp -p NRestarts 2>&1
echo "===== health ====="
curl -s -m 8 http://127.0.0.1:$(python3 - <<'PY'
import json, os
cfg = os.path.expanduser("~/rafiq-server/config.json")
try:
    print(json.load(open(cfg)).get("port") or 8080)
except Exception:
    print(8080)
PY
)/health | head -c 200
echo
echo "===== watchdog log tail ====="
tail -3 "$R/watchdog.log" 2>/dev/null
echo "===== disarm self-test ====="
( crontab -l 2>/dev/null | grep -v wd-selftest.py ) | crontab -
rm -f "$R/wd-selftest.py"
crontab -l 2>/dev/null | grep -E "watchdog|wd-selftest"
echo "MAINT6_DONE"
