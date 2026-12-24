#!/usr/bin/env bash
# setup-model.sh - install a small local LLM for the Rafiq bot (no root needed).
#   llama.cpp (b13665, Ubuntu x64 build) + Qwen2.5-1.5B-Instruct Q4_K_M
#   served on http://127.0.0.1:9931 with an OpenAI-compatible API.
# Safe to re-run: it checks memory, the binary, the model file and the port first.
# Never touches mutaalim-storage. Prints: SKIP low memory | MODEL_OK | MODEL_FAIL <reason>
set -u

APP=/home/et/rafiq-server
LLM=$APP/llm
MODELS=$LLM/models
MODEL=$MODELS/qwen2.5-1.5b-instruct-q4_k_m.gguf
MODEL_SIZE=1117320736
TAG=b13665
LLAMA_TAR=llama-$TAG-bin-ubuntu-x64.tar.gz
LLAMA_URL=https://github.com/ggml-org/llama.cpp/releases/download/$TAG/$LLAMA_TAR
MODEL_URL=https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf
PORT=9931
MIN_MB=2000
SELF=$APP/setup-model.sh
LOG=$LLM/llm.log
PIDFILE=$LLM/llm.pid

say() { echo "[$(date -u +%H:%M:%S)] $*"; }
ok() { say "MODEL_OK"; exit 0; }
fail() { say "MODEL_FAIL $*"; exit 0; }
port_up() { curl -fsS -m 5 "http://127.0.0.1:$PORT/health" >/dev/null 2>&1; }

say "== setup-model start: user=$(id -un) uid=$(id -u) =="

# 0) keep a stable copy next to the app so cron can call the same script
mkdir -p "$LLM" 2>/dev/null
if [ "$(readlink -f "$0")" != "$(readlink -f "$SELF")" ]; then
  cp -f "$0" "$SELF" 2>/dev/null && chmod 700 "$SELF" 2>/dev/null
fi

# 1) memory gate - never install a 1.1 GB model on a machine that cannot hold it
AVAIL=$(free -m 2>/dev/null | awk '/^Mem:/ {print $7}')
case "${AVAIL:-}" in ''|*[!0-9]*) AVAIL=0 ;; esac
say "memory available: ${AVAIL} MB (need ${MIN_MB})"
if [ "$AVAIL" -lt "$MIN_MB" ]; then
  say "SKIP low memory"
  exit 0
fi

mkdir -p "$MODELS" 2>/dev/null || fail "cannot create $MODELS"

# 2) llama.cpp runtime
BIN=$(find "$LLM" -type f -name llama-server 2>/dev/null | head -n 1)
if [ -z "${BIN:-}" ]; then
  say "downloading llama.cpp $TAG"
  TMP=$(mktemp -d) || fail "mktemp"
  if ! curl -fsSL --retry 3 --connect-timeout 20 -o "$TMP/$LLAMA_TAR" "$LLAMA_URL"; then
    rm -rf "$TMP"
    fail "FAIL download llama.cpp"
  fi
  if ! tar -xzf "$TMP/$LLAMA_TAR" -C "$LLM"; then
    rm -rf "$TMP"
    fail "FAIL extract llama.cpp"
  fi
  rm -rf "$TMP"
  BIN=$(find "$LLM" -type f -name llama-server 2>/dev/null | head -n 1)
fi
[ -n "${BIN:-}" ] || fail "llama-server not found after extract"
chmod +x "$BIN" 2>/dev/null
LIBDIR=$(dirname "$BIN")
say "llama-server: $BIN"

# 3) model file, size checked before use
HAVE=0
if [ -f "$MODEL" ]; then
  HAVE=$(stat -c %s "$MODEL" 2>/dev/null || echo 0)
fi
if [ "$HAVE" != "$MODEL_SIZE" ]; then
  say "downloading model (~1.12 GB)"
  rm -f "$MODEL" "$MODEL.part"
  if ! curl -fL --retry 3 --connect-timeout 20 -o "$MODEL.part" "$MODEL_URL"; then
    rm -f "$MODEL.part"
    fail "FAIL download model"
  fi
  GOT=$(stat -c %s "$MODEL.part" 2>/dev/null || echo 0)
  if [ "$GOT" != "$MODEL_SIZE" ]; then
    rm -f "$MODEL.part"
    fail "FAIL download model size $GOT != $MODEL_SIZE"
  fi
  mv "$MODEL.part" "$MODEL" || fail "FAIL move model into place"
else
  say "model already present ($HAVE bytes)"
fi

# 4) start it with nohup if it is not already answering
if port_up; then
  say "already running on port $PORT - not starting another one"
else
  say "starting llama-server on 127.0.0.1:$PORT"
  : > "$LOG" 2>/dev/null
  LD_LIBRARY_PATH=$LIBDIR nohup "$BIN" -m "$MODEL" --host 127.0.0.1 --port "$PORT" \
    -c 2048 -t 2 --no-webui >> "$LOG" 2>&1 &
  echo $! > "$PIDFILE" 2>/dev/null
  say "pid $(cat "$PIDFILE" 2>/dev/null) - log $LOG"
fi

# 5) cron: @reboot + every 5 minutes (the script is a no-op while it answers)
CRON_REBOOT="@reboot $SELF >> $LLM/cron.log 2>&1"
CRON_EVERY="*/5 * * * * $SELF >> $LLM/cron.log 2>&1"
CURRENT=$(crontab -l 2>/dev/null || true)
NEW=$CURRENT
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
  -d '{"model":"qwen2.5-1.5b-instruct","messages":[{"role":"user","content":"Write one short Arabic sentence about studying."}],"max_tokens":48}' \
  "http://127.0.0.1:$PORT/v1/chat/completions" 2>/dev/null)
TOOK=$(( $(date +%s) - START ))
say "reply: $(printf '%s' "${REPLY:-}" | head -c 200)"
say "seconds: $TOOK"
case "${REPLY:-}" in
  *choices*) ok ;;
  *) fail "chat completion returned nothing usable" ;;
esac
