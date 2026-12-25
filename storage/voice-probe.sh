#!/usr/bin/env bash
# voice-probe.sh - full inventory of the voice assistant on the Rafiq laptop.
# Read only: downloads nothing, installs nothing, changes nothing.
# Keys and tokens are stripped from the output before printing.
# Prints: VOICE_PROBE_OK
set -u

APP=/home/et/rafiq-server
V=$APP/voice
say() { echo "[$(date -u +%H:%M:%S)] $*"; }

bytes_of() { du -b "$1" 2>/dev/null | awk '{print $1}'; }
human() { awk -v b="${1:-0}" 'BEGIN{printf "%.2f MiB (%.3f GB)", b/1048576, b/1073741824}'; }
file_line() {
  if [ -e "$1" ]; then
    local b; b=$(bytes_of "$1")
    printf '  %-58s %s\n' "$1" "$(human "$b")"
  else
    printf '  %-58s %s\n' "$1" "MISSING"
  fi
}

say "== voice-probe: user=$(id -un) uid=$(id -u) host=$(hostname 2>/dev/null) =="
say "kernel: $(uname -sr) | python3: $(python3 -V 2>&1)"
say "cores: $(nproc) | load: $(cut -d' ' -f1-3 /proc/loadavg) | uptime: $(cut -d' ' -f1 /proc/uptime)s"
say "mem: $(awk '/MemTotal/{t=$2}/MemAvailable/{a=$2}END{printf "total %.2f GB, available %.2f GB", t/1048576, a/1048576}' /proc/meminfo)"
say "swap: $(free -m 2>/dev/null | awk '/Swap:/{printf "%s MB", $2}')"
say "disk /: $(df -h / 2>/dev/null | awk 'NR==2{print $4" free of "$2}')"

say "-- 1) llm models --"
if [ -d "$APP/llm/models" ]; then
  ls -la "$APP/llm/models" 2>/dev/null | head -20
  find "$APP/llm/models" -maxdepth 1 -name '*.gguf' -printf '%s\t%p\n' 2>/dev/null | sort -n | while IFS=$'\t' read -r s p; do
    printf '  %-58s %s\n' "$(basename "$p")" "$(human "$s")"
  done
else
  echo "  (missing $APP/llm/models)"
fi

say "-- 2) assistant components in $V --"
for f in \
  "$V/whisper/whisper-cli" \
  "$V/whisper/ggml-tiny.bin" \
  "$V/whisper/ggml-base.bin" \
  "$V/whisper/ggml-small-q5_1.bin" \
  "$V/whisper/ggml-small.bin" \
  "$V/whisper/ggml-medium-q5_0.bin" \
  "$APP/llm/whisper/ggml-tiny.bin" \
  "$APP/llm/whisper/ggml-base.bin" \
  "$APP/llm/whisper/ggml-small-q5_1.bin" \
  ; do file_line "$f"; done

say "-- 3) large model files (>10 MiB) --"
find "$APP" /usr/share /opt /home/et -xdev -type f \
  \( -name '*.gguf' -o -name '*.bin' -o -name '*.onnx' -o -name '*.pth' -o -name '*.pt' -o -name '*.onnx.data' \) \
  -size +10M 2>/dev/null | head -60 | while read -r f; do
    printf '  %10s  %s\n' "$(bytes_of "$f")" "$f"
  done

say "-- 4) sherpa and piper (voice) --"
ls -d "$V"/sherpa/* 2>/dev/null | head -10
for d in "$V"/sherpa/vits-piper-* "$V"/sherpa/*kokoro* "$V"/sherpa/*nabra*; do
  [ -d "$d" ] || continue
  echo "  dir: $d  ($(du -sh "$d" 2>/dev/null | cut -f1))"
  ls -la "$d" 2>/dev/null | head -8
done

say "-- 5) tools present --"
for tool in arecord aplay amixer pactl espeak-ng espeak whisper whisper-cli sherpa-onnx-offline-tts llama-server llama-cli xdg-open ffmpeg; do
  path=$(command -v "$tool" 2>/dev/null || true)
  if [ -n "$path" ]; then echo "  $tool: $path"; else echo "  $tool: MISSING"; fi
done

say "-- 6) python packages --"
for py in python3 "$APP/.venv/bin/python" "$V/.venv/bin/python"; do
  [ -x "$py" ] || command -v "$py" >/dev/null 2>&1 || continue
  echo "  == $py ($("$py" -V 2>&1))"
  "$py" -m pip list 2>/dev/null | grep -iE 'torch|faster|onnx|numpy|kokoro|transformers|misaki|soundfile|ctranslate' | sed 's/^/    /' || echo "    (pip list not available)"
done

say "-- 7) running now (top 12 by RSS) --"
ps -eo pid,rss,etime,args --sort=-rss 2>/dev/null | head -13

say "-- 8) expected ports --"
(ss -ltnp 2>/dev/null || netstat -ltnp 2>/dev/null) | grep -E ':(9931|8099|8443|8088)\b' || echo "  (none of these ports is open)"

say "-- 9) cron and systemd (who runs the watchdog) --"
crontab -l 2>/dev/null | head -20 || echo "  (no crontab for this user)"
systemctl list-units --type=service --state=running --no-pager 2>/dev/null | grep -iE 'llama|voice|rafiq|mutaalim|storage|bot' || echo "  (no matching services)"
for u in llama-voice llama-qwen3 mutaalim-storage mutaalim-bot; do
  if systemctl list-unit-files 2>/dev/null | grep -q "^$u"; then
    echo "  unit $u: $(systemctl is-enabled "$u" 2>/dev/null)/$(systemctl is-active "$u" 2>/dev/null)"
  fi
done

say "-- 10) watchdog: how it picks the model --"
grep -nE 'gguf|llama-server|9931|models' "$APP/watchdog.py" 2>/dev/null | head -15 || echo "  (no watchdog.py)"

say "-- 11) display and audio --"
echo "  DISPLAY=${DISPLAY:-<empty>} WAYLAND_DISPLAY=${WAYLAND_DISPLAY:-<empty>} XDG_RUNTIME_DIR=${XDG_RUNTIME_DIR:-<empty>}"
echo "  session: $(loginctl list-sessions --no-legend 2>/dev/null | head -3 || echo 'loginctl not available')"
if [ -d /dev/snd ]; then ls -l /dev/snd 2>/dev/null | head -8; else echo "  no /dev/snd"; fi
(arecord -l 2>&1 | head -8) || true
(aplay -l 2>&1 | head -8) || true

say "-- 12) assistant config (no secrets) --"
python3 - <<'PYEOF' 2>/dev/null || echo "  (no config.json)"
import json
path = "/home/et/rafiq-server/voice/config.json"
try:
    cfg = json.load(open(path, encoding="utf-8"))
except Exception as exc:
    print("  (no config: %r)" % (exc,))
    raise SystemExit
secret = ("key", "token", "secret", "pass", "cert")
for key in sorted(cfg):
    value = cfg[key]
    if any(word in key.lower() for word in secret):
        value = "<redacted len=%d>" % len(str(value))
    print("  %s = %r" % (key, value))
PYEOF

say "-- 13) last 15 lines of voice.log --"
tail -15 "$APP/voice.log" 2>/dev/null || echo "  (no log)"

say "-- summary --"
echo "CORES=$(nproc) MEM_AVAIL_MB=$(awk '/MemAvailable/{print int($2/1024)}' /proc/meminfo) DISK_FREE_GB=$(df -BG / 2>/dev/null | awk 'NR==2{gsub("G","",$4); print $4}')"
echo "VOICE_PROBE_OK"
