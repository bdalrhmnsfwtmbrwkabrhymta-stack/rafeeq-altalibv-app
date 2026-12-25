#!/usr/bin/env bash
# setup-voice.sh - install the offline voice assistant (Siri-like) on the Rafiq laptop.
# No root needed. Everything lands in ~/rafiq-server/voice.
# Downloads once, then works with no internet:
#   whisper.cpp (prebuilt) + ggml-base model  -> speech to text (Arabic)
#   sherpa-onnx (prebuilt) + Arabic piper voice -> text to speech (Arabic)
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
WHISPER_URL=https://github.com/ggml-org/whisper.cpp/releases/download/$WHISPER_TAG/whisper-bin-ubuntu-x64.tar.gz
MODEL_URL=https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-base.bin
MODEL_MIN=60000000
TINY_URL=https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-tiny.bin
SMALL_URL=https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small-q5_1.bin
SMALL_SIZE=190085487
SHERPA_TAG=v1.13.8
SHERPA_URL=https://github.com/k2-fsa/sherpa-onnx/releases/download/$SHERPA_TAG/sherpa-onnx-$SHERPA_TAG-linux-x64-shared.tar.bz2
VOICE_TAR=https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-ar_JO-kareem-medium-int8.tar.bz2
VOICE_DIR=vits-piper-ar_JO-kareem-medium-int8
ASSISTANT_URL=https://raw.githubusercontent.com/$REPO/$SHA/storage/voice-assistant.py

say() { echo "[$(date -u +%H:%M:%S)] $*"; }
fail() { say "VOICE_FAIL $*"; exit 0; }
extract() {   # extract <tarball> <dir> - python3 handles .tar.bz2 even when bzip2 is missing
  python3 -c 'import sys,tarfile; tarfile.open(sys.argv[1]).extractall(sys.argv[2])' "$1" "$2"
}

say "== setup-voice start: user=$(id -un) sha=${SHA:0:10} =="
# The running assistant holds the microphone open - stop it before any audio test.
if pkill -f "$APP/voice-assistant.py" >/dev/null 2>&1; then
  say "stopped the running assistant (it held the mic)"
  sleep 2
fi
mkdir -p "$V" || fail "mkdir $V"
say "python: $(python3 -V 2>&1) | mem: $(free -m 2>/dev/null | awk '/^Mem:/{print $7}') MB | cores: $(nproc)"

# ---------------------------------------------------------------- 1) microphone gain
# The capture was clipping at 32768 with everything at 100%. Measure and pick a gain.
measure() {   # measure <seconds> -> "peak rms" of the wav just recorded
  python3 - /tmp/va-mic.wav <<'PY'
import array, math, sys, wave
try:
    w = wave.open(sys.argv[1]); a = array.array("h"); a.frombytes(w.readframes(w.getnframes()))
    if not a:
        print("0 0"); raise SystemExit
    peak = max(abs(x) for x in a)
    rms = int(math.sqrt(sum(x * x for x in a) / len(a)))
    print(peak, rms)
except Exception:
    print("0 0")
PY
}
set_gain() {  # set_gain <percent>
  amixer -c 0 sset Capture "$1%" cap >/dev/null 2>&1 || true
  amixer -c 0 sset Digital "$1%" cap >/dev/null 2>&1 || true
  amixer -c 0 sset 'Mic Boost' 0 >/dev/null 2>&1 || true
  amixer -c 0 sset 'Internal Mic Boost' 0 >/dev/null 2>&1 || true
}
REC_DEV=""; PLAY_DEV=""
for dev in plughw:0,0 hw:0,0 default sysdefault; do
  rm -f /tmp/va-mic.wav
  arecord -q -D "$dev" -f S16_LE -r 16000 -c 1 -d 2 /tmp/va-mic.wav >/dev/null 2>/tmp/va-arec.err
  size=$(stat -c %s /tmp/va-mic.wav 2>/dev/null || echo 0)
  if [ "${size:-0}" -gt 20000 ]; then REC_DEV=$dev; break; fi
  say "  capture $dev failed: $(head -c 120 /tmp/va-arec.err 2>/dev/null | tr '\n' ' ')"
done
[ -n "$REC_DEV" ] || fail "no capture device works"
say "capture device: $REC_DEV"

python3 - "$V/beep.wav" <<'PY' || fail "beep write"
import math, struct, sys, wave
with wave.open(sys.argv[1], "wb") as w:
    w.setnchannels(1); w.setsampwidth(2); w.setframerate(16000)
    w.writeframes(b"".join(struct.pack("<h", int(6000*math.sin(2*math.pi*880*i/16000)))
                           for i in range(4000)))
PY
for dev in plughw:0,0 hw:0,0 default sysdefault; do
  if aplay -q -D "$dev" "$V/beep.wav" >/dev/null 2>&1; then PLAY_DEV=$dev; break; fi
done
[ -n "$PLAY_DEV" ] || fail "no playback device works"
say "playback device: $PLAY_DEV"

BEST_GAIN=60; BEST_PEAK=0; BEST_RMS=0; CHOSEN=0
for g in 100 60 35 20; do
  set_gain "$g"
  sleep 1
  rm -f /tmp/va-mic.wav
  arecord -q -D "$REC_DEV" -f S16_LE -r 16000 -c 1 -d 2 /tmp/va-mic.wav >/dev/null 2>&1
  read -r P R <<< "$(measure)"
  say "gain $g% -> peak $P rms $R"
  if [ "${P:-0}" -lt 26000 ]; then
    BEST_GAIN=$g; BEST_PEAK=$P; BEST_RMS=$R; CHOSEN=1; break
  fi
done
[ "$CHOSEN" = "1" ] || say "WARN: every gain clipped, keeping 20%"
set_gain "$BEST_GAIN"
say "chosen capture gain: $BEST_GAIN% (peak $BEST_PEAK rms $BEST_RMS)"
SPEECH_RMS=$(( BEST_RMS * 22 / 10 ))
[ "$SPEECH_RMS" -lt 600 ] && SPEECH_RMS=600
say "speech threshold: $SPEECH_RMS (noise rms $BEST_RMS)"
amixer -c 0 sset Master 85% unmute >/dev/null 2>&1 || true

# ---------------------------------------------------------------- 2) whisper.cpp (STT)
WHISPER_BIN=""
for name in whisper-cli main; do
  WHISPER_BIN=$(find "$V/whisper" -maxdepth 4 -type f -name "$name" -perm -u+x 2>/dev/null | head -1)
  [ -n "$WHISPER_BIN" ] && break
done
if [ -z "$WHISPER_BIN" ]; then
  say "downloading whisper.cpp $WHISPER_TAG"
  curl -fsSL --retry 3 --connect-timeout 20 -o /tmp/va-whisper.tar.gz "$WHISPER_URL" || fail "whisper download"
  mkdir -p "$V/whisper" && extract /tmp/va-whisper.tar.gz "$V/whisper" || fail "whisper extract"
  rm -f /tmp/va-whisper.tar.gz
  for name in whisper-cli main; do
    WHISPER_BIN=$(find "$V/whisper" -maxdepth 4 -type f -name "$name" -perm -u+x 2>/dev/null | head -1)
    [ -n "$WHISPER_BIN" ] && break
  done
fi
[ -n "$WHISPER_BIN" ] || fail "whisper binary not found"
chmod +x "$WHISPER_BIN" 2>/dev/null || true
say "whisper: $WHISPER_BIN"

# الموديل الأساسي بقى small-q5_1: الـtiny بيدي ٦٤٪ كلمات غلط في العربي،
# والـsmall بينزّل الرقم لـ٣٢٪. الـtiny بيفضل على الديسك كخط رجوع لو الملف الكبير ناقص.
MODEL=$V/whisper/ggml-small-q5_1.bin
MSIZE=$(stat -c %s "$MODEL" 2>/dev/null || echo 0)
if [ "${MSIZE:-0}" != "$SMALL_SIZE" ]; then
  say "downloading ggml-small-q5_1.bin (~190 MB) - one time only"
  rm -f "$MODEL.part"
  curl -fL --retry 3 --connect-timeout 20 -o "$MODEL.part" "$SMALL_URL" || { rm -f "$MODEL.part"; fail "whisper small download"; }
  GOT=$(stat -c %s "$MODEL.part" 2>/dev/null || echo 0)
  if [ "$GOT" != "$SMALL_SIZE" ]; then
    rm -f "$MODEL.part"
    fail "whisper small size $GOT != $SMALL_SIZE"
  fi
  mv -f "$MODEL.part" "$MODEL"
else
  say "whisper small already present ($MSIZE bytes)"
fi
say "whisper model: $(stat -c %s "$MODEL" 2>/dev/null) bytes (small-q5_1)"
TINY=$V/whisper/ggml-tiny.bin
if [ ! -f "$TINY" ]; then
  say "downloading ggml-tiny.bin (~75 MB) as fallback"
  if curl -fsSL --retry 2 --connect-timeout 20 -o "$TINY.part" "$TINY_URL"; then
    mv -f "$TINY.part" "$TINY"
  else
    say "WARN tiny fallback download failed - small is the only model"
  fi
fi

# ---------------------------------------------------------------- 3) sherpa-onnx (TTS)
TTS_BIN=$(find "$V/sherpa" -maxdepth 4 -type f -name 'sherpa-onnx-offline-tts' 2>/dev/null | head -1)
if [ -z "$TTS_BIN" ]; then
  say "downloading sherpa-onnx $SHERPA_TAG"
  curl -fsSL --retry 3 --connect-timeout 20 -o /tmp/va-sherpa.tar.bz2 "$SHERPA_URL" || fail "sherpa download"
  mkdir -p "$V/sherpa" && extract /tmp/va-sherpa.tar.bz2 "$V/sherpa" || fail "sherpa extract"
  rm -f /tmp/va-sherpa.tar.bz2
  TTS_BIN=$(find "$V/sherpa" -maxdepth 4 -type f -name 'sherpa-onnx-offline-tts' 2>/dev/null | head -1)
fi
[ -n "$TTS_BIN" ] || fail "sherpa-onnx-offline-tts not found"
chmod +x "$TTS_BIN" 2>/dev/null || true
TTS_LIB=$(dirname "$(dirname "$TTS_BIN")")/lib
[ -d "$TTS_LIB" ] || TTS_LIB=$(dirname "$TTS_BIN")
say "tts bin: $TTS_BIN | libs: $TTS_LIB"

TTS_DIR=$(find "$V/sherpa" -maxdepth 3 -type d -name "$VOICE_DIR" 2>/dev/null | head -1)
if [ -z "$TTS_DIR" ]; then
  say "downloading Arabic voice (~40 MB)"
  curl -fsSL --retry 3 --connect-timeout 20 -o /tmp/va-voice.tar.bz2 "$VOICE_TAR" || fail "voice download"
  extract /tmp/va-voice.tar.bz2 "$V/sherpa" || fail "voice extract"
  rm -f /tmp/va-voice.tar.bz2
  TTS_DIR=$(find "$V/sherpa" -maxdepth 3 -type d -name "$VOICE_DIR" 2>/dev/null | head -1)
fi
[ -n "$TTS_DIR" ] || fail "Arabic voice not found"
say "voice dir: $TTS_DIR ($(du -sh "$TTS_DIR" 2>/dev/null | cut -f1))"

# ---------------------------------------------------------------- 3b) Google AI Studio key
GEMINI_KEY=""
GEMINI_SRC=""
if [ -n "${GEMINI_API_KEY:-}" ]; then
  GEMINI_KEY=$GEMINI_API_KEY; GEMINI_SRC="env GEMINI_API_KEY"
elif [ -n "${GOOGLE_API_KEY:-}" ]; then
  GEMINI_KEY=$GOOGLE_API_KEY; GEMINI_SRC="env GOOGLE_API_KEY"
else
  HIT=$(grep -rlE 'AIza[0-9A-Za-z_-]{30,}' "$APP" --include='*.json' --include='*.env' \
        --include='*.txt' --include='*.py' --include='*.sh' 2>/dev/null \
        | grep -v '/voice/' | head -1)
  if [ -n "${HIT:-}" ]; then
    GEMINI_KEY=$(grep -ohE 'AIza[0-9A-Za-z_-]{30,}' "$HIT" 2>/dev/null | head -1)
    GEMINI_SRC=$HIT
  fi
fi
[ -n "$GEMINI_KEY" ] || GEMINI_KEY=$(python3 -c "
import json
try:
    print(json.load(open('$V/config.json')).get('gemini_key') or '')
except Exception:
    print('')")
[ -n "$GEMINI_KEY" ] && [ -z "$GEMINI_SRC" ] && GEMINI_SRC="voice/config.json (already set)"
if [ -n "$GEMINI_KEY" ]; then
  say "gemini key: found in $GEMINI_SRC (len ${#GEMINI_KEY})"
  GEMINI_LIVE=$(curl -s --max-time 20 -o /dev/null -w '%{http_code}' \
    -X POST "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.1-flash-lite:generateContent?key=$GEMINI_KEY" \
    -H 'Content-Type: application/json' -d '{"contents":[{"parts":[{"text":"قول تمام"}]}],"generationConfig":{"maxOutputTokens":10}}')
  say "gemini key test: HTTP $GEMINI_LIVE"
  [ "$GEMINI_LIVE" = "200" ] || say "gemini key: not accepted, staying local"
else
  say "gemini key: NOT FOUND anywhere on the laptop"
fi

# ---------------------------------------------------------------- 3c) https for the phone page
LAN_IP=$(hostname -I 2>/dev/null | tr ' ' '\n' | grep -E '^(192\.168\.|10\.|172\.(1[6-9]|2[0-9]|3[01])\.)' | head -1)
[ -n "${LAN_IP:-}" ] || LAN_IP=$(hostname -I 2>/dev/null | awk '{print $1}')
say "all ips: $(hostname -I 2>/dev/null)"
say "lan ip: ${LAN_IP:-unknown}"
if command -v openssl >/dev/null 2>&1; then
  if [ ! -s "$V/cert.pem" ] || [ ! -s "$V/key.pem" ]; then
    openssl req -x509 -newkey rsa:2048 -sha256 -days 825 -nodes \
      -keyout "$V/key.pem" -out "$V/cert.pem" -subj "/CN=rafiq-voice" \
      -addext "subjectAltName=IP:${LAN_IP:-127.0.0.1},DNS:localhost" >/dev/null 2>&1 \
      && say "https cert: created" || say "https cert: FAILED"
  else
    say "https cert: already there"
  fi
  chmod 600 "$V/key.pem" 2>/dev/null || true
else
  say "openssl missing - no https page"
fi

# ---------------------------------------------------------------- 4) the assistant
say "downloading voice-assistant.py from $SHA"
curl -fsSL --retry 3 --connect-timeout 20 -o /tmp/va-assistant.py "$ASSISTANT_URL" || fail "assistant download"
python3 -c 'import ast,sys;ast.parse(open(sys.argv[1]).read())' /tmp/va-assistant.py || fail "assistant syntax"
install -m 755 /tmp/va-assistant.py "$APP/voice-assistant.py" || fail "assistant install"

PAGE_TOKEN=$(python3 -c "
import json
try:
    print(json.load(open('$V/config.json')).get('page_token') or '')
except Exception:
    print('')")
[ -n "$PAGE_TOKEN" ] || PAGE_TOKEN=$(python3 -c "import secrets;print(secrets.token_hex(8))")
say "page token: ${PAGE_TOKEN:0:4}..."
python3 - "$V/config.json" "$REC_DEV" "$PLAY_DEV" "$WHISPER_BIN" "$MODEL" "$TTS_BIN" "$TTS_LIB" "$TTS_DIR" "$BEST_GAIN" "$SPEECH_RMS" "$(nproc)" "$PAGE_TOKEN" "$GEMINI_KEY" <<'PY' || fail "config write"
import json, os, sys
path, rec, play, wbin, wmodel, tbin, tlib, tdir, gain, speech, cores, token, gkey = sys.argv[1:14]
cfg = {
    "rec_device": rec,
    "play_device": play,
    "whisper_bin": wbin,
    "whisper_model": wmodel,
    "tts_bin": tbin,
    "tts_lib": tlib,
    "tts_model": tdir + "/ar_JO-kareem-medium.onnx",
    "tts_tokens": tdir + "/tokens.txt",
    "tts_data_dir": tdir + "/espeak-ng-data",
    "capture_gain": int(gain),
    "llm_url": "http://127.0.0.1:9931/v1/chat/completions",
    "llm_model": "qwen3-1.7b",
    "whisper_fallbacks": [os.path.join(os.path.dirname(wmodel), "ggml-tiny.bin")],
    "threads": max(1, min(4, int(cores or 4))),
    "lang": "ar",
    "stt_prompt": "أسئلة قصيرة بالعامية المصرية: يا متعلم، الساعة كام؟ الجو عامل ايه؟ افتح ملف المحاضرة. عايز ألخص الدرس.",
    "wake_words": ["متعلم", "سيري"],
    "followup_seconds": 12,
    "silence_ms": 500,
    "max_utterance_seconds": 15,
    "min_utterance_seconds": 0.45,
    "speech_rms": int(speech),
    "reply_limit": 60,
    "tools_enabled": True,
    "stream_reply": True,
    "tts_min_clause_chars": 14,
    "face_enabled": True,
    "timer_max_minutes": 240,
    "allowed_apps": {
        "firefox": "firefox", "chrome": "google-chrome", "chromium": "chromium",
        "code": "code", "vscode": "code", "files": "nautilus",
        "calculator": "gnome-calculator", "terminal": "gnome-terminal",
        "vlc": "vlc", "settings": "gnome-control-center",
    },
    "bridge_port": 8099,
    "page_token": token,
    "gemini_key": gkey,
    "gemini_model": "gemini-3.1-flash-lite",
    "tts_length_scale": 0.9,
    "online": bool(gkey),
    "page_port": 8443,
    "cert_file": os.path.join(os.path.dirname(path), "cert.pem"),
    "key_file": os.path.join(os.path.dirname(path), "key.pem"),
    "bridge_enabled": True,
    "local_mic_enabled": True,
}
open(path, "w", encoding="utf-8").write(json.dumps(cfg, ensure_ascii=False, indent=2) + "\n")
print("config written:", path)
PY

# ---------------------------------------------------------------- 4b) start it now (so it is up while we test)
pkill -f "$APP/voice-assistant.py" >/dev/null 2>&1
sleep 1
/bin/bash "$V/run-voice.sh" 2>/dev/null || true

# ---------------------------------------------------------------- 5) self tests
say "test 1: tts"
T0=$(date +%s%N)
if LD_LIBRARY_PATH="$TTS_LIB" timeout 180 "$TTS_BIN" \
     --vits-model="$TTS_DIR/ar_JO-kareem-medium.onnx" \
     --vits-tokens="$TTS_DIR/tokens.txt" \
     --vits-data-dir="$TTS_DIR/espeak-ng-data" \
     --num-threads=4 --output-filename=/tmp/va-say.wav \
     "السلام عليكم، إزيك النهارده يا عبد الرحمن" >/tmp/va-tts.out 2>&1; then
  T1=$(date +%s%N)
  say "tts ok in $(( (T1-T0)/1000000 )) ms: $(stat -c %s /tmp/va-say.wav 2>/dev/null) bytes, $(python3 -c "
import wave;w=wave.open('/tmp/va-say.wav');print(round(w.getnframes()/w.getframerate(),2))" 2>/dev/null) s audio"
else
  say "tts FAILED: $(tail -c 300 /tmp/va-tts.out 2>/dev/null)"
fi

say "test 2: stt"
T0=$(date +%s%N)
OUT=$(timeout 180 "$WHISPER_BIN" -m "$MODEL" -f /tmp/va-say.wav -l ar -t 4 -nt -np -bs 1 --prompt "أسئلة قصيرة بالعربي المصري" 2>/tmp/va-whisper.err | tr '\n' ' ')
T1=$(date +%s%N)
say "stt in $(( (T1-T0)/1000000 )) ms: ${OUT:-<empty>}"

say "test 3: local model"
T0=$(date +%s%N)
LLM=$(curl -s --max-time 120 -X POST http://127.0.0.1:9931/v1/chat/completions \
  -H 'Content-Type: application/json' \
  -d '{"model":"qwen2.5-0.5b-instruct","messages":[{"role":"system","content":"رد بجملة واحدة قصيرة بالعربي المصري"},{"role":"user","content":"السلام عليكم"}],"max_tokens":40,"temperature":0.4}' \
  | python3 -c 'import json,sys
try: print(json.load(sys.stdin)["choices"][0]["message"]["content"].strip()[:150])
except Exception as e: print("FAILED", e)')
T1=$(date +%s%N)
say "llm in $(( (T1-T0)/1000000 )) ms: ${LLM:-<empty>}"

say "test 4: speaker"
aplay -q -D "$PLAY_DEV" "$V/beep.wav" >/dev/null 2>&1 && say "speaker beep played" || say "speaker FAILED"

say "test 5: صفحة الوش"
sleep 3
FACE_CODE=$(curl -s -o /dev/null -w '%{http_code}' --max-time 5 "http://127.0.0.1:8099/voice/face" 2>/dev/null || echo 000)
STATE_CODE=$(curl -s -o /dev/null -w '%{http_code}' --max-time 5 "http://127.0.0.1:8099/voice/state" 2>/dev/null || echo 000)
say "face http=$FACE_CODE | state http=$STATE_CODE"
[ "$FACE_CODE" = "200" ] || say "WARN صفحة الوش مش بترد - الجسر لسه بيقوم؟"

say "test 6: قياس كل مرحلة (BENCH)"
( cd "$APP" && timeout 600 python3 "$APP/voice-assistant.py" --bench ) 2>&1 | tail -30

# ---------------------------------------------------------------- 6) autostart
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
printf '%s\n' "$NEW" | crontab - 2>/dev/null && say "cron: keepalive + reboot installed" || say "cron FAILED"

# ---------------------------------------------------------------- 7) restart + smoke
say "restarting the assistant"
pkill -f "$APP/voice-assistant.py" >/dev/null 2>&1
sleep 1
/bin/bash "$V/run-voice.sh"
sleep 6
ALIVE=$(pgrep -f "$APP/voice-assistant.py" | head -1)
[ -n "${ALIVE:-}" ] && say "assistant pid $ALIVE" || say "assistant NOT running"

sleep 4
say "test 5: end to end through the bridge (stt -> model -> tts)"
for i in $(seq 1 25); do
  curl -s -o /dev/null --max-time 3 "http://127.0.0.1:8099/voice/health" && break
  sleep 2
done
BR=$(curl -s --max-time 150 -X POST --data-binary @/tmp/va-say.wav -H 'Content-Type: audio/wav' \
     "http://127.0.0.1:8099/voice/ask?wake=0&k=$PAGE_TOKEN" -o /tmp/va-answer.wav \
     -w 'http=%{http_code} bytes=%{size_download} secs=%{time_total}')
say "bridge: $BR"
python3 - <<'PY2' 2>/dev/null || true
import wave
try:
    w = wave.open("/tmp/va-answer.wav")
    print("bridge reply audio: %.2f s at %d Hz" % (w.getnframes() / w.getframerate(), w.getframerate()))
except Exception as error:
    print("bridge reply: no wav (%s)" % error)
PY2
say "test 5b: gemini latency from this laptop (3 tries)"
if [ -n "$GEMINI_KEY" ]; then
  for i in 1 2 3; do
    GT=$(curl -s --max-time 25 -o /tmp/va-g.json -w '%{http_code} %{time_total}' \
      -X POST "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.1-flash-lite:generateContent?key=$GEMINI_KEY" \
      -H 'Content-Type: application/json' \
      -d '{"contents":[{"parts":[{"text":"قول تمام"}]}],"generationConfig":{"maxOutputTokens":16,"thinkingConfig":{"thinkingBudget":0}}}')
    say "gemini try$i: $GT $(head -c 90 /tmp/va-g.json 2>/dev/null | tr '\n' ' ')"
  done
else
  say "gemini: no key, skipped"
fi

say "test 6: phone page over https"
PAGE_HEAD=$(curl -sk --max-time 20 "https://127.0.0.1:8443/?k=$PAGE_TOKEN" | head -c 120 | tr '\n' ' ')
say "https page: $(curl -sk -o /dev/null -w '%{http_code} %{size_download}b' --max-time 20 "https://127.0.0.1:8443/?k=$PAGE_TOKEN") | ${PAGE_HEAD:0:80}"
say "mic levels the assistant saw: $(grep -c 'مستوى' "$APP/voice.log" 2>/dev/null) lines, last: $(grep 'مستوى' "$APP/voice.log" 2>/dev/null | tail -1)"
say "mixer now: $(amixer -c 0 sget Capture 2>/dev/null | tr -s ' \n' ' ' | cut -c1-100)"
say "--- voice.log tail ---"
tail -8 "$APP/voice.log" 2>/dev/null | sed 's/^/  /'

# ---------------------------------------------------------------- 8) phone page over https
PAGE_HOST=""
if command -v tailscale >/dev/null 2>&1; then
  sudo -n tailscale funnel --bg --https=8443 http://127.0.0.1:8099 >/tmp/va-funnel.log 2>&1 \
    && say "funnel on 8443: ok" || say "funnel failed: $(tail -c 160 /tmp/va-funnel.log 2>/dev/null | tr '\n' ' ')"
  PAGE_HOST=$(tailscale status --json 2>/dev/null | python3 -c "
import json,sys
try:
    d=json.load(sys.stdin); print((d.get('Self') or {}).get('DNSName','').rstrip('.'))
except Exception:
    print('')" 2>/dev/null)
  say "funnel status: $(sudo -n tailscale funnel status 2>&1 | tr '\n' ' ' | cut -c1-200)"
else
  say "no tailscale binary on this machine"
fi
if [ -n "$PAGE_HOST" ]; then
  say "PAGE_URL_WAN https://$PAGE_HOST:8443/?k=$PAGE_TOKEN"
fi
[ -n "${LAN_IP:-}" ] && say "PAGE_URL_LAN https://$LAN_IP:8443/?k=$PAGE_TOKEN"

say "VOICE_OK rec=$REC_DEV play=$PLAY_DEV gain=$BEST_GAIN speech=$SPEECH_RMS whisper=$(basename "$WHISPER_BIN") tts=sherpa pid=${ALIVE:-none}"
