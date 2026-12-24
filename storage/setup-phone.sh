#!/bin/bash
# setup-phone v12: verify login, termux-api, start the 0.9B download, install the voice script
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
say "-- mem before --"
$SSH "$PHONE_USER@$PHONE_IP" 'free -m | head -2'
say "-- pkg install termux-api jq --"
$SSH "$PHONE_USER@$PHONE_IP" 'yes | pkg install -y termux-api jq 2>&1 | tail -4'
say "-- termux-battery-status --"
$SSH "$PHONE_USER@$PHONE_IP" 'termux-battery-status 2>&1 | head -c 300; echo; echo "(end)"'
say "-- starting 0.9B download in the background --"
$SSH "$PHONE_USER@$PHONE_IP" 'cd ~ && nohup curl -L -C - -o ~/jais09.gguf https://huggingface.co/IFM/Jais-3-0.9B-GGUF/resolve/main/Jais-3-0.9B-Q4_K_M.gguf > ~/dl09.log 2>&1 & echo download-started'
say "-- writing rafiq-voice.sh --"
 "$PHONE_USER@$PHONE_IP" 'echo IyEvZGF0YS9kYXRhL2NvbS50ZXJtdXgvZmlsZXMvdXNyL2Jpbi9iYXNoCiMg2LHZgdmK2YIg4oCUINit2YTZgtipINi12YjYqiDYudix2KjZitipINi52YTZiSDYp9mE2YXZiNio2KfZitmEICjZhdmI2K/ZitmEIDAuOUIpCnNldCAtdQpQT1JUPTk5MzEKTU9ERUw9IiRIT01FL2phaXMwOS5nZ3VmIgpTWVM9Itin2YbYqiDZhdiz2KfYudivINin2LPZhdmDINix2YHZitmCLiDYsdivINio2LPYt9ixINmI2KfYrdivINmC2LXZitixINis2K/Zi9inINio2KfZhNi52KfZhdmK2Kkg2KfZhNmF2LXYsdmK2KnYjCDZhdi0INij2YPYqtixINmF2YYgMTIg2YPZhNmF2KnYjCDZhdmGINi62YrYsSDZhdmC2K/Zhdin2KouIgp0ZXJtdXgtd2FrZS1sb2NrIDI+L2Rldi9udWxsCmlmICEgY3VybCAtcyAtbSAzICJodHRwOi8vMTI3LjAuMC4xOiRQT1JUL3YxL21vZGVscyIgfCBncmVwIC1xICciaWQiJzsgdGhlbgogIGVjaG8gItio2LTYutmR2YQg2KfZhNmF2YjYr9mK2YTigKYg2KPZiNmEINmF2LHYqSDYqNmK2KfYrtivINiv2YLZitmC2KkiCiAgcGtpbGwgLWYgImxsYW1hLXNlcnZlciIgMj4vZGV2L251bGwKICBub2h1cCBsbGFtYS1zZXJ2ZXIgLW0gIiRNT0RFTCIgLWMgMjA0OCAtdCA2IC0tcG9ydCAkUE9SVCAtLWhvc3QgMTI3LjAuMC4xID4gfi9zcnYwOS5sb2cgMj4mMSAmCiAgZm9yIGkgaW4gJChzZXEgMSA5MCk7IGRvIHNsZWVwIDI7IGN1cmwgLXMgLW0gMyAiaHR0cDovLzEyNy4wLjAuMTokUE9SVC92MS9tb2RlbHMiIHwgZ3JlcCAtcSAnImlkIicgJiYgYnJlYWs7IGRvbmUKZmkKdGVybXV4LXR0cy1zcGVhayAtbCBhciAi2KPZhtinINix2YHZitmC2Iwg2KfYqtmD2YTZhSIKd2hpbGUgdHJ1ZTsgZG8KICBlY2hvICLwn46kINin2KrZg9mE2YXigKYiCiAgVFhUPSQodGVybXV4LXNwZWVjaC10by10ZXh0IDI+L2Rldi9udWxsKQogIGlmIFsgLXogIiRUWFQiIF07IHRoZW4gZWNobyAiKNmF2LPZhdi52KrYtCDYrdin2KzYqdiMINis2LHZkdioINiq2KfZhtmKKSI7IGNvbnRpbnVlOyBmaQogIGVjaG8gItin2YbYqtmOOiAkVFhUIgogIGNhc2UgIiRUWFQiIGluCiAgICAq2K7YsdmI2KwqfCrYqNin2YoqfCrYs9mE2KfZhSp8KtmC2YHZhCopIHRlcm11eC10dHMtc3BlYWsgLWwgYXIgItmF2Lkg2KfZhNiz2YTYp9mF2KkiOyBicmVhayA7OwogIGVzYWMKICBCT0RZPSQoanEgLW5jIC0tYXJnIHMgIiRTWVMiIC0tYXJnIHQgIiRUWFQiICd7bWVzc2FnZXM6W3tyb2xlOiJzeXN0ZW0iLGNvbnRlbnQ6JHN9LHtyb2xlOiJ1c2VyIixjb250ZW50OiR0fV0sbWF4X3Rva2Vuczo0OCx0ZW1wZXJhdHVyZTowLjQsc3RvcDpbIlxuIl19JykKICBSRVNQPSQoY3VybCAtcyAtbSAxMjAgImh0dHA6Ly8xMjcuMC4wLjE6JFBPUlQvdjEvY2hhdC9jb21wbGV0aW9ucyIgLUggIkNvbnRlbnQtVHlwZTogYXBwbGljYXRpb24vanNvbiIgLWQgIiRCT0RZIikKICBBTlM9JChwcmludGYgJyVzJyAiJFJFU1AiIHwganEgLXIgJy5jaG9pY2VzWzBdLm1lc3NhZ2UuY29udGVudCAvLyBlbXB0eScgfCB0ciAtZCAnXHInIHwgc2VkICcvXiQvZCcgfCBoZWFkIC0yKQogIFsgLXogIiRBTlMiIF0gJiYgQU5TPSLZhdi52YTYtNiMINmF2YLYr9ix2KrYtCDYo9ix2K8g2K/ZhNmI2YLYqtmKLiIKICBlY2hvICLYsdmB2YrZgjogJEFOUyIKICB0ZXJtdXgtdHRzLXNwZWFrIC1sIGFyICIkQU5TIgpkb25lCnRlcm11eC13YWtlLXVubG9jayAyPi9kZXYvbnVsbAo= | base64 -d > ~/rafiq-voice.sh && chmod +x ~/rafiq-voice.sh && bash -n ~/rafiq-voice.sh && echo voice-script-ok && wc -l ~/rafiq-voice.sh'
sleep 45
say "-- download progress --"
$SSH "$PHONE_USER@$PHONE_IP" 'stat -c %s ~/jais09.gguf 2>/dev/null; tail -2 ~/dl09.log 2>/dev/null'
say "-- llama processes --"
$SSH "$PHONE_USER@$PHONE_IP" 'ps -eo pid,rss,args 2>/dev/null | grep -Ei "llama" | grep -v grep | head -4; echo "(end)"'
say "PHONE_STEP1_DONE"
