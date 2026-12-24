#!/bin/bash
# setup-phone v7: watch the user's manual download of ~/jais.gguf, start the server when complete
set -u
KEY=$HOME/.ssh/id_ed25519
PHONE_USER=u0_a425
PHONE_PORT=8022
PHONE_IP=192.168.1.15
TARGET=5592226016
say() { echo "[$(date +%H:%M:%S)] $*"; }
SSH="ssh -o StrictHostKeyChecking=no -o UserKnownHostsFile=/dev/null -n -o BatchMode=yes -o ConnectTimeout=20 -o LogLevel=ERROR -i $KEY -p $PHONE_PORT"
LOGIN=0
for try in 1 2 3 4 5; do
  if $SSH "$PHONE_USER@$PHONE_IP" true >/dev/null 2>&1; then LOGIN=1; break; fi
  say "login attempt $try failed, retry in 4s"; sleep 4
done
[ "$LOGIN" = 1 ] || { say "PHONE_FAIL no ssh login"; exit 0; }
say "login ok"

say "-- clearing any competing download (hf / llama-cli), leaving curl alone --"
$SSH "$PHONE_USER@$PHONE_IP" 'pkill -f "llama-cli" 2>/dev/null; pkill -f "huggingface" 2>/dev/null; pkill -f "hf download" 2>/dev/null; sleep 1; ps -eo pid,etime,args 2>/dev/null | grep -Ei "huggingface|llama-cli|curl" | grep -v grep | head -4; echo "(end)"'

A=$($SSH "$PHONE_USER@$PHONE_IP" 'stat -c %s ~/jais.gguf 2>/dev/null || echo 0')
say "size1=$A"
sleep 60
B=$($SSH "$PHONE_USER@$PHONE_IP" 'stat -c %s ~/jais.gguf 2>/dev/null || echo 0')
D=$(( ${B:-0} - ${A:-0} }))
say "size2=$B delta=$D bytes/60s = $(( D / 1024 )) KB/s"
$SSH "$PHONE_USER@$PHONE_IP" 'df -h ~ | tail -1; free -m | head -2 | tail -1'
if [ "${B:-0}" -lt "$TARGET" ]; then
  LEFT=$(( TARGET - ${B:-0} ))
  if [ "$D" -gt 0 ]; then
    say "PHONE_DOWNLOADING pct=$(( ${B:-0} * 100 / TARGET ))% remaining=$LEFT eta_min=$(( LEFT / (D/60) ))"
  else
    say "PHONE_DOWNLOADING pct=$(( ${B:-0} * 100 / TARGET ))% remaining=$LEFT rate=0 stalled"
  fi
  exit 0
fi
say "PHONE_READY size=$B"
  say "-- stopping any old llama-server --"
  $SSH "$PHONE_USER@$PHONE_IP" 'pkill -f llama-server 2>/dev/null; sleep 2; echo stopped'
  say "-- starting llama-server (ctx 2048, 4 threads) --"
  $SSH "$PHONE_USER@$PHONE_IP" 'cd ~ && nohup llama-server -m ~/jais.gguf -c 2048 -t 4 --port 9931 --host 127.0.0.1 > ~/srv.log 2>&1 & echo started'
  for i in 1 2 3 4 5 6 7 8; do
    sleep 10
    READY=$($SSH "$PHONE_USER@$PHONE_IP" 'curl -s -m 4 http://127.0.0.1:9931/v1/models | head -c 120' 2>/dev/null)
    case "$READY" in *'"id"'*) say "serving after ~$((i*10))s"; break ;; esac
  done
  say "-- srv.log tail --"
  $SSH "$PHONE_USER@$PHONE_IP" 'tail -10 ~/srv.log 2>/dev/null'
  say "-- speed test --"
  ANS=$($SSH "$PHONE_USER@$PHONE_IP" 'curl -s -m 240 http://127.0.0.1:9931/v1/chat/completions -H "Content-Type: application/json" -d "{\"messages\":[{\"role\":\"user\",\"content\":\"ازيك، اقولي حاجة قصيرة\"}],\"max_tokens\":40}"' 2>/dev/null)
  echo "$ANS" | python3 -c '
import json, sys
raw = sys.stdin.read()
try:
    d = json.loads(raw)
    t = d.get("timings") or {}
    print("reply:", (d["choices"][0]["message"]["content"] or "")[:100].replace("\n", " "))
    print("tokens:", d.get("usage", {}).get("completion_tokens"),
          "| tps:", round(t.get("predicted_per_second") or 0, 2),
          "| prompt_ms:", round(t.get("prompt_ms") or 0),
          "| gen_ms:", round(t.get("predicted_ms") or 0))
except Exception as error:
    print("no answer:", error, "| raw:", raw[:200])
'
