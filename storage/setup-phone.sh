#!/bin/bash
# setup-phone v24: clean shutdown of everything we started on the phone
set -u
KEY=$HOME/.ssh/id_ed25519
PHONE_USER=u0_a425
PHONE_IP=192.168.1.15
PHONE_PORT=8022
say() { echo "[$(date +%H:%M:%S)] $*"; }
SSH="ssh -o StrictHostKeyChecking=no -o UserKnownHostsFile=/dev/null -n -o BatchMode=yes -o ConnectTimeout=20 -o LogLevel=ERROR -i $KEY -p $PHONE_PORT"
LOGIN=0
for try in 1 2 3; do
  if $SSH "$PHONE_USER@$PHONE_IP" true >/dev/null 2>&1; then LOGIN=1; break; fi
  say "login attempt $try failed"; sleep 4
done
[ "$LOGIN" = 1 ] || { say "PHONE_FAIL no ssh login (already down?)"; exit 0; }
say "login ok"
say "-- before --"
$SSH "$PHONE_USER@$PHONE_IP" 'ps -eo pid,args | grep -E "llama-server|rafiq-voice|sshd" | grep -v grep | head -6; echo "(end)"'
say "-- stopping model server and voice loop --"
$SSH "$PHONE_USER@$PHONE_IP" 'pkill -x llama-server; pkill -f rafiq-voice; sleep 2; ps -eo pid,args | grep -E "llama-server|rafiq-voice" | grep -v grep | head -4; echo "(stopped)"'
say "-- closing sshd --"
$SSH "$PHONE_USER@$PHONE_IP" 'pkill -x sshd; sleep 1; echo "sshd closed"'
say "PHONE_CLEAN_DONE"
