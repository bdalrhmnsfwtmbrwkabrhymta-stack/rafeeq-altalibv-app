#!/usr/bin/env bash
# setup-net-guard.sh - install a 5-minute network guard + lock the power settings.
#
# What it installs:
#   1. /usr/local/bin/rafiq-net-guard.sh  (tailscaled / funnel / wifi power save only)
#   2. rafiq-net-guard.service + .timer    (every 5 minutes, from boot)
#   3. tailscaled enabled at boot
# Scope: network path only. It never touches mutaalim-storage or any data.
# It NEVER touches mutaalim-storage (the app service). All output is ASCII.
set -u
RAFIQ_HOME="${RAFIQ_HOME:-$HOME/rafiq-server}"
SHA="${RAFIQ_SETUP_SHA:-}"
RAW="${RAFIQ_RAW_BASE:-https://raw.githubusercontent.com/bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app}"
LOG="$RAFIQ_HOME/setup-net-guard.log"
mkdir -p "$RAFIQ_HOME"
: >"$LOG"
say() { echo "$*" | tee -a "$LOG"; }
fail() { say "FAIL: $*"; exit 1; }

say "== setup-net-guard $(date '+%Y-%m-%d %H:%M:%S') =="

# ---------- 0) current state (before) ----------
say "-- before --"
say "tailscaled: $(systemctl is-enabled tailscaled 2>/dev/null || echo unknown) / $(systemctl is-active tailscaled 2>/dev/null || echo unknown)"
say "funnel: $(tailscale funnel status 2>/dev/null | tr '\n' ' ' | cut -c1-160 || echo '(none)')"

# ---------- 1) the guard script ----------
[ -n "$SHA" ] || fail "RAFIQ_SETUP_SHA is empty (must be the 40-char commit sha)"
say "-- downloading rafiq-net-guard.sh from $SHA"
curl -fsSL "$RAW/$SHA/storage/rafiq-net-guard.sh" -o /tmp/rafiq-net-guard.sh \
  || fail "download of rafiq-net-guard.sh failed"
bash -n /tmp/rafiq-net-guard.sh || fail "rafiq-net-guard.sh has a syntax error"
install -m 755 /tmp/rafiq-net-guard.sh /usr/local/bin/rafiq-net-guard.sh || fail "install guard failed"
say "installed /usr/local/bin/rafiq-net-guard.sh"

# ---------- 2) systemd service + timer ----------
sudo -n tee /etc/systemd/system/rafiq-net-guard.service >/dev/null <<'UNIT' || fail "write service failed"
[Unit]
Description=rafiq network guard (tailscaled, funnel, wifi power save)
After=network-online.target tailscaled.service
Wants=network-online.target

[Service]
Type=oneshot
User=__RAFIQ_USER__
Environment=RAFIQ_HOME=__RAFIQ_HOME__
ExecStart=/usr/local/bin/rafiq-net-guard.sh
UNIT
sudo -n tee /etc/systemd/system/rafiq-net-guard.timer >/dev/null <<'UNIT' || fail "write timer failed"
[Unit]
Description=rafiq network guard every 5 minutes

[Timer]
OnBootSec=90s
OnUnitActiveSec=5min
AccuracySec=30s
Unit=rafiq-net-guard.service

[Install]
WantedBy=timers.target
UNIT
sudo -n sed -i "s|__RAFIQ_USER__|$(id -un)|; s|__RAFIQ_HOME__|$RAFIQ_HOME|" /etc/systemd/system/rafiq-net-guard.service \
  || fail "render service failed"
sudo -n systemctl daemon-reload || fail "daemon-reload failed"
sudo -n systemctl enable --now rafiq-net-guard.timer || fail "enable timer failed"
say "timer: $(systemctl is-enabled rafiq-net-guard.timer) / $(systemctl is-active rafiq-net-guard.timer)"

# ---------- 5) tailscaled at boot ----------
sudo -n systemctl enable tailscaled >/dev/null 2>&1 || say "note: could not enable tailscaled"
say "tailscaled enabled: $(systemctl is-enabled tailscaled 2>/dev/null || echo unknown)"

# ---------- 6) run the guard once ----------
say "-- running the guard once --"
/usr/local/bin/rafiq-net-guard.sh
tail -n 6 "$RAFIQ_HOME/net-guard.log" 2>/dev/null | sed 's/^/guard: /' | tee -a "$LOG"

# ---------- 7) after ----------
say "-- after --"
say "timer: $(systemctl is-enabled rafiq-net-guard.timer 2>/dev/null || echo unknown) / $(systemctl is-active rafiq-net-guard.timer 2>/dev/null || echo unknown)"
say "app service untouched: $(systemctl is-active mutaalim-storage 2>/dev/null || echo unknown)"
say "NET_GUARD_OK"
