#!/bin/bash
# setup-phone v20: tooling check, copy gemini key, test Gemini TTS on the phone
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
say "-- tooling --"
$SSH "$PHONE_USER@$PHONE_IP" 'for c in python3 ffmpeg sox termux-media-player jq curl; do printf "%s: %s\n" "$c" "$(command -v $c || echo MISSING)"; done'
say "-- write tts_gemini.sh --"
$SSH "$PHONE_USER@$PHONE_IP" 'cat > /data/data/com.termux/files/home/t.b64 <<"B64EOF"
IyEvZGF0YS9kYXRhL2NvbS50ZXJtdXgvZmlsZXMvdXNyL2Jpbi9iYXNoCiMg2YbYtSDihpIg2LXZiNiqIEdlbWluaSDihpIg2KrYtNi62YrZhC4g2YTZiCDZgdi02YQ6IHRlcm11eC10dHMtc3BlYWsKc2V0IC11ClRFWFQ9IiR7MTot2KfYrtiq2KjYp9ixfSIKS0VZPSQoY2F0ICIkSE9NRS8uZ2VtaW5pX2tleSIgMj4vZGV2L251bGwpCmlmIFsgLXogIiRLRVkiIF07IHRoZW4gZWNobyAibm9fa2V5IC0+IGZhbGxiYWNrIjsgdGVybXV4LXR0cy1zcGVhayAtbCBhciAiJFRFWFQiOyBleGl0IDA7IGZpCkJPRFk9JChqcSAtbmMgLS1hcmcgdCAiU2F5IGluIGEgd2FybSBFZ3lwdGlhbiBBcmFiaWMgdm9pY2U6ICRURVhUIiAne2NvbnRlbnRzOlt7cGFydHM6W3t0ZXh0OiR0fV19XSxnZW5lcmF0aW9uQ29uZmlnOntyZXNwb25zZU1vZGFsaXRpZXM6WyJBVURJTyJdLHNwZWVjaENvbmZpZzp7bGFuZ3VhZ2VDb2RlOiJhci1FRyIsdm9pY2VDb25maWc6e3ByZWJ1aWx0Vm9pY2VDb25maWc6e3ZvaWNlTmFtZToiS29yZSJ9fX19fScpClM9JChkYXRlICslcyVOKQpjdXJsIC1zIC1tIDMwIC1YIFBPU1QgImh0dHBzOi8vZ2VuZXJhdGl2ZWxhbmd1YWdlLmdvb2dsZWFwaXMuY29tL3YxYmV0YS9tb2RlbHMvZ2VtaW5pLTIuNS1mbGFzaC1wcmV2aWV3LXR0czpnZW5lcmF0ZUNvbnRlbnQiIC1IICJ4LWdvb2ctYXBpLWtleTogJEtFWSIgLUggIkNvbnRlbnQtVHlwZTogYXBwbGljYXRpb24vanNvbiIgLWQgIiRCT0RZIiAtbyAiJEhPTUUvdHRzLmpzb24iCkU9JChkYXRlICslcyVOKQplY2hvICJnZW1pbmlfdHRzX21zPSQoKCAoRS1TKS8xMDAwMDAwICkpIgpEQVRBPSQoanEgLXIgJy5jYW5kaWRhdGVzWzBdLmNvbnRlbnQucGFydHNbMF0uaW5saW5lRGF0YS5kYXRhIC8vICIiJyAiJEhPTUUvdHRzLmpzb24iIDI+L2Rldi9udWxsKQppZiBbIC16ICIkREFUQSIgXTsgdGhlbgogIGVjaG8gImdlbWluaV9mYWlsPSQoanEgLXIgJy5lcnJvci5tZXNzYWdlIC8vICJubyBhdWRpbyInICIkSE9NRS90dHMuanNvbiIgMj4vZGV2L251bGwgfCBoZWFkIC1jIDEyMCkiCiAgdGVybXV4LXR0cy1zcGVhayAtbCBhciAiJFRFWFQiCiAgZXhpdCAwCmZpCnByaW50ZiAnJXMnICIkREFUQSIgfCBiYXNlNjQgLWQgPiAiJEhPTUUvdHRzLnBjbSIKcHl0aG9uMyAtICIkSE9NRS90dHMucGNtIiAiJEhPTUUvdHRzLndhdiIgPDwnUFknCmltcG9ydCBzeXMsIHdhdmUKc3JjLCBkc3QgPSBzeXMuYXJndlsxXSwgc3lzLmFyZ3ZbMl0KcGNtID0gb3BlbihzcmMsICdyYicpLnJlYWQoKQp3aXRoIHdhdmUub3Blbihkc3QsICd3YicpIGFzIHc6CiAgICB3LnNldG5jaGFubmVscygxKTsgdy5zZXRzYW1wd2lkdGgoMik7IHcuc2V0ZnJhbWVyYXRlKDI0MDAwKTsgdy53cml0ZWZyYW1lcyhwY20pCnByaW50KCJ3YXZfc2Vjb25kcz0lLjFmIiAlIChsZW4ocGNtKSAvIDIuMCAvIDI0MDAwKSkKUFkKUD0kKGRhdGUgKyVzJU4pCnRlcm11eC1tZWRpYS1wbGF5ZXIgcGxheSAiJEhPTUUvdHRzLndhdiIgMj4mMSB8IGhlYWQgLTMKZWNobyAicGxheV9jYWxsX21zPSQoKCAoJChkYXRlICslcyVOKSAtIFApIC8gMTAwMDAwMCApKSIK
B64EOF
base64 -d /data/data/com.termux/files/home/t.b64 > /data/data/com.termux/files/home/tts_gemini.sh; rm -f /data/data/com.termux/files/home/t.b64; chmod +x /data/data/com.termux/files/home/tts_gemini.sh; bash -n /data/data/com.termux/files/home/tts_gemini.sh && echo tts-script-ok'
say "-- copy gemini key to the phone (from the laptop voice config) --"
KEYPATH=$HOME/rafiq-server/voice/config.json
if [ -f "$KEYPATH" ]; then
  jq -r '.gemini_key // empty' "$KEYPATH" | ssh -o StrictHostKeyChecking=no -o UserKnownHostsFile=/dev/null -o BatchMode=yes -o ConnectTimeout=20 -o LogLevel=ERROR -i "$KEY" -p "$PHONE_PORT" "$PHONE_USER@$PHONE_IP" 'umask 077; cat > ~/.gemini_key; wc -c < ~/.gemini_key'
else
  say "no voice config at $KEYPATH"
fi
say "-- gemini tts test --"
$SSH "$PHONE_USER@$PHONE_IP" 'bash /data/data/com.termux/files/home/tts_gemini.sh "أهلاً يا عبد الرحمن، أنا رفيق، الصوت ده من جوجل" 2>&1 | head -12'
say "PHONE_STEP9_DONE"
