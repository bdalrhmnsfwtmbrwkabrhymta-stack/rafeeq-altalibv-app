#!/usr/bin/env bash
# setup-model.sh - install a small local LLM for the Rafiq bot.
#   llama.cpp (b13665, Ubuntu x64 build) + Qwen2.5-1.5B-Instruct Q4_K_M
#   served on http://127.0.0.1:9931 with an OpenAI-compatible API.
# Safe to re-run. Never touches mutaalim-storage.
# Prints one of: SKIP low memory | MODEL_OK | MODEL_FAIL <reason>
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
UNIT=/etc/systemd/system/rafiq-llm.service
STAGED=$APP/rafiq-llm.service
PORT=9931
MIN_MB=2000

say() { echo "[$(date -u +%H:%M:%S)] $*"; }
ok() { say "MODEL_OK"; exit 0; }
fail() { say "MODEL_FAIL $*"; exit 0; }

say "== setup-model start: user=$(id -un) uid=$(id -u) =="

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

# 4) unit file - staged next to the app, installed below
cat > "$STAGED" <<UNIT
[Unit]
Description=Rafiq local LLM (llama.cpp, Qwen2.5-1.5B-Instruct Q4_K_M)
After=network-online.target

[Service]
Type=simple
User=et
Group=et
WorkingDirectory=$APP
Environment=LD_LIBRARY_PATH=$LIBDIR
ExecStart=$BIN -m $MODEL --host 127.0.0.1 --port $PORT -c 2048 -t 2 --no-webui
Restart=on-failure
RestartSec=3
MemoryMax=2200M

[Install]
WantedBy=multi-user.target
UNIT
say "unit staged at $STAGED"

# 5) install + start - needs root; sudo -n only (never prompts)
SUDO=""
if [ "$(id -u)" -ne 0 ]; then
  SUDO="sudo -n"
fi
if $SUDO install -m 644 "$STAGED" "$UNIT" 2>/dev/null; then
  $SUDO systemctl daemon-reload >/dev/null 2>&1
  if ! $SUDO systemctl enable --now rafiq-llm >/dev/null 2>&1; then
    fail "systemctl enable --now rafiq-llm failed"
  fi
else
  fail "needs_root: install -m 644 $STAGED $UNIT && systemctl daemon-reload && systemctl enable --now rafiq-llm"
fi

# 6) smoke test on the OpenAI-compatible endpoint
START=$(date +%s)
UP=0
i=0
while [ "$i" -lt 12 ]; do
  sleep 5
  if curl -fsS -m 10 "http://127.0.0.1:$PORT/health" >/dev/null 2>&1; then
    UP=1
    break
  fi
  i=$((i + 1))
done
if [ "$UP" != "1" ]; then
  say "no answer on /health after 60s"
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
