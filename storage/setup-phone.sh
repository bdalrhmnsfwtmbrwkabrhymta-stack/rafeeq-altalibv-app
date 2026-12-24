#!/bin/bash
# setup-phone v17: inspect the raw answer, restart the server with reasoning off, retest
set -u
KEY=$HOME/.ssh/id_ed25519
PHONE_USER=u0_a425
PHONE_IP=192.168.1.15
PHONE_PORT=8022
MODEL=/data/data/com.termux/files/home/jais09.gguf
say() { echo "[$(date +%H:%M:%S)] $*"; }
SSH="ssh -o StrictHostKeyChecking=no -o UserKnownHostsFile=/dev/null -n -o BatchMode=yes -o ConnectTimeout=20 -o LogLevel=ERROR -i $KEY -p $PHONE_PORT"
LOGIN=0
for try in 1 2 3 4 5; do
  if $SSH "$PHONE_USER@$PHONE_IP" true >/dev/null 2>&1; then LOGIN=1; break; fi
  say "login attempt $try failed"; sleep 5
done
[ "$LOGIN" = 1 ] || { say "PHONE_FAIL no ssh login"; exit 0; }
say "login ok"
say "-- raw answer json (first 900 chars) --"
$SSH "$PHONE_USER@$PHONE_IP" 'head -c 900 ~/ans.json; echo; echo "(end)"'
say "-- restart server with reasoning off --"
$SSH "$PHONE_USER@$PHONE_IP" 'pkill -x llama-server; sleep 2; nohup llama-server -m /data/data/com.termux/files/home/jais09.gguf -c 2048 -t 6 -rea off --port 9931 --host 127.0.0.1 > /data/data/com.termux/files/home/srv09.log 2>&1 < /dev/null & echo started; exit 0'
for i in 1 2 3 4 5 6; do
  sleep 7
  READY=$($SSH "$PHONE_USER@$PHONE_IP" 'curl -s -m 4 http://127.0.0.1:9931/v1/models | head -c 80' 2>/dev/null)
  case "$READY" in *'"id"'*) say "serving after ~$((i*7))s"; break ;; esac
done
say "-- srv09.log tail --"
$SSH "$PHONE_USER@$PHONE_IP" 'tail -5 /data/data/com.termux/files/home/srv09.log 2>/dev/null; echo "(end)"'
say "-- end-to-end test again --"
$SSH "$PHONE_USER@$PHONE_IP" 'bash /data/data/com.termux/files/home/test-voice.sh 2>&1'
say "PHONE_STEP6_DONE"
