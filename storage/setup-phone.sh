#!/bin/bash
# setup-phone v5: check whether the model download is still moving; start server only on a complete gguf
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
say "-- download processes --"
$SSH "$PHONE_USER@$PHONE_IP" 'ps -eo pid,etime,args 2>/dev/null | grep -Ei "huggingface|hf_hub|hf download|aria2|wget|llama-server" | grep -v grep | head -6; echo "(end)"'
say "-- hf cache tree --"
$SSH "$PHONE_USER@$PHONE_IP" 'du -sh ~/.cache/huggingface 2>/dev/null; ls -l ~/.cache/huggingface/hub/models--IFM--Jais-3-7B-GGUF/blobs/ 2>/dev/null | tail -5; ls ~/.cache/huggingface/hub/models--IFM--Jais-3-7B-GGUF/snapshots/*/ 2>/dev/null'
say "-- growth over 60s --"
A=$($SSH "$PHONE_USER@$PHONE_IP" 'find ~/.cache/huggingface -name "*.downloadInProgress" -printf "%s\n" 2>/dev/null | head -1')
sleep 60
B=$($SSH "$PHONE_USER@$PHONE_IP" 'find ~/.cache/huggingface -name "*.downloadInProgress" -printf "%s\n" 2>/dev/null | head -1')
D=$(( ${B:-0} - ${A:-0} ))
say "partial A=$A B=$B delta=$D bytes in 60s = $(( D / 1024 )) KB/s"
if [ "$D" -gt 0 ]; then
  LEFT=$(( 5592226016 - ${B:-0} ))
  say "remaining=$LEFT bytes, ETA ~$(( LEFT / (D>0?D:1) / 60 )) minutes at this rate"
else
  say "DOWNLOAD_STALLED (no growth in 60s)"
fi
say "-- free space / mem --"
$SSH "$PHONE_USER@$PHONE_IP" 'df -h ~ | tail -1; free -m | head -2'
F=$($SSH "$PHONE_USER@$PHONE_IP" 'for d in "$HOME" /sdcard /storage/emulated/0; do find "$d" -xdev -type f -name "*.gguf" -printf "%s %p\n" 2>/dev/null; done | sort -rn | head -1 | cut -d" " -f2-')
say "complete gguf: [$F]"
if [ -z "$F" ]; then say "PHONE_NOGGUF"; exit 0; fi
$SSH "$PHONE_USER@$PHONE_IP" "ls -l '$F'"
$SSH "$PHONE_USER@$PHONE_IP" 'pkill -f llama-server 2>/dev/null; sleep 2; echo stopped'
$SSH "$PHONE_USER@$PHONE_IP" "cd ~ && nohup llama-server -m '$F' -c 2048 -t 4 --port 9931 --host 127.0.0.1 > ~/srv.log 2>&1 & echo started"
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
