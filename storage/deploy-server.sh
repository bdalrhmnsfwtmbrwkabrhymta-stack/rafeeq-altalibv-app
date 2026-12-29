#!/usr/bin/env bash
# deploy-server.sh -- deploy the room-quiz server patch + the consumption-report bot.
#
# What it does
#   1) downloads storage/server.py (room quiz patch) and checks its sha256
#   2) downloads storage/bot.py at commit 63ca3c77 (consumption report)
#   3) backs up, installs, restarts, waits for /health
#   4) on ANY failure after a file was replaced it ROLLS BACK to the backup,
#      restarts, re-checks /health, prints SERVER_ROLLED_BACK / BOT_ROLLED_BACK
#
# Idempotent: if the installed file already has the same sha256, the service is
# active and /health is ok, nothing is copied or restarted (already=1).
#
# Usage on the laptop:
#   bash deploy-server.sh
#   bash deploy-server.sh --force        # reinstall + restart even if unchanged
#
# Env overrides: RAFIQ_APP, RAFIQ_PORT, RAFIQ_BRANCH, RAFIQ_HEALTH_TIMEOUT,
#                RAFIQ_BOT_SHA, RAFIQ_SERVER_SHA256
#
# Output (ASCII only -- the laptop terminal reverses Arabic):
#   SERVER_OK sha=... size=... active=active health=ok quiz=yes already=0/1
#   BOT_OK    sha=... size=... active=active pid=... already=0/1
#   SERVER_ROLLED_BACK / BOT_ROLLED_BACK / ROLLBACK_FAILED / SERVER_FAIL / BOT_FAIL

set -uo pipefail

REPO="bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app"
BRANCH="${RAFIQ_BRANCH:-server-deploy}"
APP="${RAFIQ_APP:-/home/et/rafiq-server}"
PORT="${RAFIQ_PORT:-8088}"
STORAGE_UNIT="mutaalim-storage"
BOT_UNIT="mutaalim-bot"
HEALTH_TIMEOUT="${RAFIQ_HEALTH_TIMEOUT:-120}"

# sha256 of the exact server.py that was reviewed and tested. If the download
# does not match this, the script stops instead of deploying something else
# (raw.githubusercontent is CDN cached, so a branch URL can serve an old copy).
SERVER_SHA256="${RAFIQ_SERVER_SHA256:-a3429fe734e5c05d5609d09f05ff558566f5c9aeeea91a9a6d17550a14483d49}"
SERVER_SIZE_EXPECT=590027
BOT_SHA="${RAFIQ_BOT_SHA:-63ca3c77a1ccd683ec501210673c3c5f83c1b83a}"

FORCE=0
[ "${1:-}" = "--force" ] && FORCE=1

say()  { echo "[$(date -u +%H:%M:%S)] $*"; }
fail() { echo "$1"; exit 1; }

STAMP=$(date +%Y%m%d-%H%M%S)
TMPD=$(mktemp -d /tmp/rafiq-deploy.XXXXXX)
trap 'rm -rf "$TMPD"' EXIT

SERVER_BAK="$APP/server.py.bak.$STAMP"
BOT_BAK="$APP/bot.py.bak.$STAMP"

say "== deploy-server start: user=$(id -un) app=$APP port=$PORT force=$FORCE =="
command -v python3 >/dev/null || fail "SERVER_FAIL python3 missing"
command -v curl    >/dev/null || fail "SERVER_FAIL curl missing"
python3 -c 'import sqlite3' 2>/dev/null || fail "SERVER_FAIL python3 sqlite3 missing"
[ -d "$APP" ] || fail "SERVER_FAIL $APP does not exist (server not installed here?)"
say "python3 $(python3 -V 2>&1 | awk '{print $2}') sqlite $(python3 -c 'import sqlite3;print(sqlite3.sqlite_version)')"

as_root() {
  if command -v sudo >/dev/null && sudo -n true 2>/dev/null; then
    sudo -n "$@"
  else
    "$@"
  fi
}

service_active() { systemctl is-active "$1" 2>/dev/null | head -n 1; }

health_ok() {
  local body
  body=$(curl -fsS --max-time 5 "http://127.0.0.1:${PORT}/health" 2>/dev/null) || return 1
  case "$body" in *'"ok"'*) return 0 ;; *) return 1 ;; esac
}

wait_health() {
  local i=0
  while [ "$i" -lt "$HEALTH_TIMEOUT" ]; do
    health_ok && return 0
    sleep 1
    i=$((i + 1))
  done
  return 1
}

restart_unit() {   # $1 = unit, $2 = main file path (for the kill fallback)
  local unit="$1" main="$2" pid
  if ! as_root systemctl restart "$unit" 2>/dev/null; then
    pid=$(pgrep -f "$main" 2>/dev/null | head -n 1)
    [ -n "$pid" ] && kill "$pid" 2>/dev/null
    say "systemctl restart $unit unavailable - killed pid ${pid:-none}, systemd should restart it"
  fi
}

# ---- rollback helpers -------------------------------------------------------
rollback_server() {   # $1 = reason
  say "SERVER FAILED: $1 -- rolling back"
  if [ ! -f "$SERVER_BAK" ]; then
    echo "ROLLBACK_FAILED no backup at $SERVER_BAK"
    exit 1
  fi
  if ! install -m 755 "$SERVER_BAK" "$APP/server.py"; then
    echo "ROLLBACK_FAILED could not restore $SERVER_BAK"
    exit 1
  fi
  restart_unit "$STORAGE_UNIT" "$APP/server.py"
  if wait_health; then
    echo "SERVER_ROLLED_BACK reason=$1 backup=$SERVER_BAK restored=yes health=ok"
    exit 1
  fi
  # الملف رجع مكانه بنجاح، بس /health لسه مش بيرد: ده مش فشل رجوع، ده السيرفر نفسه.
  echo "SERVER_ROLLED_BACK reason=$1 backup=$SERVER_BAK restored=yes health=bad"
  echo "file is back to the previous version but /health still does not answer - check: journalctl -u $STORAGE_UNIT -n 80"
  exit 1
}

rollback_bot() {      # $1 = reason
  say "BOT FAILED: $1 -- rolling back"
  if [ ! -f "$BOT_BAK" ]; then
    echo "ROLLBACK_FAILED no backup at $BOT_BAK"
    exit 1
  fi
  if ! install -m 755 "$BOT_BAK" "$APP/bot.py"; then
    echo "ROLLBACK_FAILED could not restore $BOT_BAK"
    exit 1
  fi
  restart_unit "$BOT_UNIT" "$APP/bot.py"
  echo "BOT_ROLLED_BACK reason=$1 backup=$BOT_BAK"
  exit 1
}

# ---- 1) server.py ----------------------------------------------------------
say "1/6 download server.py from $BRANCH (cache-busted) and verify sha256"
SERVER_URL="https://raw.githubusercontent.com/${REPO}/${BRANCH}/storage/server.py?t=${STAMP}"
curl -fsSL --retry 3 --connect-timeout 20 -o "$TMPD/server.py" "$SERVER_URL" \
  || fail "SERVER_FAIL download server.py"
GOT_SHA256=$(sha256sum "$TMPD/server.py" | cut -d' ' -f1)
GOT_SIZE=$(stat -c %s "$TMPD/server.py")
say "downloaded size=$GOT_SIZE sha256=${GOT_SHA256:0:16}"
if [ "$GOT_SHA256" != "$SERVER_SHA256" ] || [ "$GOT_SIZE" != "$SERVER_SIZE_EXPECT" ]; then
  fail "SERVER_FAIL downloaded file is not the reviewed build (want sha256=${SERVER_SHA256:0:16} size=$SERVER_SIZE_EXPECT)"
fi

say "2/6 check server.py: syntax + room quiz + /tts + /media present"
python3 -c 'import py_compile,sys;py_compile.compile(sys.argv[1],doraise=True)' "$TMPD/server.py" \
  || fail "SERVER_FAIL server.py syntax"
for marker in "quiz_start" "_room_quiz_json" "room_quiz_answers" '"/tts"' '"/media/"'; do
  grep -q -- "$marker" "$TMPD/server.py" || fail "SERVER_FAIL marker $marker missing"
done
say "all markers present"

CUR_SHA256=""
[ -f "$APP/server.py" ] && CUR_SHA256=$(sha256sum "$APP/server.py" | cut -d' ' -f1)
STORAGE_STATE=$(service_active "$STORAGE_UNIT")

if [ "$FORCE" = "0" ] && [ "$CUR_SHA256" = "$GOT_SHA256" ] && [ "$STORAGE_STATE" = "active" ] && health_ok; then
  say "3/6 server already up to date and healthy - no copy, no restart"
  SERVER_ALREADY=1
else
  say "3/6 backup + install + restart $STORAGE_UNIT"
  if [ -f "$APP/server.py" ]; then
    cp -p "$APP/server.py" "$SERVER_BAK" || fail "SERVER_FAIL backup server.py"
    say "backup: $SERVER_BAK"
  else
    say "no previous server.py - first install (no rollback target)"
  fi
  install -m 755 "$TMPD/server.py" "$APP/server.py" || fail "SERVER_FAIL install server.py"
  if [ "$STORAGE_STATE" = "active" ]; then
    restart_unit "$STORAGE_UNIT" "$APP/server.py"
  else
    as_root systemctl start "$STORAGE_UNIT" 2>/dev/null || {
      nohup /usr/bin/python3 "$APP/server.py" >> "$APP/server.log" 2>&1 &
      say "unit inactive and systemd unavailable - started with nohup"
    }
  fi
  if ! wait_health; then
    rollback_server "health did not answer on 127.0.0.1:$PORT within ${HEALTH_TIMEOUT}s"
  fi
  SERVER_ALREADY=0
fi
STORAGE_STATE=$(service_active "$STORAGE_UNIT")
[ "$STORAGE_STATE" = "active" ] || {
  # unit not active after install: same rollback rule
  [ "$SERVER_ALREADY" = "1" ] && fail "SERVER_FAIL $STORAGE_UNIT is $STORAGE_STATE"
  rollback_server "unit $STORAGE_UNIT is $STORAGE_STATE"
}

# ---- 2) bot.py -------------------------------------------------------------
say "4/6 download bot.py at $BOT_SHA and verify"
curl -fsSL --retry 3 --connect-timeout 20 -o "$TMPD/bot.py" \
  "https://raw.githubusercontent.com/${REPO}/${BOT_SHA}/storage/bot.py" \
  || fail "BOT_FAIL download bot.py"
BOT_SIZE=$(stat -c %s "$TMPD/bot.py")
[ "$BOT_SIZE" -gt 20000 ] || fail "BOT_FAIL bot.py too small ($BOT_SIZE)"
python3 -c 'import ast,sys;ast.parse(open(sys.argv[1],encoding="utf-8").read())' "$TMPD/bot.py" \
  || fail "BOT_FAIL bot.py syntax"
for marker in "def answer_in_background" "الاستهلاك التقديري" "_usage_cost"; do
  grep -q -- "$marker" "$TMPD/bot.py" || fail "BOT_FAIL marker $marker missing"
done
say "bot.py size=$BOT_SIZE markers present"

BOT_NEW_SHA256=$(sha256sum "$TMPD/bot.py" | cut -d' ' -f1)
BOT_CUR_SHA256=""
[ -f "$APP/bot.py" ] && BOT_CUR_SHA256=$(sha256sum "$APP/bot.py" | cut -d' ' -f1)
BOT_STATE=$(service_active "$BOT_UNIT")

bot_pid_now() {
  local p first
  for p in $(pgrep -f "$APP/bot.py" 2>/dev/null); do
    [ "$p" = "$$" ] && continue
    first=$(tr '\0' '\n' < "/proc/$p/cmdline" 2>/dev/null | head -n 1)
    case "$(basename "${first:-}")" in
      python3|python|python3.*) echo "$p"; return 0 ;;
    esac
  done
  return 1
}

if [ "$FORCE" = "0" ] && [ "$BOT_CUR_SHA256" = "$BOT_NEW_SHA256" ] && [ "$BOT_STATE" = "active" ] && bot_pid_now >/dev/null; then
  say "5/6 bot already up to date and running - no copy, no restart"
  BOT_ALREADY=1
else
  say "5/6 backup + install + restart $BOT_UNIT"
  if [ -f "$APP/bot.py" ]; then
    cp -p "$APP/bot.py" "$BOT_BAK" || fail "BOT_FAIL backup bot.py"
    say "backup: $BOT_BAK"
  else
    say "no previous bot.py - first install (no rollback target)"
  fi
  install -m 755 "$TMPD/bot.py" "$APP/bot.py" || fail "BOT_FAIL install bot.py"
  if [ "$BOT_STATE" = "active" ]; then
    restart_unit "$BOT_UNIT" "$APP/bot.py"
  else
    nohup /usr/bin/python3 "$APP/bot.py" >> "$APP/bot.log" 2>&1 &
    say "unit inactive - started with nohup"
  fi
  BOT_ALREADY=0
  # wait up to 25s for the bot process
  BOT_PID=""
  i=0
  while [ "$i" -lt 25 ]; do
    BOT_PID=$(bot_pid_now) && [ -n "$BOT_PID" ] && break
    BOT_PID=""
    sleep 1
    i=$((i + 1))
  done
  if [ -z "$BOT_PID" ]; then
    rollback_bot "bot process not running after 25s"
  fi
fi

BOT_PID=$(bot_pid_now || true)
BOT_STATE=$(service_active "$BOT_UNIT")

# ---- 3) confirm ------------------------------------------------------------
say "6/6 final check"
SERVER_FINAL_SHA=$(sha256sum "$APP/server.py" | cut -d' ' -f1)
SERVER_FINAL_SIZE=$(stat -c %s "$APP/server.py")
BOT_FINAL_SHA=$(sha256sum "$APP/bot.py" | cut -d' ' -f1)
BOT_FINAL_SIZE=$(stat -c %s "$APP/bot.py")
QUIZ_LIVE=no
grep -q "quiz_start" "$APP/server.py" && QUIZ_LIVE=yes
HEALTH_LIVE=bad
health_ok && HEALTH_LIVE=ok

echo "SERVER_OK sha=${SERVER_FINAL_SHA:0:16} size=$SERVER_FINAL_SIZE active=${STORAGE_STATE:-unknown} health=$HEALTH_LIVE quiz=$QUIZ_LIVE already=$SERVER_ALREADY"
if [ -n "${BOT_PID:-}" ]; then
  echo "BOT_OK    sha=${BOT_FINAL_SHA:0:16} size=$BOT_FINAL_SIZE active=${BOT_STATE:-unknown} pid=$BOT_PID already=$BOT_ALREADY"
fi

RC=0
[ "$HEALTH_LIVE" = "ok" ] || { echo "SERVER_FAIL /health not answering on 127.0.0.1:$PORT"; RC=1; }
[ "$QUIZ_LIVE" = "yes" ] || { echo "SERVER_FAIL quiz patch not in the running file"; RC=1; }
[ "$STORAGE_STATE" = "active" ] || { echo "SERVER_FAIL $STORAGE_UNIT is $STORAGE_STATE"; RC=1; }
[ -n "${BOT_PID:-}" ] || { echo "BOT_FAIL no bot process on $APP/bot.py"; RC=1; }

if [ "$RC" = "0" ]; then
  say "done: both are up"
else
  say "done with a problem - see SERVER_FAIL / BOT_FAIL above"
fi
exit "$RC"
