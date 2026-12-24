#!/bin/bash
# setup-maint v17: find where the server logs admin requests and show the recent ones
set -u
R="$HOME/rafiq-server"
echo "===== log files ====="
ls -lh "$R"/*.log 2>/dev/null | tail -8
echo "===== journal access ====="
sudo -n journalctl -n 3 --no-pager 2>&1 | tail -3
echo "===== admin lines in server logs ====="
for f in "$R"/server.log "$R"/storage.log "$R"/rafiq.log "$R"/logs/server.log; do
  if [ -f "$f" ]; then echo "-- $f"; grep -aiE "admin/(login|set-secret)" "$f" | tail -25; fi
done
echo "===== files mentioning set-secret ====="
grep -rail "set-secret" "$R" 2>/dev/null | head -5
echo "MAINT17_DONE"
