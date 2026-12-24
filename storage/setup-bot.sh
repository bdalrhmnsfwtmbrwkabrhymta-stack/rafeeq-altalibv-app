#!/usr/bin/env bash
# setup-bot.sh - install the Rafiq Telegram bot from one exact commit (no root needed).
# /admin/setup downloads this script and runs it with RAFIQ_SETUP_SHA=<commit sha>,
# so the bot file comes from that commit and not from a branch (branch URLs are CDN cached).
# Safe to re-run. Keeps a timestamped backup of the previous bot.py.
# Prints: BOT_OK sha=... size=... active=... | BOT_FAIL <reason>
set -u

APP=/home/et/rafiq-server
TARGET=$APP/bot.py
TMP=/tmp/rafiq-bot.py
MIN_SIZE=20000
REPO=bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app
SHA=${RAFIQ_SETUP_SHA:?missing}
URL=https://raw.githubusercontent.com/$REPO/$SHA/storage/bot.py

say() { echo "[$(date -u +%H:%M:%S)] $*"; }

# pids of the bot itself: only python processes whose cmdline holds $TARGET.
# A bare pgrep -f would also match a shell or a tail whose command line mentions the file.
bot_pids() {
  for p in $(pgrep -f "$TARGET" 2>/dev/null); do
    [ "$p" = "$$" ] && continue
    first=$(tr '\0' '\n' < "/proc/$p/cmdline" 2>/dev/null | head -n 1)
    case "$(basename "${first:-}")" in
      python3|python|python3.*) echo "$p" ;;
    esac
  done
}
fail() { say "BOT_FAIL $*"; exit 0; }

say "== setup-bot start: user=$(id -un) uid=$(id -u) sha=${SHA:0:10} =="

# 1) download the exact commit, never the branch
say "downloading storage/bot.py from $SHA"
if ! curl -fsSL --retry 3 --connect-timeout 20 -o "$TMP" "$URL"; then
  fail "download"
fi
SIZE=$(stat -c %s "$TMP" 2>/dev/null || echo 0)
if [ "${SIZE:-0}" -le "$MIN_SIZE" ]; then
  fail "size $SIZE <= $MIN_SIZE"
fi
say "downloaded $SIZE bytes"

# 2) it must parse and must be the bot (not an error page, not a stub)
if ! python3 -c 'import ast,sys;ast.parse(open(sys.argv[1]).read())' "$TMP"; then
  fail "syntax"
fi
if ! grep -q 'def answer_in_background' "$TMP"; then
  fail "answer_in_background missing"
fi
say "syntax ok, answer_in_background present"

# 3) keep the old file before touching it
if [ -f "$TARGET" ]; then
  BAK=$TARGET.bak.$(date +%Y%m%d-%H%M%S)
  if cp -p "$TARGET" "$BAK"; then
    say "backup: $BAK"
  else
    fail "backup"
  fi
else
  say "no existing bot.py - first install"
fi
install -m 755 "$TMP" "$TARGET" || fail "install"
say "installed $TARGET"

# 4) restart: systemd (Restart=always) if the unit is active, otherwise nohup
BEFORE=$(systemctl is-active mutaalim-bot 2>/dev/null || true)
say "service before: ${BEFORE:-unknown}"
if [ "$BEFORE" = "active" ]; then
  OLD_PID=$(bot_pids | head -n 1)
  if [ -n "${OLD_PID:-}" ]; then
    say "stopping pid $OLD_PID (systemd will start it again)"
    kill "$OLD_PID" 2>/dev/null
  else
    say "no running bot process found - systemd will start one"
  fi
  i=0
  NEW_PID=""
  while [ "$i" -lt 20 ]; do
    sleep 1
    NEW_PID=$(bot_pids | head -n 1)
    if [ -n "${NEW_PID:-}" ] && [ "$NEW_PID" != "${OLD_PID:-}" ]; then
      break
    fi
    NEW_PID=""
    i=$((i + 1))
  done
  if [ -z "${NEW_PID:-}" ]; then
    say "no new process after 20s"
    fail "service did not come back"
  fi
  say "running again as pid $NEW_PID"
else
  say "service not active - starting with nohup"
  nohup /usr/bin/python3 "$TARGET" >> "$APP/bot.log" 2>&1 &
  sleep 3
  NEW_PID=$(bot_pids | head -n 1)
  if [ -z "${NEW_PID:-}" ]; then
    fail "not running after start"
  fi
  say "started pid $NEW_PID"
fi

ACTIVE=$(systemctl is-active mutaalim-bot 2>/dev/null || true)
say "BOT_OK sha=$SHA size=$(stat -c %s "$TARGET") active=${ACTIVE:-unknown}"
