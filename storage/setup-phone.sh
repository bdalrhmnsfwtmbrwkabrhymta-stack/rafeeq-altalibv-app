#!/bin/bash
# setup-phone v4: locate the downloaded model anywhere readable, then start llama-server and measure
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
[ "$LOGIN" = 1 ] || { say "PHONE_FAIL no ssh login"; exit 0; }
say "login ok"

say "-- storage access --"
$SSH "$PHONE_USER@$PHONE_IP" 'ls -ld ~/storage 2>&1; ls ~/storage 2>&1 | tr "\n" " "; echo; ls /sdcard >/dev/null 2>&1 && echo sdcard_readable || echo sdcard_DENIED; ls /storage/emulated/0/Download >/dev/null 2>&1 && echo download_readable || echo download_DENIED'

say "-- files over 1G anywhere readable --"
$SSH "$PHONE_USER@$PHONE_IP" 'for d in "$HOME" /sdcard /storage/emulated/0; do find "$d" -xdev -type f -size +900M -printf "%s %p\n" 2>/dev/null; done | sort -rn | head -8'

say "-- home listing --"
$SSH "$PHONE_USER@$PHONE_IP" 'ls -la ~ 2>/dev/null | head -20; echo "-- cache --"; du -sh ~/.cache/* 2>/dev/null | tail -6'

F=$($SSH "$PHONE_USER@$PHONE_IP" 'for d in "$HOME" /sdcard /storage/emulated/0; do find "$d" -xdev -type f -name "*.gguf" -printf "%s %p\n" 2>/dev/null; done | sort -rn | head -1 | cut -d" " -f2-')
say "model file: [$F]"
if [ -z "$F" ]; then say "PHONE_NOGGUF"; exit 0; fi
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
$SSH "$PHONE_USER@$PHONE_IP" 'tail -14 ~/srv.log 2>/dev/null'
say "-- speed test --"
ANS=$($SSH "$PHONE_USER@$PHONE_IP" 'curl -s -m 200 http://127.0.0.1:9931/v1/chat/completions -H "Content-Type: application/json" -d "{\"messages\":[{\"role\":\"user\",\"content\":\"ازيك، اقولي حاجة قصيرة\"}],\"max_tokens\":50}"' 2>/dev/null)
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
