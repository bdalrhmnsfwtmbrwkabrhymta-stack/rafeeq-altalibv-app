#!/bin/bash
# setup-phone v3: find the downloaded gguf on the phone, start llama-server, measure speed
set -u
KEY=$HOME/.ssh/id_ed25519
PHONE_USER=u0_a425
PHONE_PORT=8022
PHONE_IP=192.168.1.15
say() { echo "[$(date +%H:%M:%S)] $*"; }
SSH="ssh -o StrictHostKeyChecking=no -o UserKnownHostsFile=/dev/null -o BatchMode=yes -o ConnectTimeout=20 -o LogLevel=ERROR -i $KEY -p $PHONE_PORT"
LOGIN=0
for try in 1 2 3 4 5; do
  if $SSH "$PHONE_USER@$PHONE_IP" true >/dev/null 2>&1; then LOGIN=1; break; fi
  say "login attempt $try failed, retry in 4s"; sleep 4
done
[ "$LOGIN" = 1 ] || { say "PHONE_FAIL no ssh login to $PHONE_IP:$PHONE_PORT"; exit 0; }
say "login ok $PHONE_USER@$PHONE_IP"

say "-- mem --"
$SSH "$PHONE_USER@$PHONE_IP" 'free -m | head -2; nproc'

say "-- gguf files found --"
$SSH "$PHONE_USER@$PHONE_IP" 'for d in "$HOME" /sdcard/Download /storage/emulated/0/Download /sdcard/Android/data; do find "$d" -maxdepth 4 -name "*.gguf" -type f -printf "%s %p\n" 2>/dev/null; done | sort -rn | head -5'
say "-- llama version --"
$SSH "$PHONE_USER@$PHONE_IP" 'llama-server --version 2>&1 | head -3'

F=$($SSH "$PHONE_USER@$PHONE_IP" 'for d in "$HOME" /sdcard/Download /storage/emulated/0/Download /sdcard/Android/data; do find "$d" -maxdepth 4 -name "*.gguf" -type f 2>/dev/null; done | head -1')
say "model file: [$F]"
if [ -z "$F" ]; then say "PHONE_FAIL no gguf on the phone (nothing to load)"; exit 0; fi
say "-- model size --"
$SSH "$PHONE_USER@$PHONE_IP" "ls -l '$F'"

say "-- stopping any old llama-server --"
$SSH "$PHONE_USER@$PHONE_IP" 'pkill -f llama-server 2>/dev/null; sleep 2; pgrep -f llama-server >/dev/null && echo STILL_RUNNING || echo stopped'

say "-- starting llama-server --"
$SSH "$PHONE_USER@$PHONE_IP" "cd ~ && nohup llama-server -m '$F' -c 4096 -t 6 --port 9931 --host 127.0.0.1 > ~/srv.log 2>&1 & echo started"
for i in 1 2 3 4 5 6; do
  sleep 10
  READY=$($SSH "$PHONE_USER@$PHONE_IP" 'curl -s -m 4 http://127.0.0.1:9931/v1/models | head -c 120' 2>/dev/null)
  case "$READY" in *'"id"'*) say "serving after ~$((i*10))s"; break ;; esac
done
say "-- srv.log tail --"
$SSH "$PHONE_USER@$PHONE_IP" 'tail -12 ~/srv.log 2>/dev/null'
say "-- speed test --"
ANS=$($SSH "$PHONE_USER@$PHONE_IP" 'curl -s -m 180 http://127.0.0.1:9931/v1/chat/completions -H "Content-Type: application/json" -d "{\"messages\":[{\"role\":\"user\",\"content\":\"ازيك، اقولي حاجة قصيرة\"}],\"max_tokens\":50}"' 2>/dev/null)
echo "$ANS" | python3 -c '
import json, sys
raw = sys.stdin.read()
try:
    d = json.loads(raw)
    t = d.get("timings") or {}
    print("reply:", (d["choices"][0]["message"]["content"] or "")[:100].replace("\n", " "))
    print("tokens:", d.get("usage", {}).get("completion_tokens"),
          "| tps:", round(t.get("predicted_per_second") or 0, 1),
          "| prompt_ms:", round(t.get("prompt_ms") or 0),
          "| gen_ms:", round(t.get("predicted_ms") or 0))
except Exception as error:
    print("no answer:", error, "| raw:", raw[:200])
'
say "PHONE_DONE"
