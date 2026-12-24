#!/usr/bin/env bash
# voice-probe.sh - report which audio tools exist on this machine.
# Read-only: downloads nothing, installs nothing, changes nothing.
# Prints: VOICE_PROBE_OK
set -u

APP=/home/et/rafiq-server
say() { echo "[$(date -u +%H:%M:%S)] $*"; }

say "== voice-probe: user=$(id -un) uid=$(id -u) =="
say "kernel: $(uname -sr) / python: $(python3 -V 2>&1)"

say "-- tools --"
for tool in arecord aplay ffmpeg espeak-ng espeak whisper whisper-cpp sox parec pactl; do
  path=$(command -v "$tool" 2>/dev/null || true)
  if [ -n "$path" ]; then
    echo "  $tool: $path"
  else
    echo "  $tool: MISSING"
  fi
done

say "-- recording devices: arecord -l --"
if command -v arecord >/dev/null 2>&1; then
  arecord -l 2>&1 | head -20
else
  echo "  arecord not installed"
fi

say "-- playback devices: aplay -l --"
if command -v aplay >/dev/null 2>&1; then
  aplay -l 2>&1 | head -20
else
  echo "  aplay not installed"
fi

say "-- /dev/snd --"
if [ -d /dev/snd ]; then
  ls -l /dev/snd 2>&1 | head -20
else
  echo "  no /dev/snd"
fi

say "-- python modules --"
for module in wave audioop array; do
  if python3 -c "import $module" 2>/dev/null; then
    echo "  $module: ok"
  else
    echo "  $module: MISSING"
  fi
done

say "-- whisper models already on disk --"
if [ -d "$APP/llm/whisper" ]; then
  ls -l "$APP/llm/whisper" 2>/dev/null | head -10
else
  echo "  no $APP/llm/whisper directory"
fi

say "-- disk --"
df -h / 2>/dev/null | tail -2

say "-- memory --"
free -m 2>/dev/null | head -3

say "VOICE_PROBE_OK"
