#!/bin/bash
# setup-phone v14: start 0.9B server safely, measure speed, diagnose TTS
set -u
KEY=$HOME/.ssh/id_ed25519
PHONE_USER=u0_a425
PHONE_IP=192.168.1.15
PHONE_PORT=8022
say() { echo "[$(date +%H:%M:%S)] $*"; }
SSH="ssh -o StrictHostKeyChecking=no -o UserKnownHostsFile=/dev/null -n -o BatchMode=yes -o ConnectTimeout=20 -o LogLevel=ERROR -i $KEY -p $PHONE_PORT"
LOGIN=0
for try in 1 2 3 4; do
  if $SSH "$PHONE_USER@$PHONE_IP" true >/dev/null 2>&1; then LOGIN=1; break; fi
  say "login attempt $try failed"; sleep 4
done
[ "$LOGIN" = 1 ] || { say "PHONE_FAIL no ssh login"; exit 0; }
say "login ok"
say "-- stop any old server (exact name match only) --"
$SSH "$PHONE_USER@$PHONE_IP" 'pkill -x llama-server; sleep 1; pgrep -x llama-server || echo none-running'
say "-- start 0.9B server --"
$SSH "$PHONE_USER@$PHONE_IP" 'cd ~ && nohup llama-server -m ~/jais09.gguf -c 2048 -t 6 --port 9931 --host 127.0.0.1 > ~/srv09.log 2>&1 < /dev/null & disown; sleep 3; pgrep -x llama-server | head -2; echo "srv09 bytes: $(stat -c %s ~/srv09.log 2>/dev/null)"'
for i in 1 2 3 4 5 6; do
  sleep 8
  READY=$($SSH "$PHONE_USER@$PHONE_IP" 'curl -s -m 4 http://127.0.0.1:9931/v1/models | head -c 100' 2>/dev/null)
  case "$READY" in *'"id"'*) say "serving after ~$((i*8))s"; break ;; esac
done
say "-- srv09.log tail --"
$SSH "$PHONE_USER@$PHONE_IP" 'tail -8 ~/srv09.log 2>/dev/null; echo "(end)"'
say "-- speed test (Arabic, 40 tokens) --"
ANS=$($SSH "$PHONE_USER@$PHONE_IP" 'curl -s -m 90 http://127.0.0.1:9931/v1/chat/completions -H "Content-Type: application/json" -d "{\"messages\":[{\"role\":\"system\",\"content\":\"رد بسطر واحد قصير بالعامية المصرية\"},{\"role\":\"user\",\"content\":\"ازيك عامل ايه\"}],\"max_tokens\":40}"' 2>/dev/null)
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
say "-- TTS engines --"
$SSH "$PHONE_USER@$PHONE_IP" 'termux-tts-engines 2>&1 | head -20; echo "(end)"'
say "-- TTS speak with error output --"
$SSH "$PHONE_USER@$PHONE_IP" 'timeout 45 termux-tts-speak -l ar "أهلاً يا عبد الرحمن، أنا رفيق، صوتي وصل؟" 2>&1; echo "exit=$?"'
say "PHONE_STEP3_DONE"
