#!/usr/bin/env bash
# setup-watchdog.sh - install the Rafiq server watchdog (no root needed).
# /admin/setup downloads this script and runs it with RAFIQ_SETUP_SHA=<commit sha>,
# so watchdog.py comes from that exact commit and not from a cached branch URL.
# Safe to re-run. Keeps a timestamped backup of the previous watchdog.py.
# Prints: WATCHDOG_OK | WATCHDOG_FAIL <reason>
set -u

APP=/home/et/rafiq-server
TARGET=$APP/watchdog.py
TMP=/tmp/rafiq-watchdog.py
MIN_SIZE=8000
REPO=bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app
SHA=${RAFIQ_SETUP_SHA:?missing}
URL=https://raw.githubusercontent.com/$REPO/$SHA/storage/watchdog.py
CRON_LINE="* * * * * /usr/bin/python3 $TARGET >/dev/null 2>&1"

say() { echo "[$(date -u +%H:%M:%S)] $*"; }
fail() { say "WATCHDOG_FAIL $*"; exit 0; }

say "== setup-watchdog start: user=$(id -un) uid=$(id -u) sha=${SHA:0:10} =="

# 1) download from the exact commit
say "downloading storage/watchdog.py from $SHA"
if ! curl -fsSL --retry 3 --connect-timeout 20 -o "$TMP" "$URL"; then
  fail "download"
fi
SIZE=$(stat -c %s "$TMP" 2>/dev/null || echo 0)
if [ "${SIZE:-0}" -le "$MIN_SIZE" ]; then
  fail "size $SIZE <= $MIN_SIZE"
fi
if ! python3 -c 'import ast,sys;ast.parse(open(sys.argv[1]).read())' "$TMP"; then
  fail "syntax"
fi
say "downloaded $SIZE bytes, syntax ok"

# 2) keep the old file, then install
if [ -f "$TARGET" ]; then
  BAK=$TARGET.bak.$(date +%Y%m%d-%H%M%S)
  cp -p "$TARGET" "$BAK" || fail "backup"
  say "backup: $BAK"
fi
install -m 755 "$TMP" "$TARGET" || fail "install"
say "installed $TARGET"

# 3) one cron line, no duplicates, other lines untouched
CURRENT=$(crontab -l 2>/dev/null || true)
if printf '%s\n' "$CURRENT" | grep -qF "$CRON_LINE"; then
  say "cron line already present"
else
  NEW="$CURRENT"
  NEW="${NEW}${NEW:+
}${CRON_LINE}"
  if printf '%s\n' "$NEW" | crontab - 2>/dev/null; then
    say "cron line installed (every minute)"
  else
    fail "could not install the cron line"
  fi
fi

# 4) run it once now and print the first check result
say "running the first check"
# explicit RAFIQ_HOME so the state lands where this script reads it below
RAFIQ_HOME="$APP" /usr/bin/python3 "$TARGET" || fail "first run failed"
STATE=$APP/watchdog-state.json
if [ ! -f "$STATE" ]; then
  fail "no state file after the first run"
fi
python3 - "$STATE" <<'PY'
import json, sys
state = json.load(open(sys.argv[1], encoding="utf-8"))
checks = state.get("checks") or {}
for name in sorted(checks):
    item = checks[name] or {}
    ok = item.get("ok")
    detail = item.get("detail", item.get("active", item.get("free_bytes", "")))
    print("check %-8s %-5s %s" % (name, "ok" if ok else "FAIL", detail))
print("actions %d | alerts %d" % (len(state.get("actions") or []), len(state.get("alerts") or [])))
PY
say "WATCHDOG_OK sha=$SHA size=$(stat -c %s "$TARGET")"
