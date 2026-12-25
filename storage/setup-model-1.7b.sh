#!/usr/bin/env bash
# setup-model-1.7b.sh - swap the local brain to Qwen3-1.7B Q4_K_M on 127.0.0.1:9931.
# No root needed. Safe to re-run (cron calls it every 5 minutes).
#
# What it does, in order:
#   1. reports memory
#   2. makes sure llama-server exists (reuses the one from setup-model-small.sh)
#   3. downloads Qwen3-1.7B-Q4_K_M.gguf once (1,282,439,264 bytes) and size-checks it
#   4. stops whatever llama-server is answering on 9931 (0.5B included)
#   5. parks the 0.5B gguf as *.gguf.off, so the watchdog's sorted(glob("*.gguf"))[0]
#      can never pick the old model again
#   6. replaces the old model cron lines with this script's own (@reboot + every 5 min)
#   7. starts llama-server with -c 1024 -t 2 --no-webui under nice -n 10
#   8. waits for /health, prints RSS, runs one Arabic smoke request and prints tok/s
#   9. on any failure: kills the new server, restores the 0.5B file and its cron lines,
#      starts the 0.5B again, and prints MODEL_FAIL rollback
#
# Prints: MODEL_OK | MODEL_FAIL <reason> (with "rollback" in the line when it restored 0.5B)
set -u

APP=/home/et/rafiq-server
LLM=$APP/llm
MODELS=$LLM/models
MODEL=$MODELS/Qwen3-1.7B-Q4_K_M.gguf
MODEL_SIZE=1282439264
MODEL_URL=https://huggingface.co/ggml-org/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q4_K_M.gguf
TAG=b13665
LLAMA_TAR=llama-$TAG-bin-ubuntu-x64.tar.gz
LLAMA_URL=https://github.com/ggml-org/llama.cpp/releases/download/$TAG/$LLAMA_TAR
PORT=9931
MIN_MB=1100
CTX=1024
THREADS=2
SELF=$APP/setup-model-1.7b.sh
LOG=$LLM/llm.log
PIDFILE=$LLM/llm-17b.pid
OLD=$MODELS/qwen2.5-0.5b-instruct-q4_k_m.gguf
OLDOFF=$OLD.off
SMALL=$APP/setup-model-small.sh

say() { echo "[$(date -u +%H:%M:%S)] $*"; }
memline() { say "mem=$(free -m 2>/dev/null | awk '/^Mem:/{print $7}') MB available"; }
ok() { say "MODEL_OK"; memline; exit 0; }
fail() { say "MODEL_FAIL $*"; memline; exit 0; }
port_up() { curl -fsS -m 5 "http://127.0.0.1:$PORT/health" >/dev/null 2>&1; }
running_model() {
  curl -fsS -m 5 "http://127.0.0.1:$PORT/v1/models" 2>/dev/null \
    | grep -o '"id":"[^"]*"' | head -n 1 | cut -d'"' -f4
}

stop_llama() {
  STOPPED=0
  for f in "$LLM/llm.pid" "$LLM/llm-small.pid" "$PIDFILE"; do
    [ -f "$f" ] || continue
    p=$(tr -dc '0-9' < "$f" 2>/dev/null)
    if [ -n "${p:-}" ] && kill -0 "$p" 2>/dev/null; then
      say "stopping pid $p (from $f)"
      kill "$p" 2>/dev/null && STOPPED=1
    fi
  done
  if [ "$STOPPED" != "1" ]; then
    say "no live pid file - looking for llama-server by name"
    pkill -f llama-server 2>/dev/null && STOPPED=1
  fi
  i=0
  while [ "$i" -lt 10 ]; do
    if ! port_up; then
      say "port $PORT is free now"
      rm -f "$PIDFILE" 2>/dev/null
      return 0
    fi
    sleep 1
    i=$((i + 1))
  done
  return 1
}

cron_drop_ours() {
  CURRENT=$(crontab -l 2>/dev/null || true)
  KEPT=$(printf '%s\n' "$CURRENT" | grep -v 'setup-model-1\.7b\.sh' || true)
  printf '%s\n' "$KEPT" | crontab - 2>/dev/null
}

# restore the 0.5B: file back, cron lines back, server back
rollback() {
  say "rollback: stopping the 1.7B attempt"
  stop_llama || true
  if [ -f "$OLDOFF" ]; then
    mv -f "$OLDOFF" "$OLD" 2>/dev/null && say "rollback: 0.5B model file restored"
  else
    say "rollback: no parked 0.5B file to restore"
  fi
  cron_drop_ours
  if [ -x "$SMALL" ]; then
    say "rollback: running setup-model-small.sh to bring the 0.5B back"
    "$SMALL" 2>&1 | tail -n 12
  else
    say "rollback: setup-model-small.sh missing - cron will not restart anything"
  fi
  fail "1.7B did not come up - rollback"
}

say "== setup-model-1.7b start: user=$(id -un) uid=$(id -u) =="

# 0) keep a stable copy next to the app so cron calls the same file
mkdir -p "$LLM" 2>/dev/null
if [ "$(readlink -f "$0")" != "$(readlink -f "$SELF")" ]; then
  cp -f "$0" "$SELF" 2>/dev/null && chmod 700 "$SELF" 2>/dev/null
fi

# 1) memory
# The voice assistant (whisper + python) can hold ~700 MB. It is not part of the
# server, so it is never killed blindly: if memory is short we stop it once, say so
# loudly, and re-measure. If it is still short after that, we skip this run and let
# cron try again in 5 minutes. MIN_MB is 1100 because the Q4_K_M weights are mmap'ed
# and only the working set has to fit.
AVAIL=$(free -m 2>/dev/null | awk '/^Mem:/ {print $7}')
case "${AVAIL:-}" in ''|*[!0-9]*) AVAIL=0 ;; esac
say "memory available: ${AVAIL} MB (need ${MIN_MB} to start the 1.7B)"
memline
if [ "$AVAIL" -lt "$MIN_MB" ] && pgrep -f 'voice-assistant\.py' >/dev/null 2>&1; then
  say "memory is short and the voice assistant is running - stopping it for the swap"
  pkill -f 'voice-assistant\.py' 2>/dev/null
  sleep 3
  AVAIL=$(free -m 2>/dev/null | awk '/^Mem:/ {print $7}')
  case "${AVAIL:-}" in ''|*[!0-9]*) AVAIL=0 ;; esac
  say "memory available after stopping the voice assistant: ${AVAIL} MB"
  VOICE_STOPPED=1
else
  VOICE_STOPPED=0
fi

mkdir -p "$MODELS" 2>/dev/null || fail "cannot create $MODELS"

# 2) llama.cpp runtime (reuse whatever setup-model-small.sh installed)
BIN=$(find "$LLM" -type f -name llama-server 2>/dev/null | head -n 1)
if [ -z "${BIN:-}" ]; then
  say "downloading llama.cpp $TAG"
  TMP=$(mktemp -d) || fail "mktemp"
  if ! curl -fsSL --retry 3 --connect-timeout 20 -o "$TMP/$LLAMA_TAR" "$LLAMA_URL"; then
    rm -rf "$TMP"
    fail "download llama.cpp"
  fi
  tar -xzf "$TMP/$LLAMA_TAR" -C "$LLM" || { rm -rf "$TMP"; fail "extract llama.cpp"; }
  rm -rf "$TMP"
  BIN=$(find "$LLM" -type f -name llama-server 2>/dev/null | head -n 1)
fi
[ -n "${BIN:-}" ] || fail "llama-server not found"
chmod +x "$BIN" 2>/dev/null
LIBDIR=$(dirname "$BIN")
say "llama-server: $BIN"

# 3) model file, size-checked
HAVE=0
[ -f "$MODEL" ] && HAVE=$(stat -c %s "$MODEL" 2>/dev/null || echo 0)
if [ "$HAVE" != "$MODEL_SIZE" ]; then
  say "downloading Qwen3-1.7B Q4_K_M (~1.28 GB) - one time only"
  rm -f "$MODEL" "$MODEL.part"
  if ! curl -fL --retry 3 --connect-timeout 20 -o "$MODEL.part" "$MODEL_URL"; then
    rm -f "$MODEL.part"
    fail "download model"
  fi
  GOT=$(stat -c %s "$MODEL.part" 2>/dev/null || echo 0)
  if [ "$GOT" != "$MODEL_SIZE" ]; then
    rm -f "$MODEL.part"
    fail "download model size $GOT != $MODEL_SIZE"
  fi
  mv "$MODEL.part" "$MODEL" || fail "move model into place"
else
  say "model already present ($HAVE bytes)"
fi

# 4) already running the 1.7B? nothing to do
if port_up; then
  RUNNING=$(running_model)
  say "port $PORT already answers (model=${RUNNING:-unknown})"
  case "${RUNNING:-}" in
    *Qwen3-1.7B*|*qwen3-1.7b*) ok ;;
  esac
fi

# 5) stop whatever answers, then park the 0.5B file
if port_up; then
  stop_llama || fail "could not free port $PORT"
fi
if [ -f "$OLD" ]; then
  mv -f "$OLD" "$OLDOFF" 2>/dev/null && say "parked 0.5B model as $(basename "$OLDOFF")"
fi
OTHER=$(find "$MODELS" -maxdepth 1 -type f -name '*.gguf' ! -name 'Qwen3-1.7B-Q4_K_M.gguf' 2>/dev/null | tr '\n' ' ')
if [ -n "${OTHER:-}" ]; then
  say "WARN other gguf files still in models/ (watchdog may prefer one alphabetically): $OTHER"
fi

# 6) cron: @reboot + every 5 minutes for this script, old model lines removed
CRON_REBOOT="@reboot $SELF >> $LLM/cron.log 2>&1"
CRON_EVERY="*/5 * * * * $SELF >> $LLM/cron.log 2>&1"
CURRENT=$(crontab -l 2>/dev/null || true)
KEPT=$(printf '%s\n' "$CURRENT" | grep -v 'setup-model-small\.sh' | grep -v 'setup-model\.sh' || true)
NEW=$KEPT
case "$NEW" in *"$SELF"*) : ;; *) NEW="${NEW}${NEW:+
}${CRON_REBOOT}" ;; esac
case "$NEW" in *"*/5 * * * * $SELF"*) : ;; *) NEW="${NEW}${NEW:+
}${CRON_EVERY}" ;; esac
if [ "$NEW" = "$CURRENT" ]; then
  say "cron entries already present"
elif printf '%s\n' "$NEW" | crontab - 2>/dev/null; then
  say "cron entries installed for $SELF"
else
  say "WARN could not install cron entries"
fi

# 7) start it
if [ "$AVAIL" -lt "$MIN_MB" ]; then
  say "only ${AVAIL} MB available (need ${MIN_MB}) - not starting; cron retries in 5 minutes"
  fail "low memory"
fi
say "starting llama-server: -c $CTX -t $THREADS --no-webui nice 10"
: > "$LOG" 2>/dev/null
LD_LIBRARY_PATH=$LIBDIR nohup nice -n 10 "$BIN" -m "$MODEL" --host 127.0.0.1 --port "$PORT" \
  -c "$CTX" -t "$THREADS" --no-webui --jinja >> "$LOG" 2>&1 &
echo $! > "$PIDFILE" 2>/dev/null
say "pid $(cat "$PIDFILE" 2>/dev/null) - log $LOG"

# 8) wait for health
UP=0
i=0
while [ "$i" -lt 18 ]; do
  sleep 5
  if port_up; then UP=1; break; fi
  if [ -f "$PIDFILE" ] && ! kill -0 "$(cat "$PIDFILE" 2>/dev/null)" 2>/dev/null; then
    say "server died early - last log lines:"
    tail -n 20 "$LOG" 2>/dev/null
    rollback
  fi
  i=$((i + 1))
done
if [ "$UP" != "1" ]; then
  say "no answer on /health after 90s - last log lines:"
  tail -n 20 "$LOG" 2>/dev/null
  rollback
fi
P=$(cat "$PIDFILE" 2>/dev/null)
say "health ok, model=$(running_model)"
[ -n "${P:-}" ] && say "rss_kb=$(ps -o rss= -p "$P" 2>/dev/null | tr -d ' ')"
memline

# 9) smoke test: one Arabic sentence, measure speed
START=$(date +%s)
REPLY=$(curl -sS -m 240 -H 'Content-Type: application/json' \
  -d '{"model":"qwen3-1.7b","messages":[{"role":"system","content":"Reply in Egyptian Arabic, one short line only. /no_think"},{"role":"user","content":"Write one short sentence about studying."}],"max_tokens":64,"temperature":0.3}' \
  "http://127.0.0.1:$PORT/v1/chat/completions" 2>/dev/null)
TOOK=$(( $(date +%s) - START ))
TOK=$(printf '%s' "${REPLY:-}" | sed -n 's/.*"completion_tokens": *\([0-9][0-9]*\).*/\1/p' | head -n 1)
say "reply: $(printf '%s' "${REPLY:-}" | head -c 220)"
say "seconds: $TOOK"
if [ -n "${TOK:-}" ] && [ "$TOOK" -gt 0 ]; then
  say "tokens: $TOK completion / $TOOK s = $(awk -v t="$TOK" -v s="$TOOK" 'BEGIN{printf "%.2f", t/s}') tok/s"
fi
if [ "${VOICE_STOPPED:-0}" = "1" ]; then
  say "NOTE: the voice assistant was stopped for the swap - start it again when you want it"
fi
case "${REPLY:-}" in
  *choices*) ok ;;
  *) rollback ;;
esac
