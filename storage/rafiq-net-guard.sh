#!/bin/bash
# rafiq-net-guard.sh - keep the tailnet path to the laptop alive.
# Fixes ONLY the network layer: tailscaled, funnel on 443 -> 127.0.0.1:8088, wifi power save.
# It never starts, stops or restarts the app service (mutaalim-storage).
# Exit code is always 0: a guard must not fail the timer.
set -u

LOG="${RAFIQ_HOME:-$HOME/rafiq-server}/net-guard.log"
APP_PORT="8088"
mkdir -p "$(dirname "$LOG")" 2>/dev/null || true
say() { echo "$(date '+%Y-%m-%d %H:%M:%S') $*" >>"$LOG" 2>/dev/null || true; }
changed=0

backend_state() {
  tailscale status --json 2>/dev/null | python3 -c 'import json,sys
try:
    d = json.load(sys.stdin)
except Exception:
    print("")
    raise SystemExit
print(d.get("BackendState") or "")' 2>/dev/null
}

# 1) tailscaled running
if ! systemctl is-active --quiet tailscaled; then
  say "FIX tailscaled inactive -> start"
  sudo -n systemctl start tailscaled || say "FAIL start tailscaled"
  sleep 3
  changed=1
fi

# 2) backend not offline / stopped
state="$(backend_state)"
if [ "$state" != "Running" ]; then
  say "FIX backend state '${state:-unknown}' -> restart tailscaled"
  sudo -n systemctl restart tailscaled || say "FAIL restart tailscaled"
  sleep 5
  state="$(backend_state)"
  changed=1
fi
if [ "$state" != "Running" ]; then
  say "WARN backend still '${state:-unknown}' after restart"
fi

# 3) funnel still pointing at the app port
if ! tailscale funnel status 2>/dev/null | grep -q "127.0.0.1:${APP_PORT}"; then
  say "FIX funnel missing -> re-apply https=443 -> 127.0.0.1:${APP_PORT}"
  tailscale funnel --bg --https=443 "http://127.0.0.1:${APP_PORT}" >>"$LOG" 2>&1 \
    || say "FAIL funnel re-apply"
  changed=1
fi

# 4) wifi power save off (best effort: NetworkManager may reset it)
for wdir in /sys/class/net/*/wireless; do
  [ -e "$wdir" ] || continue
  iface="$(basename "$(dirname "$wdir")")"
  cur="$(iw dev "$iface" get power_save 2>/dev/null | awk '{print $NF}')"
  if [ "$cur" != "off" ]; then
    if sudo -n iw dev "$iface" set power_save off 2>/dev/null; then
      say "FIX wifi power_save off on $iface"
    else
      say "WARN could not set power_save off on $iface (was '${cur:-unknown}')"
    fi
    changed=1
  fi
done

if [ "$changed" = "1" ]; then
  say "guard finished: fixes applied"
fi
exit 0
