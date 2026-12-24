#!/bin/bash
# setup-phone v15: write and test the voice script on the phone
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
  say "login attempt $try failed"; sleep 5
done
[ "$LOGIN" = 1 ] || { say "PHONE_FAIL no ssh login"; exit 0; }
say "login ok"
say "-- server state --"
$SSH "$PHONE_USER@$PHONE_IP" 'curl -s -m 5 http://127.0.0.1:9931/v1/models | head -c 120; echo; free -m | head -2'
say "-- writing ~/rafiq-voice.sh --"
$SSH "$PHONE_USER@$PHONE_IP" 'cat > ~/rafiq-voice.sh.b64 <<"B64EOF"
IyEvZGF0YS9kYXRhL2NvbS50ZXJtdXgvZmlsZXMvdXNyL2Jpbi9iYXNoCiMg2LHZgdmK2YIg4oCUINmF2LPYp9i52K8g2LXZiNiq2Yog2LnYsdio2Yog2LnZhNmJINin2YTZhdmI2KjYp9mK2YQgKNmF2YjYr9mK2YQgMC45QikKc2V0IC11ClBPUlQ9OTkzMQpNT0RFTD0iJEhPTUUvamFpczA5LmdndWYiClNZUz0i2KfZhtiqINmF2LPYp9i52K8g2KfYs9mF2YMg2LHZgdmK2YIuINix2K8g2KjYs9i32LEg2YjYp9it2K8g2YLYtdmK2LEg2KzYr9mL2Kcg2KjYp9mE2LnYp9mF2YrYqSDYp9mE2YXYtdix2YrYqdiMINmF2LQg2KPZg9iq2LEg2YXZhiAxMiDZg9mE2YXYqdiMINmF2YYg2LrZitixINmF2YLYr9mF2KfYqi4iCnRlcm11eC13YWtlLWxvY2sgMj4vZGV2L251bGwKaWYgISBjdXJsIC1zIC1tIDMgImh0dHA6Ly8xMjcuMC4wLjE6JFBPUlQvdjEvbW9kZWxzIiB8IGdyZXAgLXEgJyJpZCInOyB0aGVuCiAgZWNobyAi2KjYtNi62ZHZhCDYp9mE2YXZiNiv2YrZhOKApiDYo9mI2YQg2YXYsdipINio2YrYp9iu2K8g2K/ZgtmK2YLYqSIKICBwa2lsbCAteCBsbGFtYS1zZXJ2ZXIgMj4vZGV2L251bGwKICBub2h1cCBsbGFtYS1zZXJ2ZXIgLW0gIiRNT0RFTCIgLWMgMjA0OCAtdCA2IC0tcG9ydCAkUE9SVCAtLWhvc3QgMTI3LjAuMC4xID4gfi9zcnYwOS5sb2cgMj4mMSA8IC9kZXYvbnVsbCAmCiAgZm9yIGkgaW4gJChzZXEgMSA5MCk7IGRvIHNsZWVwIDI7IGN1cmwgLXMgLW0gMyAiaHR0cDovLzEyNy4wLjAuMTokUE9SVC92MS9tb2RlbHMiIHwgZ3JlcCAtcSAnImlkIicgJiYgYnJlYWs7IGRvbmUKZmkKdGVybXV4LXR0cy1zcGVhayAtbCBhciAi2KPZhtinINix2YHZitmC2Iwg2KfYqtmD2YTZhSIKd2hpbGUgdHJ1ZTsgZG8KICBlY2hvICLwn46kINin2KrZg9mE2YXigKYiCiAgVFhUPSQodGVybXV4LXNwZWVjaC10by10ZXh0IDI+L2Rldi9udWxsKQogIGlmIFsgLXogIiRUWFQiIF07IHRoZW4gZWNobyAiKNmF2LPZhdi52KrYtCDYrdin2KzYqdiMINis2LHZkdioINiq2KfZhtmKKSI7IGNvbnRpbnVlOyBmaQogIGVjaG8gItin2YbYqtmOOiAkVFhUIgogIGNhc2UgIiRUWFQiIGluCiAgICAq2K7YsdmI2KwqfCrYqNin2YoqfCrYs9mE2KfZhSp8KtmC2YHZhCopIHRlcm11eC10dHMtc3BlYWsgLWwgYXIgItmF2Lkg2KfZhNiz2YTYp9mF2KkiOyBicmVhayA7OwogIGVzYWMKICBCT0RZPSQoanEgLW5jIC0tYXJnIHMgIiRTWVMiIC0tYXJnIHQgIiRUWFQiICd7bWVzc2FnZXM6W3tyb2xlOiJzeXN0ZW0iLGNvbnRlbnQ6JHN9LHtyb2xlOiJ1c2VyIixjb250ZW50OiR0fV0sbWF4X3Rva2Vuczo0OCx0ZW1wZXJhdHVyZTowLjQsc3RvcDpbIlxuIl19JykKICBSRVNQPSQoY3VybCAtcyAtbSAxMjAgImh0dHA6Ly8xMjcuMC4wLjE6JFBPUlQvdjEvY2hhdC9jb21wbGV0aW9ucyIgLUggIkNvbnRlbnQtVHlwZTogYXBwbGljYXRpb24vanNvbiIgLWQgIiRCT0RZIikKICBBTlM9JChwcmludGYgJyVzJyAiJFJFU1AiIHwganEgLXIgJy5jaG9pY2VzWzBdLm1lc3NhZ2UuY29udGVudCAvLyBlbXB0eScgfCB0ciAtZCAnXHInIHwgc2VkICcvXiQvZCcgfCBoZWFkIC0yKQogIFsgLXogIiRBTlMiIF0gJiYgQU5TPSLZhdi52YTYtNiMINmF2YLYr9ix2KrYtCDYo9ix2K8g2K/ZhNmI2YLYqtmKLiIKICBlY2hvICLYsdmB2YrZgjogJEFOUyIKICB0ZXJtdXgtdHRzLXNwZWFrIC1sIGFyICIkQU5TIiAyPi9kZXYvbnVsbCB8fCB0ZXJtdXgtdHRzLXNwZWFrICIkQU5TIgpkb25lCnRlcm11eC13YWtlLXVubG9jayAyPi9kZXYvbnVsbAo=
B64EOF
base64 -d ~/rafiq-voice.sh.b64 > ~/rafiq-voice.sh && rm -f ~/rafiq-voice.sh.b64 && chmod +x ~/rafiq-voice.sh && bash -n ~/rafiq-voice.sh && echo voice-script-ok && ls -l ~/rafiq-voice.sh'
say "-- end-to-end text test through the same path the script uses --"
$SSH "$PHONE_USER@$PHONE_IP" 'BODY=$(jq -nc --arg s "انت مساعد اسمك رفيق. رد بسطر واحد قصير جدًا بالعامية المصرية" --arg t "ازيك يا رفيق، انت شغال؟" "{messages:[{role:\"system\",content:$s},{role:\"user\",content:$t}],max_tokens:40,temperature:0.4}"); curl -s -m 90 http://127.0.0.1:9931/v1/chat/completions -H "Content-Type: application/json" -d "$BODY" > ~/ans.json; jq -r ".choices[0].message.content" ~/ans.json; jq -r ".timings | \"tps=\(.predicted_per_second) prompt_ms=\(.prompt_ms) gen_ms=\(.predicted_ms)\"" ~/ans.json'
say "-- TTS engines --"
$SSH "$PHONE_USER@$PHONE_IP" 'termux-tts-engines 2>&1 | head -12; echo "(end)"'
say "-- TTS speaks the model reply --"
$SSH "$PHONE_USER@$PHONE_IP" 'R=$(jq -r ".choices[0].message.content" ~/ans.json 2>/dev/null); echo "speaking: $R"; timeout 45 termux-tts-speak -l ar "$R" 2>&1; echo "exit=$?"'
say "PHONE_STEP4_DONE"
