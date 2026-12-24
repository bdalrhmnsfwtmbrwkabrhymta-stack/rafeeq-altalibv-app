#!/bin/bash
# setup-phone v18: reasoning off + find the request shape that returns Arabic content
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
say "-- write new test-voice.sh --"
$SSH "$PHONE_USER@$PHONE_IP" 'cat > /data/data/com.termux/files/home/u.b64 <<"B64EOF"
IyEvZGF0YS9kYXRhL2NvbS50ZXJtdXgvZmlsZXMvdXNyL2Jpbi9iYXNoCnNldCAtdQpVPWh0dHA6Ly8xMjcuMC4wLjE6OTkzMS92MS9jaGF0L2NvbXBsZXRpb25zClNZUz0i2KfZhtiqINmF2LPYp9i52K8g2KfYs9mF2YMg2LHZgdmK2YIuINix2K8g2KjYs9i32LEg2YjYp9it2K8g2YLYtdmK2LEg2KzYr9mL2Kcg2KjYp9mE2LnYp9mF2YrYqSDYp9mE2YXYtdix2YrYqdiMINmF2LQg2KPZg9iq2LEg2YXZhiAxMiDZg9mE2YXYqSIKUT0i2KfYstmK2YMg2YrYpyDYsdmB2YrZgtiMINin2YbYqiDYtNi62KfZhNifIgp0cnkoKSB7CiAgbGFiZWw9IiQxIjsgZXh0cmE9IiQyIgogIEJPRFk9JChqcSAtbmMgLS1hcmcgcyAiJFNZUyIgLS1hcmcgdCAiJFEiIC0tYXJnanNvbiBlICIkZXh0cmEiICd7bWVzc2FnZXM6W3tyb2xlOiJzeXN0ZW0iLGNvbnRlbnQ6JHN9LHtyb2xlOiJ1c2VyIixjb250ZW50OiR0fV0sbWF4X3Rva2Vuczo2MCx0ZW1wZXJhdHVyZTowLjR9ICsgJGUnKQogIFM9JChkYXRlICslcyVOKQogIFI9JChjdXJsIC1zIC1tIDEyMCAiJFUiIC1IICJDb250ZW50LVR5cGU6IGFwcGxpY2F0aW9uL2pzb24iIC1kICIkQk9EWSIpCiAgRT0kKGRhdGUgKyVzJU4pCiAgQz0kKHByaW50ZiAnJXMnICIkUiIgfCBqcSAtciAnLmNob2ljZXNbMF0ubWVzc2FnZS5jb250ZW50IC8vICIiJyB8IHRyIC1kICdccicpCiAgUkM9JChwcmludGYgJyVzJyAiJFIiIHwganEgLXIgJy5jaG9pY2VzWzBdLm1lc3NhZ2UucmVhc29uaW5nX2NvbnRlbnQgLy8gIiInIHwgdHIgLWQgJ1xyJyB8IGhlYWQgLWMgODApCiAgVD0kKHByaW50ZiAnJXMnICIkUiIgfCBqcSAtciAnLnRpbWluZ3MucHJlZGljdGVkX3Blcl9zZWNvbmQgLy8gMCcgMj4vZGV2L251bGwpCiAgZWNobyAiWyRsYWJlbF0gd2FsbF9tcz0kKCggKEUtUykvMTAwMDAwMCApKSB0cHM9JFQiCiAgZWNobyAiWyRsYWJlbF0gY29udGVudD08JEM+IgogIGVjaG8gIlskbGFiZWxdIHJlYXNvbmluZz08JFJDPiIKfQp0cnkgcGxhaW4gJ3t9Jwp0cnkgbm8tdGhpbmsgJ3siY2hhdF90ZW1wbGF0ZV9rd2FyZ3MiOnsiZW5hYmxlX3RoaW5raW5nIjpmYWxzZX19Jwo=
B64EOF
base64 -d /data/data/com.termux/files/home/u.b64 > /data/data/com.termux/files/home/test-voice.sh; rm -f /data/data/com.termux/files/home/u.b64; chmod +x /data/data/com.termux/files/home/test-voice.sh; bash -n /data/data/com.termux/files/home/test-voice.sh && echo test-ok'
say "-- restart server: reasoning none --"
$SSH "$PHONE_USER@$PHONE_IP" 'pkill -x llama-server; sleep 2; nohup llama-server -m /data/data/com.termux/files/home/jais09.gguf -c 2048 -t 6 --reasoning-format none --no-reasoning-preserve --port 9931 --host 127.0.0.1 > /data/data/com.termux/files/home/srv09.log 2>&1 < /dev/null & echo started; exit 0'
for i in 1 2 3 4 5 6; do
  sleep 7
  READY=$($SSH "$PHONE_USER@$PHONE_IP" 'curl -s -m 4 http://127.0.0.1:9931/v1/models | head -c 60' 2>/dev/null)
  case "$READY" in *'"id"'*) say "serving after ~$((i*7))s"; break ;; esac
done
say "-- srv log --"
$SSH "$PHONE_USER@$PHONE_IP" 'tail -3 /data/data/com.termux/files/home/srv09.log 2>/dev/null; echo "(end)"'
say "-- request shapes --"
$SSH "$PHONE_USER@$PHONE_IP" 'bash /data/data/com.termux/files/home/test-voice.sh 2>&1'
say "PHONE_STEP7_DONE"
