#!/bin/bash
# setup-maint v23: PATCH ONLY — two literal constants, verify, roll back on failure.
#
# MAX_WAITERS     300  -> 40
# CALL_POLL_STEP  0.25 -> 1.0
#
# Order: backup -> literal replace (both or nothing) -> py_compile -> restart ->
#        10 health tries, 3s apart -> restore + restart again if unhealthy.
# Prints PATCH_OK or PATCH_ROLLBACK / PATCH_FAIL. Touches nothing else.
set -u

APP=/home/et/rafiq-server
TARGET=$APP/server.py
PORT=8088
STAMP=$(date +%Y%m%d-%H%M%S)
BAK=$TARGET.bak-$STAMP

say() { echo "[$(date -u +%H:%M:%S)] $*"; }

health_code() {
  curl -s -m 5 -o /tmp/rafiq-maint-health.json -w '%{http_code}' "http://127.0.0.1:$PORT/health" 2>/dev/null || echo 000
}

wait_healthy() {
  # 10 tries, 3 seconds apart
  local i code
  for i in $(seq 1 10); do
    sleep 3
    code=$(health_code)
    say "health try $i -> $code"
    if [ "$code" = "200" ]; then
      return 0
    fi
  done
  return 1
}

say "== setup-maint v23 start: user=$(id -un) sha=${RAFIQ_SETUP_SHA:0:10} =="

[ -f "$TARGET" ] || { say "PATCH_FAIL server.py not found at $TARGET"; exit 1; }
SIZE_BEFORE=$(stat -c %s "$TARGET" 2>/dev/null || echo 0)
say "target=$TARGET size_before=$SIZE_BEFORE"

# 1) backup
if ! cp -p "$TARGET" "$BAK"; then
  say "PATCH_FAIL backup"
  exit 1
fi
say "backup=$BAK size=$(stat -c %s "$BAK")"

# 2) literal replacement — validate both first, write only if both are found exactly once
python3 - "$TARGET" <<'PY'
import sys

path = sys.argv[1]
text = open(path, encoding="utf-8").read()
pairs = [("MAX_WAITERS = 300", "MAX_WAITERS = 40"),
         ("CALL_POLL_STEP = 0.25", "CALL_POLL_STEP = 1.0")]

for old, new in pairs:
    count = text.count(old)
    if count != 1:
        print("PATCH_FAIL literal %r found %d times (need exactly 1) — nothing changed" % (old, count))
        sys.exit(2)

for old, new in pairs:
    text = text.replace(old, new)

open(path, "w", encoding="utf-8").write(text)
for old, new in pairs:
    print("replaced: %s  ->  %s" % (old, new))
PY
RC=$?
if [ "$RC" -ne 0 ]; then
  say "PATCH_FAIL replace rc=$RC (server.py untouched)"
  exit 1
fi
say "size_after_replace=$(stat -c %s "$TARGET")"

# 3) syntax check
if ! python3 -m py_compile "$TARGET"; then
  say "PATCH_FAIL py_compile — restoring backup, no restart"
  cp -p "$BAK" "$TARGET" && say "restored=$TARGET"
  exit 1
fi
say "py_compile ok"

# 4) restart
if ! sudo -n systemctl restart mutaalim-storage; then
  say "PATCH_FAIL restart — restoring backup and restarting again"
  cp -p "$BAK" "$TARGET"
  sudo -n systemctl restart mutaalim-storage || say "rollback restart also failed"
  say "PATCH_ROLLBACK reason=restart_failed backup=$BAK"
  exit 1
fi
say "restarted mutaalim-storage"

# 5) verify
if wait_healthy; then
  say "PATCH_OK backup=$BAK size_before=$SIZE_BEFORE size_after=$(stat -c %s "$TARGET")"
  head -c 300 /tmp/rafiq-maint-health.json 2>/dev/null; echo
  exit 0
fi

# 6) roll back
say "health failed after patch — rolling back"
cp -p "$BAK" "$TARGET" && say "restored=$TARGET"
python3 -m py_compile "$TARGET" || say "warning: restored file does not compile"
sudo -n systemctl restart mutaalim-storage || say "rollback restart failed"
if wait_healthy; then
  say "PATCH_ROLLBACK reason=health_failed backup=$BAK"
  exit 1
fi

say "PATCH_ROLLBACK reason=health_failed_and_rollback_unhealthy backup=$BAK"
exit 1
