#!/bin/bash
# setup-phone v11: READ-ONLY status of the phone (no processes started)
set -u
KEY=$HOME/.ssh/id_ed25519
PHONE_USER=u0_a425
PHONE_PORT=8022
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
for try in 1 2 3; do
  if $SSH "$PHONE_USER@$PHONE_IP" true >/dev/null 2>&1; then LOGIN=1; break; fi
  say "login attempt $try failed"; sleep 4
done
[ "$LOGIN" = 1 ] || { say "PHONE_FAIL port open, no login"; exit 0; }
say "login ok $PHONE_IP"
say "-- mem / files --"
$SSH "$PHONE_USER@$PHONE_IP" 'free -m | head -2; ls -l ~/*.gguf 2>/dev/null'
say "-- running model processes --"
$SSH "$PHONE_USER@$PHONE_IP" 'ps -eo pid,rss,etime,args 2>/dev/null | grep -Ei "llama" | grep -v grep | head -4; echo "(end)"'
say "-- srv.log (7B) tail --"
$SSH "$PHONE_USER@$PHONE_IP" 'tail -8 ~/srv.log 2>/dev/null; echo "(end)"'
say "-- termux-api present? --"
$SSH "$PHONE_USER@$PHONE_IP" 'command -v termux-tts-speak; command -v termux-speech-to-text; echo "(end)"'
say "PHONE_STATUS_DONE"
