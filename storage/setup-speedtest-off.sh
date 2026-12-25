#!/usr/bin/env bash
# setup-speedtest-off.sh - stop the scheduled speedtest for good.
#
# The speedtest burns the whole uplink for a while, and the watchdog and the
# storage service are what actually need the line. This disables the timer if it
# exists, removes any cron line that runs `server.py --speedtest`, and prints
# exactly what is left for a root shell when we are not allowed to do it.
#
# Prints: SPEEDTEST_OFF ... | SPEEDTEST_PARTIAL <what needs root>
set -u

APP=/home/et/rafiq-server
SELF=$APP/setup-speedtest-off.sh
UNITS="mutaalim-storage-speedtest.timer mutaalim-speedtest.timer rafiq-speedtest.timer speedtest.timer"

say() { echo "[$(date -u +%H:%M:%S)] $*"; }

say "== setup-speedtest-off: user=$(id -un) =="

if [ "$(readlink -f "$0")" != "$(readlink -f "$SELF")" ]; then
  cp -f "$0" "$SELF" 2>/dev/null && chmod 700 "$SELF" 2>/dev/null
fi

FOUND=""
for unit in $UNITS; do
  state=$(systemctl is-enabled "$unit" 2>/dev/null || true)
  case "$state" in
    enabled|enabled-runtime|static|indirect|generated|disabled) FOUND="$FOUND $unit";;
  esac
done
FOUND=$(echo "$FOUND" | sed 's/^ *//')

NEED_ROOT=""
if [ -z "$FOUND" ]; then
  say "no speedtest timer installed"
else
  for unit in $FOUND; do
    if systemctl disable --now "$unit" >/dev/null 2>&1; then
      say "disabled (no privilege needed): $unit"
    elif sudo -n systemctl disable --now "$unit" >/dev/null 2>&1; then
      say "disabled with sudo -n: $unit"
    else
      say "cannot disable without root: $unit"
      NEED_ROOT="$NEED_ROOT $unit"
    fi
  done
fi

# cron side: drop lines that run a speedtest, keep everything else untouched
CUR=$(crontab -l 2>/dev/null || true)
KEPT=$(printf '%s\n' "$CUR" | grep -v -- '--speedtest' || true)
if [ "$KEPT" != "$CUR" ]; then
  if printf '%s\n' "$KEPT" | crontab - 2>/dev/null; then
    say "cron: speedtest line(s) removed"
  else
    say "cron: could not rewrite the crontab"
    NEED_ROOT="$NEED_ROOT crontab"
  fi
else
  say "cron: no speedtest line"
fi

# what still runs, for the record
say "timers now:"
systemctl list-timers --all --no-pager 2>/dev/null \
  | grep -Ei 'speedtest|mutaalim|rafiq' | sed 's/  */ /g' | head -n 10 || true

if [ -n "$(echo "$NEED_ROOT" | tr -d ' ')" ]; then
  say "SPEEDTEST_PARTIAL needs root:$NEED_ROOT"
  say "root one-liner: systemctl disable --now $(echo "$NEED_ROOT" | sed 's/ crontab//; s/^ *//')"
  exit 0
fi
say "SPEEDTEST_OFF no speedtest timer or cron line is active"
