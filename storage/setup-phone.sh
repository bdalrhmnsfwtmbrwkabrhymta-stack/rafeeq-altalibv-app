#!/bin/bash
# setup-phone v10: when ~/jais3.7.gguf is complete, start llama-server and measure
set -u
KEY=$HOME/.ssh/id_ed25519
PHONE_USER=u0_a425
PHONE_PORT=8022
TARGET=3156606176
say() { echo "[$(date +%H:%M:%S)] $*"; }
say "-- scanning port $PHONE_PORT --"
rm -f /tmp/va-hosts.txt
for i in $(seq 1 254); do
  ( timeout 1 bash -c "echo > /dev/tcp/192.168.1.$i/$PHONE_PORT" 2>/dev/null && echo "192.168.1.$i" >> /tmp/va-hosts.txt ) &
done
wait
sort -u /tmp/va-hosts.txt 2>/dev/null | tr '\n' ' '; echo
PHONE_IP=$(sort -u /tmp/va-hosts.txt 2>/dev/null | head -1)
[ -n "$PHONE_IP" ] || { say "PHONE_FAIL no host with port $PHONE_PORT open"; exit 0; }
SSH="ssh -o StrictHostKeyChecking=no -o UserKnownHostsFile=/dev/null -n -o BatchMode=yes -o ConnectTimeout=20 -o LogLevel=ERROR -i $KEY -p $PHONE_PORT"
LOGIN=0
for try in 1 2 3 4; do
  if $SSH "$PHONE_USER@$PHONE_IP" true >/dev/null 2>&1; then LOGIN=1; break; fi
  say "login attempt $try failed"; sleep 4
done
[ "$LOGIN" = 1 ] || { say "PHONE_FAIL port open, no login"; exit 0; }
say "login ok $PHONE_IP"
say "-- what the 7B left in srv.log --"
$SSH "$PHONE_USER@$PHONE_IP" 'tail -6 ~/srv.log 2>/dev/null; echo "(end)"'
say "-- files --"
$SSH "$PHONE_USER@$PHONE_IP" 'ls -l ~/jais*.gguf 2>/dev/null; free -m | head -2'
A=$($SSH "$PHONE_USER@$PHONE_IP" 'stat -c %s ~/jais3.7.gguf 2>/dev/null || echo 0')
say "size1=$A target=$TARGET"
if [ "${A:-0}" -lt "$TARGET" ]; then
  sleep 45
  B=$($SSH "$PHONE_USER@$PHONE_IP" 'stat -c %s ~/jais3.7.gguf 2>/dev/null || echo 0')
  D=$(( ${B:-0} - ${A:-0} ))
  say "size2=$B delta=$D/45s = $(( D / 45 / 1024 )) KB/s"
  say "PHONE_DOWNLOADING size=$B remaining=$(( TARGET - ${B:-0} ))"
  exit 0
fi
say "PHONE_READY size=$A"
say "-- stopping any old llama-server --"
$SSH "$PHONE_USER@$PHONE_IP" 'pkill -f llama-server 2>/dev/null; sleep 2; echo stopped'
say "-- starting llama-server (ctx 2048, 4 threads, mmap) --"
$SSH "$PHONE_USER@$PHONE_IP" 'cd ~ && nohup llama-server -m ~/jais3.7.gguf -c 2048 -t 4 --port 9931 --host 127.0.0.1 > ~/srv37.log 2>&1 & echo started'
for i in 1 2 3 4 5 6 7 8; do
  sleep 10
  READY=$($SSH "$PHONE_USER@$PHONE_IP" 'curl -s -m 4 http://127.0.0.1:9931/v1/models | head -c 120' 2>/dev/null)
  case "$READY" in *'"id"'*) say "serving after ~$((i*10))s"; break ;; esac
done
say "-- srv37.log tail --"
$SSH "$PHONE_USER@$PHONE_IP" 'tail -12 ~/srv37.log 2>/dev/null; echo "(end)"'
say "-- speed test --"
ANS=$($SSH "$PHONE_USER@$PHONE_IP" 'curl -s -m 240 http://127.0.0.1:9931/v1/chat/completions -H "Content-Type: application/json" -d "{\"messages\":[{\"role\":\"user\",\"content\":\"السلام عليكم، عرفني بنفسك في سطر\"}],\"max_tokens\":40}"' 2>/dev/null)
echo "$ANS" | python3 -c '
import json, sys
raw = sys.stdin.read()
try:
    d = json.loads(raw)
    t = d.get("timings") or {}
    print("reply:", (d["choices"][0]["message"]["content"] or "")[:140].replace("\n", " "))
    print("tokens:", d.get("usage", {}).get("completion_tokens"),
          "| tps:", round(t.get("predicted_per_second") or 0, 2),
          "| prompt_ms:", round(t.get("prompt_ms") or 0),
          "| gen_ms:", round(t.get("predicted_ms") or 0))
except Exception as error:
    print("no answer:", error, "| raw:", raw[:200])
'
say "PHONE_DONE"
