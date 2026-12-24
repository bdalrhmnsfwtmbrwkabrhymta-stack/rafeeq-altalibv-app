#!/usr/bin/env bash
# setup-voice.sh - install the offline voice assistant (Siri-like) on the Rafiq laptop.
# No root needed. Everything lands in ~/rafiq-server/voice.
# Downloads once, then works with no internet:
#   whisper.cpp (prebuilt) + ggml-base model  -> speech to text (Arabic)
#   piper (prebuilt) + ar_JO-kareem voice      -> text to speech (Arabic)
#   llama.cpp qwen2.5-0.5b on 127.0.0.1:9931   -> the brain (already installed)
#   arecord / aplay                            -> laptop mic and speaker
# Safe to re-run: it skips anything already downloaded and rewrites config.json.
# Prints: VOICE_OK ... | VOICE_FAIL <reason>
set -u

APP=/home/et/rafiq-server
V=$APP/voice
REPO=bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app
SHA=${RAFIQ_SETUP_SHA:?missing}
WHISPER_TAG=b5907
WHISPER_TAR=whisper-bin-ubuntu-x64.tar.gz
WHISPER_URL=https://github.com/ggml-org/whisper.cpp/releases/download/$WHISPER_TAG/$WHISPER_TAR
MODEL_URL=https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-base.bin
MODEL_MIN=100000000
PIPER_URL=https://github.com/rhasspy/piper/releases/download/2023.11.14-2/piper_linux_x86_64.tar.gz
VOICE_BASE=https://huggingface.co/rhasspy/piper-voices/resolve/main/ar/ar_JO/kareem/medium/ar_JO-kareem-medium.onnx
ASSISTANT_URL=https://raw.githubusercontent.com/$REPO/$SHA/storage/voice-assistant.py

say() { echo "[$(date -u +%H:%M:%S)] $*"; }
fail() { say "VOICE_FAIL $*"; exit 0; }

say "== setup-voice start: user=$(id -un) sha=${SHA:0:10} =="
mkdir -p "$V" || fail "mkdir $V"

# ---------------------------------------------------------------- 0) environment
say "python: $(python3 -V 2>&1) | groups: $(id -nG 2>/dev/null)"
for tool in arecord aplay amixer curl tar find; do
  p=$(command -v "$tool" 2>/dev/null || true)
  say "tool $tool: ${p:-MISSING}"
done
say "mem available: $(free -m 2>/dev/null | awk '/^Mem:/{print $7}') MB | cores: $(nproc 2>/dev/null)"

# ---------------------------------------------------------------- 1) mixers
amixer -c 0 sset Master 85% unmute >/dev/null 2>&1 || true
amixer -c 0 sset PCM 85% unmute >/dev/null 2>&1 || true
amixer -c 0 sset Capture 100% cap >/dev/null 2>&1 || true
amixer -c 0 sset Digital 100% cap >/dev/null 2>&1 || true
amixer -c 0 sset "Mic Boost" 2 >/dev/null 2>&1 || true
amixer -c 0 sset "Internal Mic Boost" 2 >/dev/null 2>&1 || true
say "capture mixer: $(amixer -c 0 sget Capture 2>/dev/null | tr -s ' \n' ' ' | cut -c1-120)"

# ---------------------------------------------------------------- 2) audio devices
python3 - "$V/beep.wav" <<'PY' || fail "beep write"
import math, struct, sys, wave
path = sys.argv[1]
rate = 16000
with wave.open(path, "wb") as w:
    w.setnchannels(1); w.setsampwidth(2); w.setframerate(rate)
    w.writeframes(b"".join(struct.pack("<h", int(7000*math.sin(2*math.pi*880*i/rate)))
                           for i in range(int(rate*0.25))))
PY

REC_DEV=""; PLAY_DEV=""
for dev in hw:0,0 plughw:0,0 default sysdefault; do
  rm -f /tmp/va-mic.wav
  arecord -q -D "$dev" -f S16_LE -r 16000 -c 1 -d 2 /tmp/va-mic.wav >/dev/null 2>&1
  size=$(stat -c %s /tmp/va-mic.wav 2>/dev/null || echo 0)
  if [ "${size:-0}" -gt 20000 ]; then
    REC_DEV=$dev
    say "capture device: $dev ($size bytes in 2s)"
    break
  fi
  say "capture device $dev: no ($size bytes)"
done
for dev in plughw:0,0 hw:0,0 default sysdefault; do
  if aplay -q -D "$dev" "$V/beep.wav" >/dev/null 2>&1; then
    PLAY_DEV=$dev
    say "playback device: $dev"
    break
  fi
  say "playback device $dev: no"
done
[ -n "$REC_DEV" ] || fail "no capture device works (arecord found none of hw:0,0/plughw:0,0/default)"
[ -n "$PLAY_DEV" ] || fail "no playback device works (aplay found none)"
say "mic peak in 2s: $(python3 - /tmp/va-mic.wav <<'PY'
import array, sys, wave
try:
    w = wave.open(sys.argv[1]); data = w.readframes(w.getnframes())
    a = array.array("h"); a.frombytes(data)
    print(int(max((abs(x) for x in a), default=0)))
except Exception:
    print(0)
PY
)"

# ---------------------------------------------------------------- 3) whisper.cpp
WHISPER_BIN=""
if [ -d "$V/whisper" ]; then
  WHISPER_BIN=$(find "$V/whisper" -maxdepth 4 -type f \( -name 'whisper-cli' -o -name 'main' \) -perm -u+x 2>/dev/null | head -1)
fi
if [ -z "$WHISPER_BIN" ]; then
  say "downloading whisper.cpp $WHISPER_TAG"
  if ! curl -fsSL --retry 3 --connect-timeout 20 -o /tmp/va-whisper.tar.gz "$WHISPER_URL"; then
    fail "whisper download"
  fi
  mkdir -p "$V/whisper"
  tar -xzf /tmp/va-whisper.tar.gz -C "$V/whisper" || fail "whisper extract"
  rm -f /tmp/va-whisper.tar.gz
  WHISPER_BIN=$(find "$V/whisper" -maxdepth 4 -type f \( -name 'whisper-cli' -o -name 'main' \) -perm -u+x 2>/dev/null | head -1)
fi
[ -n "$WHISPER_BIN" ] || fail "whisper binary not found after extract"
chmod +x "$WHISPER_BIN" 2>/dev/null || true
say "whisper bin: $WHISPER_BIN"

MODEL=$V/whisper/ggml-base.bin
MSIZE=$(stat -c %s "$MODEL" 2>/dev/null || echo 0)
if [ "${MSIZE:-0}" -lt "$MODEL_MIN" ]; then
  say "downloading ggml-base.bin (~142 MB)"
  if ! curl -fsSL --retry 3 --connect-timeout 20 -o "$MODEL.part" "$MODEL_URL"; then
    fail "whisper model download"
  fi
  mv -f "$MODEL.part" "$MODEL"
fi
MSIZE=$(stat -c %s "$MODEL" 2>/dev/null || echo 0)
[ "${MSIZE:-0}" -ge "$MODEL_MIN" ] || fail "whisper model too small ($MSIZE)"
say "whisper model: $MSIZE bytes"

# ---------------------------------------------------------------- 4) piper + voice
PIPER_BIN=$(find "$V/piper" -maxdepth 4 -type f -name 'piper' -perm -u+x 2>/dev/null | head -1)
if [ -z "$PIPER_BIN" ]; then
  say "downloading piper"
  if ! curl -fsSL --retry 3 --connect-timeout 20 -o /tmp/va-piper.tar.gz "$PIPER_URL"; then
    fail "piper download"
  fi
  mkdir -p "$V/piper"
  tar -xzf /tmp/va-piper.tar.gz -C "$V/piper" || fail "piper extract"
  rm -f /tmp/va-piper.tar.gz
  PIPER_BIN=$(find "$V/piper" -maxdepth 4 -type f -name 'piper' -perm -u+x 2>/dev/null | head -1)
fi
[ -n "$PIPER_BIN" ] || fail "piper binary not found"
chmod +x "$PIPER_BIN" 2>/dev/null || true
PIPER_DIR=$(dirname "$PIPER_BIN")
ESPEAK=$(find "$V/piper" -maxdepth 4 -type d -name 'espeak-ng-data' 2>/dev/null | head -1)
say "piper bin: $PIPER_BIN | espeak: ${ESPEAK:-none}"

PIPER_ARGS=""
if [ -n "$ESPEAK" ]; then
  if LD_LIBRARY_PATH="$PIPER_DIR" "$PIPER_BIN" --help 2>&1 | grep -q -- '--espeak_data'; then
    PIPER_ARGS="--espeak_data $ESPEAK"
  fi
fi
say "piper extra args: ${PIPER_ARGS:-none}"

VOICE_MODEL=$V/piper/ar_JO-kareem-medium.onnx
if [ ! -s "$VOICE_MODEL" ] || [ ! -s "$VOICE_MODEL.json" ]; then
  say "downloading Arabic voice (~63 MB)"
  curl -fsSL --retry 3 --connect-timeout 20 -o "$VOICE_MODEL" "$VOICE_BASE" || fail "voice onnx download"
  curl -fsSL --retry 3 --connect-timeout 20 -o "$VOICE_MODEL.json" "$VOICE_BASE.json" || fail "voice json download"
fi
say "voice: $(stat -c %s "$VOICE_MODEL" 2>/dev/null) bytes"

# ---------------------------------------------------------------- 5) the assistant
say "downloading voice-assistant.py from $SHA"
if ! curl -fsSL --retry 3 --connect-timeout 20 -o /tmp/va-assistant.py "$ASSISTANT_URL"; then
  fail "assistant download"
fi
python3 -c 'import ast,sys;ast.parse(open(sys.argv[1]).read())' /tmp/va-assistant.py || fail "assistant syntax"
install -m 755 /tmp/va-assistant.py "$APP/voice-assistant.py" || fail "assistant install"

python3 - "$V/config.json" "$REC_DEV" "$PLAY_DEV" "$WHISPER_BIN" "$MODEL" "$PIPER_BIN" "$VOICE_MODEL" "$ESPEAK" "$PIPER_ARGS" "$(nproc)" <<'PY' || fail "config write"
import json, sys
path, rec, play, wbin, wmodel, pbin, pmodel, espeak, pargs, cores = sys.argv[1:11]
cfg = {
    "rec_device": rec,
    "play_device": play,
    "whisper_bin": wbin,
    "whisper_model": wmodel,
    "piper_bin": pbin,
    "piper_model": pmodel,
    "piper_espeak": espeak or "",
    "piper_extra_args": pargs.split(),
    "llm_url": "http://127.0.0.1:9931/v1/chat/completions",
    "llm_model": "qwen2.5-0.5b-instruct",
    "threads": max(1, min(4, int(cores or 4))),
    "lang": "ar",
    "wake_words": ["متعلم", "سيري"],
    "followup_seconds": 12,
    "silence_ms": 850,
    "max_utterance_seconds": 15,
    "min_utterance_seconds": 0.45,
    "speech_rms": 250,
    "reply_limit": 400,
}
open(path, "w", encoding="utf-8").write(json.dumps(cfg, ensure_ascii=False, indent=2) + "\n")
print("config written:", path)
PY

# ---------------------------------------------------------------- 6) self tests
say "test 1: tts -> whisper roundtrip"
echo "السلام عليكم، إزيك النهارده يا عبد الرحمن" > /tmp/va-say.txt
if LD_LIBRARY_PATH="$PIPER_DIR" timeout 120 "$PIPER_BIN" --model "$VOICE_MODEL" $PIPER_ARGS \
     --output_file /tmp/va-say.wav < /tmp/va-say.txt >/tmp/va-piper.out 2>&1; then
  say "tts ok: $(stat -c %s /tmp/va-say.wav 2>/dev/null) bytes"
  T0=$(date +%s%N)
  OUT=$(timeout 180 "$WHISPER_BIN" -m "$MODEL" -f /tmp/va-say.wav -l ar -t 4 -nt -np 2>/tmp/va-whisper.err | tr '\n' ' ')
  T1=$(date +%s%N)
  say "stt ($(( (T1-T0)/1000000 )) ms): ${OUT:-<empty>}"
else
  say "tts FAILED: $(tail -c 300 /tmp/va-piper.out 2>/dev/null)"
fi

say "test 2: local model"
LLM=$(curl -s --max-time 120 -X POST http://127.0.0.1:9931/v1/chat/completions \
  -H 'Content-Type: application/json' \
  -d '{"model":"qwen2.5-0.5b-instruct","messages":[{"role":"user","content":"قول جملة واحدة قصيرة بالعربي المصري ترحيب"}],"max_tokens":40,"temperature":0.4}' \
  | python3 -c 'import json,sys
try:
    print(json.load(sys.stdin)["choices"][0]["message"]["content"].strip()[:120])
except Exception as e:
    print("FAILED", e)')
say "llm: ${LLM:-<empty>}"

say "test 3: speaker"
aplay -q -D "$PLAY_DEV" "$V/beep.wav" >/dev/null 2>&1 && say "speaker beep played" || say "speaker FAILED"

# ---------------------------------------------------------------- 7) autostart
cat > "$V/run-voice.sh" <<'RUN'
#!/usr/bin/env bash
# keeps the voice assistant alive: start it if it is not running.
APP=/home/et/rafiq-server
V=$APP/voice
[ -f "$V/voice.off" ] && exit 0
pgrep -f "$APP/voice-assistant.py" >/dev/null 2>&1 && exit 0
cd "$APP" || exit 1
nice -n 10 nohup python3 "$APP/voice-assistant.py" >> "$APP/voice.log" 2>&1 &
RUN
chmod 700 "$V/run-voice.sh"

CUR=$(crontab -l 2>/dev/null || true)
KEEP="*/2 * * * * /bin/bash $V/run-voice.sh >/dev/null 2>&1"
BOOT="@reboot sleep 45 && /bin/bash $V/run-voice.sh >/dev/null 2>&1"
NEW="$CUR"
for line in "$KEEP" "$BOOT"; do
  printf '%s\n' "$NEW" | grep -qF "$line" || NEW="${NEW}${NEW:+
}${line}"
done
if printf '%s\n' "$NEW" | crontab - 2>/dev/null; then
  say "cron: keepalive + reboot installed"
else
  say "cron FAILED"
fi

# ---------------------------------------------------------------- 8) start + smoke
say "starting the assistant"
/bin/bash "$V/run-voice.sh"
sleep 6
ALIVE=$(pgrep -f "$APP/voice-assistant.py" | head -1)
[ -n "${ALIVE:-}" ] && say "assistant pid $ALIVE" || say "assistant NOT running"

say "--- voice.log tail ---"
tail -6 "$APP/voice.log" 2>/dev/null | sed 's/^/  /'

say "VOICE_OK rec=$REC_DEV play=$PLAY_DEV whisper=$(basename "$WHISPER_BIN") model=$(basename "$MODEL") voice=$(basename "$VOICE_MODEL") pid=${ALIVE:-none}"
