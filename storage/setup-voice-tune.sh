#!/usr/bin/env bash
# setup-voice-tune.sh - make the voice assistant fast and fully offline.
#
#  1. whisper_model -> ggml-tiny.bin (RTF 0.69 instead of 8.2 on this i3)
#     ggml-small-q5_1.bin stays in whisper_fallbacks for when more accuracy is wanted
#  2. online = false, tts_online = false (nothing is sent to Google)
#  3. restarts the assistant, waits for /voice/health, prints TUNE_OK
#
# Touches voice/config.json only. No downloads, no sudo, no model files changed.
# Prints: TUNE_OK | TUNE_FAIL <reason>
set -u

APP=/home/et/rafiq-server
V=$APP/voice
CFG=$V/config.json
PORT=8099

say() { echo "[$(date -u +%H:%M:%S)] $*"; }
fail() { say "TUNE_FAIL $*"; exit 0; }

say "== voice-tune: user=$(id -un) config=$CFG =="
[ -f "$CFG" ] || fail "missing $CFG"

python3 - "$CFG" <<'PY' || fail "config write"
import json, os, sys

path = sys.argv[1]
with open(path, encoding="utf-8") as handle:
    cfg = json.load(handle)
current = str(cfg.get("whisper_model") or "")
folder = os.path.dirname(current) or "/home/et/rafiq-server/voice/whisper"
tiny = os.path.join(folder, "ggml-tiny.bin")
small = os.path.join(folder, "ggml-small-q5_1.bin")
cfg["whisper_model"] = tiny
cfg["whisper_fallbacks"] = [small]
cfg["online"] = False
cfg["tts_online"] = False
with open(path, "w", encoding="utf-8") as handle:
    json.dump(cfg, handle, ensure_ascii=False, indent=1)
print("whisper_model = %s (exists=%s)" % (tiny, os.path.exists(tiny)))
print("whisper_fallbacks = %s (exists=%s)" % (small, os.path.exists(small)))
print("online = False, tts_online = False")
PY

say "restarting the assistant"
pkill -f "$APP/voice-assistant.py" >/dev/null 2>&1
sleep 2
if [ -x "$V/run-voice.sh" ]; then
  /bin/bash "$V/run-voice.sh" >/dev/null 2>&1 || true
else
  cd "$APP" && nice -n 10 nohup python3 "$APP/voice-assistant.py" >> "$APP/voice.log" 2>&1 &
fi

CODE=000
i=0
while [ "$i" -lt 15 ]; do
  sleep 2
  CODE=$(curl -s -o /dev/null -w '%{http_code}' --max-time 3 "http://127.0.0.1:$PORT/voice/health" 2>/dev/null || echo 000)
  [ "$CODE" = "200" ] && break
  i=$((i + 1))
done
if [ "$CODE" != "200" ]; then
  say "health did not answer (last code $CODE) - voice.log tail:"
  tail -n 15 "$APP/voice.log" 2>/dev/null
  fail "health"
fi

PID=$(pgrep -f "$APP/voice-assistant.py" | head -1)
say "health ok (pid ${PID:-unknown})"
say "health body: $(curl -s --max-time 3 "http://127.0.0.1:$PORT/voice/health" 2>/dev/null | head -c 200)"
WM=$(python3 -c "import json;print(json.load(open('$CFG')).get('whisper_model',''))" 2>/dev/null)
ON=$(python3 -c "import json;print(json.load(open('$CFG')).get('online'))" 2>/dev/null)
TON=$(python3 -c "import json;print(json.load(open('$CFG')).get('tts_online'))" 2>/dev/null)
say "config now: whisper_model=$WM online=$ON tts_online=$TON"
say "TUNE_OK pid=${PID:-none} whisper=$(basename "${WM:-?}") online=$ON"
