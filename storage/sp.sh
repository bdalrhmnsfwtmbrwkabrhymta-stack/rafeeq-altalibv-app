#!/usr/bin/env bash
# setup-phone.sh - find the phone over SSH, install llama.cpp, pull the model, serve it.
set -u

PHONE_USER=u0_a425
PHONE_PORT=8022
MODEL="IFM/Jais-3-7B-GGUF:Jais-3-7B-Q4_K_M.gguf"
KEY="$HOME/.ssh/id_ed25519"
SSH="ssh -o StrictHostKeyChecking=no -o UserKnownHostsFile=/dev/null -o BatchMode=yes -o ConnectTimeout=30 -i $KEY -p $PHONE_PORT"

say() { echo "[$(date -u +%H:%M:%S)] $*"; }

say "== setup-phone start: user=$(id -un) =="
command -v ssh >/dev/null 2>&1 || { say "PHONE_FAIL no ssh client"; exit 0; }
[ -f "$KEY" ] || { say "PHONE_FAIL no ssh key at $KEY"; exit 0; }
say "lan ip: $(hostname -I 2>/dev/null | tr ' ' '\n' | grep -E '^192\.168\.' | head -1)"

say "scanning 192.168.1.1-254 on port $PHONE_PORT"
: > /tmp/va-hosts.txt
for i in $(seq 1 254); do
  ( timeout 0.4 bash -c "echo >/dev/tcp/192.168.1.$i/$PHONE_PORT" 2>/dev/null && echo "192.168.1.$i" >> /tmp/va-hosts.txt ) &
  if [ $((i % 40)) -eq 0 ]; then wait; fi
done
wait
if [ ! -s /tmp/va-hosts.txt ]; then
  say "no host answered on $PHONE_PORT; ip neigh:"
  ip neigh 2>/dev/null | head -12
  say "PHONE_FAIL no open $PHONE_PORT"
  exit 0
fi
sort -u /tmp/va-hosts.txt > /tmp/va-hosts-u.txt
say "open on $PHONE_PORT: $(tr '\n' ' ' < /tmp/va-hosts-u.txt)"

PHONE_IP=""
while read -r ip; do
  [ -n "$ip" ] || continue
  for try in 1 2 3 4; do
    if $SSH "$PHONE_USER@$ip" true >/dev/null 2>&1; then PHONE_IP=$ip; break 2; fi
    say "  $ip: attempt $try failed, retrying in 4s"
    sleep 4
  done
  say "  $ip: port open, ssh auth failed after 4 tries. detail:"
  $SSH -v "$PHONE_USER@$ip" true 2>&1 | tail -6 | sed 's/^/    /'
  say "  local key fingerprint: $(ssh-keygen -lf "$KEY.pub" 2>/dev/null | awk '{print $2}')"
done < /tmp/va-hosts-u.txt
[ -n "$PHONE_IP" ] || { say "PHONE_FAIL port open but no passwordless login"; exit 0; }
say "PHONE_IP $PHONE_IP (login ok without a password)"

say "-- uname / arch --"
$SSH "$PHONE_USER@$PHONE_IP" 'uname -a; free -m 2>/dev/null | head -2; df -h ~ | tail -1'
say "-- llama.cpp installed? --"
HAVE=$($SSH "$PHONE_USER@$PHONE_IP" 'command -v llama-server || command -v llama-cli || echo MISSING' 2>&1 | tail -1)
say "llama: $HAVE"
if [ "$HAVE" = "MISSING" ]; then
  say "installing llama-cpp (pkg)"
  $SSH "$PHONE_USER@$PHONE_IP" 'yes | pkg install -y llama-cpp 2>&1 | tail -12' || say "pkg install returned an error"
  HAVE=$($SSH "$PHONE_USER@$PHONE_IP" 'command -v llama-server || command -v llama-cli || echo MISSING' 2>&1 | tail -1)
  say "llama after install: $HAVE"
fi
[ "$HAVE" = "MISSING" ] && { say "PHONE_FAIL llama-cpp not available in Termux"; exit 0; }

RUNNING=$($SSH "$PHONE_USER@$PHONE_IP" 'curl -s -m 4 http://127.0.0.1:9931/v1/models 2>/dev/null | head -c 200' 2>/dev/null)
case "$RUNNING" in
  *'"id"'*) say "already serving a model: $RUNNING" ;;
  *)
    say "stopping any old llama-server on the phone"
    $SSH "$PHONE_USER@$PHONE_IP" 'pkill -f llama-server 2>/dev/null; sleep 2; pgrep -f llama-server >/dev/null && echo STILL_RUNNING || echo stopped' 2>&1 | tail -1
    say "starting llama-server with $MODEL (downloads first, in the background)"
    $SSH "$PHONE_USER@$PHONE_IP" "cd ~ && nohup llama-server -hf $MODEL -c 4096 -t 6 -rea off --port 9931 --host 127.0.0.1 > ~/srv.log 2>&1 & echo started" 2>&1 | tail -2
    ;;
esac

sleep 25
say "-- srv.log tail --"
$SSH "$PHONE_USER@$PHONE_IP" 'tail -6 ~/srv.log 2>/dev/null; echo "--- cache ---"; du -sh ~/.cache/llama.cpp 2>/dev/null; ls ~/.cache/llama.cpp 2>/dev/null | tail -3' 2>&1 | tail -12
say "-- model file --"
$SSH "$PHONE_USER@$PHONE_IP" 'ls -l ~/.cache/llama.cpp/*.gguf 2>/dev/null | tail -3; du -sh ~/.cache/llama.cpp 2>/dev/null' 2>&1 | tail -4
say "-- is it serving? --"
$SSH "$PHONE_USER@$PHONE_IP" 'curl -s -m 6 http://127.0.0.1:9931/v1/models | head -c 200' 2>/dev/null
echo
say "-- download progress --"
$SSH "$PHONE_USER@$PHONE_IP" 'du -sh ~/.cache/llama.cpp 2>/dev/null; tail -3 ~/srv.log 2>/dev/null' 2>&1 | tail -5
say "-- speed test --"
ANS=$($SSH "$PHONE_USER@$PHONE_IP" 'curl -s -m 150 http://127.0.0.1:9931/v1/chat/completions -H "Content-Type: application/json" -d "{\"messages\":[{\"role\":\"user\",\"content\":\"ازيك\"}],\"max_tokens\":60}"' 2>/dev/null)
echo "$ANS" | python3 -c '
import json, sys
raw = sys.stdin.read()
try:
    d = json.loads(raw)
    t = d.get("timings") or {}
    print("reply:", (d["choices"][0]["message"]["content"] or "")[:90].replace("\n", " "))
    print("tokens:", d.get("usage", {}).get("completion_tokens"),
          "| tps:", round(t.get("predicted_per_second") or 0, 1),
          "| prompt_ms:", round(t.get("prompt_ms") or 0),
          "| gen_ms:", round(t.get("predicted_ms") or 0))
except Exception as error:
    print("no answer:", error, "| raw:", raw[:160])
'
say "PHONE_OK ip=$PHONE_IP llama=$(basename "$HAVE")"
