#!/bin/bash
# setup-phone v9: find the phone, diagnose what happened when the 7B model started
set -u
KEY=$HOME/.ssh/id_ed25519
PHONE_USER=u0_a425
PHONE_PORT=8022
say() { echo "[$(date +%H:%M:%S)] $*"; }
say "-- scanning 192.168.1.1-254 on port $PHONE_PORT --"
rm -f /tmp/va-hosts.txt
for i in $(seq 1 254); do
  ( timeout 1 bash -c "echo > /dev/tcp/192.168.1.$i/$PHONE_PORT" 2>/dev/null && echo "192.168.1.$i" >> /tmp/va-hosts.txt ) &
done
wait
sort -u /tmp/va-hosts.txt 2>/dev/null | tr '\n' ' '; echo
PHONE_IP=$(sort -u /tmp/va-hosts.txt 2>/dev/null | head -1)
[ -n "$PHONE_IP" ] || { say "PHONE_FAIL no host with port $PHONE_PORT open"; exit 0; }
say "candidate $PHONE_IP"
SSH="ssh -o StrictHostKeyChecking=no -o UserKnownHostsFile=/dev/null -n -o BatchMode=yes -o ConnectTimeout=20 -o LogLevel=ERROR -i $KEY -p $PHONE_PORT"
LOGIN=0
for try in 1 2 3 4; do
  if $SSH "$PHONE_USER@$PHONE_IP" true >/dev/null 2>&1; then LOGIN=1; break; fi
  say "login attempt $try failed"; sleep 4
done
[ "$LOGIN" = 1 ] || { say "PHONE_FAIL port open, no login"; exit 0; }
say "login ok $PHONE_IP"
say "-- uptime / mem --"
$SSH "$PHONE_USER@$PHONE_IP" 'uptime; free -m | head -2'
say "-- llama processes --"
$SSH "$PHONE_USER@$PHONE_IP" 'ps -eo pid,rss,etime,args 2>/dev/null | grep -i llama | grep -v grep | head -4; echo "(end)"'
say "-- model file --"
$SSH "$PHONE_USER@$PHONE_IP" 'ls -l ~/jais.gguf 2>/dev/null'
say "-- srv.log tail --"
$SSH "$PHONE_USER@$PHONE_IP" 'tail -20 ~/srv.log 2>/dev/null; echo "(end)"'
say "-- serving? --"
SERV=$($SSH "$PHONE_USER@$PHONE_IP" 'curl -s -m 6 http://127.0.0.1:9931/v1/models | head -c 160' 2>/dev/null)
say "models: $SERV"
case "$SERV" in
  *'"id"'*)
    say "-- speed test --"
    ANS=$($SSH "$PHONE_USER@$PHONE_IP" 'curl -s -m 240 http://127.0.0.1:9931/v1/chat/completions -H "Content-Type: application/json" -d "{\"messages\":[{\"role\":\"user\",\"content\":\"السلام عليكم، عرفني بنفسك في سطر\"}],\"max_tokens\":40}"' 2>/dev/null)
    echo "$ANS" | python3 -c '
import json, sys
raw = sys.stdin.read()
try:
    d = json.loads(raw)
    t = d.get("timings") or {}
    print("reply:", (d["choices"][0]["message"]["content"] or "")[:120].replace("\n", " "))
    print("tokens:", d.get("usage", {}).get("completion_tokens"),
          "| tps:", round(t.get("predicted_per_second") or 0, 2),
          "| prompt_ms:", round(t.get("prompt_ms") or 0),
          "| gen_ms:", round(t.get("predicted_ms") or 0))
except Exception as error:
    print("no answer:", error, "| raw:", raw[:200])
'
    say "PHONE_OK"
    ;;
  *)
    say "PHONE_NOT_SERVING (diagnosis above)"
    ;;
esac
