#!/usr/bin/env bash
# setup-model-small.sh - the same local LLM setup, with the 0.5B model (no root needed).
#   llama.cpp (b13665, Ubuntu x64 build) + Qwen2.5-0.5B-Instruct Q4_K_M (491,400,032 bytes)
#   served on http://127.0.0.1:9931 with an OpenAI-compatible API.
# Safe to re-run: it checks the binary, the model file, cron and the port first.
# Downloads always; the memory gate (900 MB) only decides whether to *start* the server.
# Shares port 9931 and llm/llm.log with setup-model.sh, so only one of the two can run:
#   if another llama-server answers on the port, this script stops it (pid file first, then
#   pkill -f llama-server) and starts the small model instead, and it replaces the big
#   model's cron lines with its own.
# Never touches mutaalim-storage.
# Prints: SKIP low memory, model downloaded | SKIP another model is running | MODEL_OK | MODEL_FAIL <reason>
set -u

APP=/home/et/rafiq-server
LLM=$APP/llm
MODELS=$LLM/models
MODEL=$MODELS/qwen2.5-0.5b-instruct-q4_k_m.gguf
MODEL_SIZE=491400032
TAG=b13665
LLAMA_TAR=llama-$TAG-bin-ubuntu-x64.tar.gz
LLAMA_URL=https://github.com/ggml-org/llama.cpp/releases/download/$TAG/$LLAMA_TAR
MODEL_URL=https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf
PORT=9931
MIN_MB=900
SELF=$APP/setup-model-small.sh
LOG=$LLM/llm.log
PIDFILE=$LLM/llm-small.pid
BIGPID=$LLM/llm.pid

say() { echo "[$(date -u +%H:%M:%S)] $*"; }
memline() { say "mem=$(free -m 2>/dev/null | awk '/^Mem:/{print $7}') MB free"; }
ok() { say "MODEL_OK"; memline; exit 0; }
fail() { say "MODEL_FAIL $*"; memline; exit 0; }
skip_low() { say "SKIP low memory, model downloaded"; memline; exit 0; }
port_up() { curl -fsS -m 5 "http://127.0.0.1:$PORT/health" >/dev/null 2>&1; }
running_model() {
  curl -fsS -m 5 "http://127.0.0.1:$PORT/v1/models" 2>/dev/null \
    | grep -o '"id":"[^"]*"' | head -n 1 | cut -d'"' -f4
}

# Stops any other llama-server on the port. Never touches anything else: the pid file first,
# and only then pkill by name when the file is missing or its pid is already dead.
stop_other_model() {
  STOPPED=0
  for f in "$BIGPID" "$PIDFILE"; do
    [ -f "$f" ] || continue
    p=$(tr -dc '0-9' < "$f" 2>/dev/null)
    if [ -n "${p:-}" ] && kill -0 "$p" 2>/dev/null; then
      say "stopping pid $p (from $f)"
      kill "$p" 2>/dev/null && STOPPED=1
      break
    fi
  done
  if [ "$STOPPED" != "1" ]; then
    say "no live pid file - looking for llama-server by name"
    pkill -f llama-server 2>/dev/null && STOPPED=1
  fi
  i=0
  while [ "$i" -lt 10 ]; do
    if ! port_up; then
      rm -f "$BIGPID" 2>/dev/null
      say "port $PORT is free now"
      return 0
    fi
    sleep 1
    i=$((i + 1))
  done
  return 1
}

say "== setup-model start: user=$(id -un) uid=$(id -u) =="

# 0) keep a stable copy next to the app so cron can call the same script
mkdir -p "$LLM" 2>/dev/null
if [ "$(readlink -f "$0")" != "$(readlink -f "$SELF")" ]; then
  cp -f "$0" "$SELF" 2>/dev/null && chmod 700 "$SELF" 2>/dev/null
fi

# 1) memory - measured here, but it only gates *starting* (step 5), never downloading
AVAIL=$(free -m 2>/dev/null | awk '/^Mem:/ {print $7}')
case "${AVAIL:-}" in ''|*[!0-9]*) AVAIL=0 ;; esac
say "memory available: ${AVAIL} MB (need ${MIN_MB} to start)"

mkdir -p "$MODELS" 2>/dev/null || fail "cannot create $MODELS"

# 2) llama.cpp runtime
BIN=$(find "$LLM" -type f -name llama-server 2>/dev/null | head -n 1)
if [ -z "${BIN:-}" ]; then
  say "downloading llama.cpp $TAG"
  TMP=$(mktemp -d) || fail "mktemp"
  if ! curl -fsSL --retry 3 --connect-timeout 20 -o "$TMP/$LLAMA_TAR" "$LLAMA_URL"; then
    rm -rf "$TMP"
    fail "download llama.cpp"
  fi
  if ! tar -xzf "$TMP/$LLAMA_TAR" -C "$LLM"; then
    rm -rf "$TMP"
    fail "extract llama.cpp"
  fi
  rm -rf "$TMP"
  BIN=$(find "$LLM" -type f -name llama-server 2>/dev/null | head -n 1)
fi
[ -n "${BIN:-}" ] || fail "llama-server not found after extract"
chmod +x "$BIN" 2>/dev/null
LIBDIR=$(dirname "$BIN")
say "llama-server: $BIN"

# 3) model file, size checked before use (downloaded once, kept even if memory is low)
HAVE=0
if [ -f "$MODEL" ]; then
  HAVE=$(stat -c %s "$MODEL" 2>/dev/null || echo 0)
fi
if [ "$HAVE" != "$MODEL_SIZE" ]; then
  say "downloading model (~0.49 GB)"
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

# 4) cron: @reboot + every 5 minutes, installed before the gate so a low-memory run still retries
CRON_REBOOT="@reboot $SELF >> $LLM/cron.log 2>&1"
CRON_EVERY="*/5 * * * * $SELF >> $LLM/cron.log 2>&1"
CURRENT=$(crontab -l 2>/dev/null || true)
# drop the big model's cron lines (this grep does not match setup-model-small.sh), keep the rest
KEPT=$(printf '%s\n' "$CURRENT" | grep -v 'setup-model\.sh' || true)
REMOVED=$(( $(printf '%s\n' "$CURRENT" | grep -c 'setup-model\.sh' || true) ))
if [ "${REMOVED:-0}" -gt 0 ]; then
  say "removing $REMOVED cron line(s) of setup-model.sh"
fi
NEW=$KEPT
case "$NEW" in *"$SELF"*) : ;; *) NEW="${NEW}${NEW:+
}${CRON_REBOOT}" ;; esac
case "$NEW" in *"*/5 * * * * $SELF"*) : ;; *) NEW="${NEW}${NEW:+
}${CRON_EVERY}" ;; esac
if [ "$NEW" = "$CURRENT" ]; then
  say "cron entries already present"
else
  if printf '%s\n' "$NEW" | crontab - 2>/dev/null; then
    say "cron entries installed"
  else
    say "WARN could not install cron entries"
  fi
fi

# 5) start it with nohup if it is not already answering - this is the only step the gate blocks
if port_up; then
  RUNNING=$(running_model)
  say "port $PORT already answers (model=${RUNNING:-unknown})"
  case "${RUNNING:-}" in
    *qwen2.5-0.5b*) say "already running the small model - not starting another one" ;;
    *)
      say "another model is running - stopping it to start the small one"
      if ! stop_other_model; then
        say "port $PORT still answers after 10s"
        fail "could not stop the other model on port $PORT"
      fi
      ;;
  esac
fi
if ! port_up; then
  if [ "$AVAIL" -lt "$MIN_MB" ]; then
    skip_low
  fi
  say "starting llama-server on 127.0.0.1:$PORT"
  : > "$LOG" 2>/dev/null
  LD_LIBRARY_PATH=$LIBDIR nohup "$BIN" -m "$MODEL" --host 127.0.0.1 --port "$PORT" \
    -c 2048 -t 2 --no-webui >> "$LOG" 2>&1 &
  echo $! > "$PIDFILE" 2>/dev/null
  say "pid $(cat "$PIDFILE" 2>/dev/null) - log $LOG"
fi

# 6) smoke test on the OpenAI-compatible endpoint
START=$(date +%s)
UP=0
i=0
while [ "$i" -lt 12 ]; do
  sleep 5
  if port_up; then
    UP=1
    break
  fi
  i=$((i + 1))
done
if [ "$UP" != "1" ]; then
  say "no answer on /health after 60s - last log lines:"
  tail -n 20 "$LOG" 2>/dev/null
  fail "llm not healthy"
fi
REPLY=$(curl -sS -m 180 -H 'Content-Type: application/json' \
  -d '{"model":"qwen2.5-0.5b-instruct","messages":[{"role":"user","content":"Write one short Arabic sentence about studying."}],"max_tokens":48}' \
  "http://127.0.0.1:$PORT/v1/chat/completions" 2>/dev/null)
TOOK=$(( $(date +%s) - START ))
TOK=$(printf '%s' "${REPLY:-}" | sed -n 's/.*"completion_tokens": *\([0-9][0-9]*\).*/\1/p' | head -n 1)
say "reply: $(printf '%s' "${REPLY:-}" | head -c 200)"
say "seconds: $TOOK"
if [ -n "${TOK:-}" ] && [ "$TOOK" -gt 0 ]; then
  say "tokens: $TOK completion / $TOOK s = $(awk -v t="$TOK" -v s="$TOOK" 'BEGIN{printf "%.2f", t/s}') tok/s"
else
  say "tokens: unknown (no usage in the reply) / $TOOK s"
fi
case "${REPLY:-}" in
  *choices*) ok ;;
  *) fail "chat completion returned nothing usable" ;;
esac
