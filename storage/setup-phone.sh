#!/bin/bash
# setup-phone v23: diagnose the voice loop on the phone
set -u
KEY=$HOME/.ssh/id_ed25519
PHONE_USER=u0_a425
PHONE_IP=192.168.1.15
PHONE_PORT=8022
say() { echo "[$(date +%H:%M:%S)] $*"; }
SSH="ssh -o StrictHostKeyChecking=no -o UserKnownHostsFile=/dev/null -n -o BatchMode=yes -o ConnectTimeout=20 -o LogLevel=ERROR -i $KEY -p $PHONE_PORT"
LOGIN=0
for try in 1 2 3 4 5; do
  if $SSH "$PHONE_USER@$PHONE_IP" true >/dev/null 2>&1; then LOGIN=1; break; fi
  say "login attempt $try failed"; sleep 4
done
[ "$LOGIN" = 1 ] || { say "PHONE_FAIL no ssh login"; exit 0; }
say "login ok"
say "-- 1) llama-server --"
$SSH "$PHONE_USER@$PHONE_IP" 'curl -s -m 5 http://127.0.0.1:9931/v1/models | head -c 100; echo; pgrep -x llama-server | head -2; echo "(end)"'
say "-- 2) mic record 3s --"
$SSH "$PHONE_USER@$PHONE_IP" 'timeout 15 termux-microphone-record -d 3 -f /tmp/t.m4a; echo "rec_rc=$?"; sleep 4; ls -l /tmp/t.m4a 2>&1; termux-microphone-record -q 2>/dev/null; echo "(end)"'
say "-- 3) speech-to-text alone (15s timeout, nobody speaks) --"
$SSH "$PHONE_USER@$PHONE_IP" 'OUT=$(timeout 15 termux-speech-to-text 2>&1); echo "stt_rc=$?"; echo "stt_out=<$OUT>"; echo "(end)"'
say "-- 4) run the voice script 20s --"
$SSH "$PHONE_USER@$PHONE_IP" 'timeout 20 bash /data/data/com.termux/files/home/rafiq-voice.sh 2>&1 | head -20; echo "(end)"'
say "-- 5) TTS one line --"
$SSH "$PHONE_USER@$PHONE_IP" 'timeout 20 termux-tts-speak -l ar "اختبار" 2>&1; echo "tts_rc=$?"'
say "PHONE_STEP12_DONE"
