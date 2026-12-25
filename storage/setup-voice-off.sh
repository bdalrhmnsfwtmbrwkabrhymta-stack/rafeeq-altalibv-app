#!/usr/bin/env bash
# setup-voice-off.sh - turn the voice assistant off for good, without deleting anything.
#
#  1. stops every voice-assistant.py process
#  2. removes its cron lines (the 2-minute keepalive and the @reboot one)
#  3. writes the voice.off flag so run-voice.sh refuses to start it again
#  4. turns the 8443 tailscale funnel off (only 8443, never 443)
#  5. prints available memory before and after, ends with VOICE_OFF_OK free_mb=...
#
# It never deletes a file: models, whisper binaries and the config all stay on disk,
# so the assistant can be brought back later by removing voice.off and re-running
# setup-voice.sh. It never touches mutaalim-storage, mutaalim-bot or llama-server.
# Prints: VOICE_OFF_OK | VOICE_OFF_FAIL <reason>
set -u

APP=/home/et/rafiq-server
V=$APP/voice

say() { echo "[$(date -u +%H:%M:%S)] $*"; }
fail() { say "VOICE_OFF_FAIL $*"; exit 0; }
free_mb() { awk '/MemAvailable/{print int($2/1024)}' /proc/meminfo 2>/dev/null; }

BEFORE=$(free_mb)
say "== voice-off: user=$(id -un) =="
say "mem available before: ${BEFORE:-?} MB"

# 1) stop every copy of the assistant
PIDS=$(pgrep -f 'voice-assistant\.py' 2>/dev/null | tr '\n' ' ')
if [ -n "${PIDS:-}" ]; then
  say "stopping voice-assistant.py pids: $PIDS"
  pkill -f 'voice-assistant\.py' 2>/dev/null
  sleep 3
  STILL=$(pgrep -f 'voice-assistant\.py' 2>/dev/null | tr '\n' ' ')
  if [ -n "${STILL:-}" ]; then
    say "still alive after TERM: $STILL - sending KILL"
    pkill -9 -f 'voice-assistant\.py' 2>/dev/null
    sleep 2
  fi
else
  say "no voice-assistant.py process was running"
fi
LEFT=$(pgrep -f 'voice-assistant\.py' 2>/dev/null | wc -l)
say "assistant processes left: $LEFT"

# 2) keep it from coming back: flag file + no cron lines
mkdir -p "$V" 2>/dev/null
: > "$V/voice.off" 2>/dev/null && say "flag written: $V/voice.off" || say "WARN could not write $V/voice.off"

CUR=$(crontab -l 2>/dev/null || true)
if printf '%s\n' "$CUR" | grep -q 'run-voice\.sh'; then
  NEW=$(printf '%s\n' "$CUR" | grep -v 'run-voice\.sh' || true)
  if printf '%s\n' "$NEW" | crontab - 2>/dev/null; then
    REMOVED=$(( $(printf '%s\n' "$CUR" | grep -c 'run-voice\.sh') ))
    say "cron: removed $REMOVED line(s) that start run-voice.sh"
  else
    say "WARN could not rewrite crontab - check manually: crontab -l"
  fi
else
  say "cron: no run-voice.sh line present"
fi
say "cron lines left for voice: $(crontab -l 2>/dev/null | grep -c 'run-voice\.sh' || true)"

# 3) funnel on 8443 only (never touches 443, which serves the app)
if command -v tailscale >/dev/null 2>&1; then
  if sudo -n tailscale funnel --https=8443 off >/tmp/va-funnel-off.log 2>&1; then
    say "funnel on 8443: off"
  else
    say "WARN could not turn the 8443 funnel off - run once by hand:"
    say "WARN   sudo tailscale funnel --https=8443 off"
    say "WARN log: $(tail -c 160 /tmp/va-funnel-off.log 2>/dev/null | tr '\n' ' ')"
  fi
  say "funnel status: $(sudo -n tailscale funnel status 2>/dev/null | tr '\n' ' ' | cut -c1-200)"
else
  say "no tailscale binary - funnel untouched"
fi

# 4) prove the rest is untouched
say "storage service: $(systemctl is-active mutaalim-storage 2>/dev/null)"
say "bot service: $(systemctl is-active mutaalim-bot 2>/dev/null)"
LLM=$(curl -s -o /dev/null -w '%{http_code}' --max-time 5 http://127.0.0.1:9931/health 2>/dev/null || echo 000)
say "local model on 9931: HTTP $LLM"

AFTER=$(free_mb)
say "mem available after: ${AFTER:-?} MB"
if [ "$LEFT" != "0" ]; then
  fail "assistant still running ($LEFT processes)"
fi
if [ "${LLM:-000}" != "200" ]; then
  say "WARN the local model is not answering - the bot needs it, check it separately"
fi
say "VOICE_OFF_OK free_mb=${AFTER:-0} freed_mb=$(( ${AFTER:-0} - ${BEFORE:-0} ))"
