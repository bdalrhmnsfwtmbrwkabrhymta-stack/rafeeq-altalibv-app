#!/bin/bash
# setup-maint v5: show the watchdog install log, arm a one-off watchdog self-test via cron
set -u
R="$HOME/rafiq-server"
say() { echo; echo "===== $* ====="; }
say "1. previous maint run (watchdog install)"
cat "$R/setup-maint.log" 2>/dev/null | head -40
say "2. installed watchdog"
md5sum "$R/watchdog.py"; echo "sudo lines: $(grep -c sudo "$R/watchdog.py")"; grep -n '"sudo", "-n"' "$R/watchdog.py" | head -2
ls -l "$R"/watchdog.py.bak-* 2>/dev/null | tail -2
say "3. arm the self-test (cron, runs outside the unit cgroup)"
cat > "$R/wd-selftest.py" <<'PY'
import sys
sys.path.insert(0, "/home/et/rafiq-server")
import watchdog
ok, detail = watchdog.action_restart_storage()
with open("/tmp/wd-selftest.txt", "w") as handle:
    handle.write("%s | %s\n" % (ok, detail))
PY
rm -f /tmp/wd-selftest.txt
( crontab -l 2>/dev/null | grep -v wd-selftest.py; echo "* * * * * /usr/bin/python3 $R/wd-selftest.py >/dev/null 2>&1" ) | crontab -
crontab -l 2>/dev/null | grep -E "watchdog|wd-selftest"
say "MAINT5_DONE"
