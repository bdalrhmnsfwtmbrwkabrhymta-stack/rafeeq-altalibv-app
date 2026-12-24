#!/usr/bin/env bash
set -u
U=et
APP=/home/$U/rafiq-server
PASS=0
FAIL=0
say() { printf '%s\n' "$*"; }
res() { if [ "$2" -eq 0 ]; then say "PASS $1"; PASS=$((PASS+1)); else say "FAIL $1"; FAIL=$((FAIL+1)); fi }
if [ "$(id -u)" -ne 0 ]; then say "FAIL not root - run: sudo bash $0"; exit 1; fi
say "== 0 preflight =="
say "user=$U app=$APP"
[ -d "$APP" ] || { say "FAIL $APP missing"; exit 1; }
ss -lntp 2>/dev/null | grep -E ':(22|8088)\b' || say "WARN no listener on 22/8088 seen"
TSIF=$(ip -o link show 2>/dev/null | awk -F': ' '{print $2}' | sed 's/@.*//' | grep -m1 '^tailscale' || true)
say "tailscale_iface=${TSIF:-none}"
tailscale status 2>/dev/null | head -3 || say "WARN tailscale status unavailable"
say "== 1 firewall (ufw) =="
command -v ufw >/dev/null 2>&1 || DEBIAN_FRONTEND=noninteractive apt-get install -y ufw >/dev/null 2>&1
command -v ufw >/dev/null 2>&1
res "ufw installed" $?
ufw --force default deny incoming >/dev/null 2>&1
res "default deny incoming" $?
ufw --force default allow outgoing >/dev/null 2>&1
res "default allow outgoing" $?
if [ -n "${TSIF:-}" ]; then ufw allow in on "$TSIF" >/dev/null 2>&1; res "allow in on $TSIF" $?; else say "WARN no tailscale interface - skipped tailscale allow rule"; fi
ufw allow 22/tcp >/dev/null 2>&1
res "allow 22/tcp (ssh)" $?
ufw --force enable >/dev/null 2>&1
res "ufw enabled" $?
say "-- ufw status --"
ufw status verbose 2>/dev/null | sed -n '1,15p'
say "== 2 secrets permissions =="
for f in token config.json fcm-service-account.json; do
  if [ -e "$APP/$f" ]; then chown "$U:$U" "$APP/$f" 2>/dev/null; chmod 600 "$APP/$f" 2>/dev/null; res "600 $f" $?; else say "SKIP $f not present"; fi
done
chown -R "$U:$U" "$APP/data" 2>/dev/null
chmod 700 "$APP/data" 2>/dev/null
res "700 data dir" $?
for f in "$APP"/data/chat.db "$APP"/data/chat.db-wal "$APP"/data/chat.db-shm; do [ -e "$f" ] && chmod 600 "$f" 2>/dev/null; done
res "600 chat.db (+wal/shm)" $?
chown -R "$U:$U" "$APP/backups" 2>/dev/null
chmod 700 "$APP/backups" 2>/dev/null
res "700 backups dir" $?
find "$APP/backups" -type f -name 'chat-*.db' -exec chmod 600 {} + 2>/dev/null
res "600 backup files" $?
chmod 700 "$APP" 2>/dev/null
res "700 app dir" $?
say "-- current modes --"
stat -c '%a %U %n' "$APP" "$APP/data" "$APP/backups" 2>/dev/null
for f in token config.json fcm-service-account.json; do [ -e "$APP/$f" ] && stat -c '%a %U %n' "$APP/$f"; done
say "== 3 auth mode (read only, no change) =="
MODE=$(python3 -c 'import json;print(json.load(open("/home/et/rafiq-server/config.json")).get("auth_mode","shared"))' 2>/dev/null || echo unknown)
say "auth_mode=$MODE"
ss -lntp 2>/dev/null | grep -E ':8088\b' || say "WARN 8088 not listening"
say "== 4 unattended security updates =="
DEBIAN_FRONTEND=noninteractive apt-get install -y unattended-upgrades >/dev/null 2>&1
res "install unattended-upgrades" $?
printf 'APT::Periodic::Update-Package-Lists "1";\nAPT::Periodic::Unattended-Upgrade "1";\n' > /etc/apt/apt.conf.d/20auto-upgrades
res "write 20auto-upgrades" $?
systemctl enable --now unattended-upgrades >/dev/null 2>&1
res "enable unattended-upgrades" $?
say "enabled=$(systemctl is-enabled unattended-upgrades 2>/dev/null) active=$(systemctl is-active unattended-upgrades 2>/dev/null)"
say "== 5 daily archive 05:00, keep 14 =="
if [ -f "$APP/backup-keep14.sh" ]; then say "SKIP archive script already present"; else
  cat > "$APP/backup-keep14.sh" <<'B14'
#!/bin/sh
set -u
APP=/home/et/rafiq-server
K=$APP/backups/keep14
mkdir -p "$K"
NEW=$(ls -1t "$APP"/backups/chat-*.db 2>/dev/null | head -1)
if [ -z "$NEW" ]; then echo "archive: no backup found"; exit 1; fi
AGE=$(( $(date +%s) - $(stat -c %Y "$NEW") ))
if [ "$AGE" -gt 108000 ]; then echo "archive: newest backup older than 30h: $NEW"; exit 1; fi
cp -p "$NEW" "$K/"
ls -1t "$K"/chat-*.db 2>/dev/null | tail -n +15 | while read -r old; do rm -f "$old"; done
echo "archive: stored $(basename "$NEW") keep14=$(ls -1 "$K"/chat-*.db 2>/dev/null | wc -l)"
B14
  chown "$U:$U" "$APP/backup-keep14.sh" 2>/dev/null
  chmod 700 "$APP/backup-keep14.sh" 2>/dev/null
  res "write backup-keep14.sh" $?
fi
cat > /etc/systemd/system/rafiq-backup-keep14.service <<'B14S'
[Unit]
Description=Rafiq daily backup archive (keep 14)
After=mutaalim-storage.service

[Service]
Type=oneshot
User=et
Group=et
ExecStart=/home/et/rafiq-server/backup-keep14.sh
Nice=10
B14S
res "write archive service" $?
cat > /etc/systemd/system/rafiq-backup-keep14.timer <<'B14T'
[Unit]
Description=Rafiq daily backup archive at 05:00

[Timer]
OnCalendar=*-*-* 05:00:00
Persistent=true
RandomizedDelaySec=120

[Install]
WantedBy=timers.target
B14T
res "write archive timer" $?
systemctl daemon-reload >/dev/null 2>&1
res "daemon-reload" $?
systemctl enable --now rafiq-backup-keep14.timer >/dev/null 2>&1
res "enable archive timer" $?
say "timer_next=$(systemctl list-timers rafiq-backup-keep14.timer --no-pager 2>/dev/null | sed -n '2p')"
say "-- run archive once now --"
sudo -u "$U" "$APP/backup-keep14.sh"
res "archive run" $?
say "== 5b restore test (from the backup file itself) =="
NEW=$(ls -1t "$APP"/backups/chat-*.db 2>/dev/null | head -1)
if [ -n "${NEW:-}" ]; then
  say "backup_file=$(basename "$NEW")"
  TMP=$(mktemp /tmp/rafiq-restore-XXXXXX.db)
  cp -p "$NEW" "$TMP"
  chmod 600 "$TMP"
  python3 - "$TMP" <<'PY'
import sqlite3, sys
c = sqlite3.connect(sys.argv[1])
for t in ("cohorts", "cohort_members", "messages"):
    try:
        print("restore", t, c.execute("select count(*) from " + t).fetchone()[0])
    except Exception as e:
        print("restore", t, "ERROR", type(e).__name__)
c.close()
PY
  res "restore test opened the backup" $?
  rm -f "$TMP"
  if [ -e "$TMP" ]; then say "FAIL temp restore file still present"; FAIL=$((FAIL+1)); else say "PASS temp restore file removed"; PASS=$((PASS+1)); fi
else
  say "FAIL no backup file for restore test"
  FAIL=$((FAIL+1))
fi
say "-- sizes --"
du -sh "$APP/data" "$APP/backups" "$APP/backups/keep14" 2>/dev/null || true
say "backup_files=$(ls -1 "$APP"/backups/chat-*.db 2>/dev/null | wc -l) keep14=$(ls -1 "$APP"/backups/keep14/chat-*.db 2>/dev/null | wc -l)"
say "== 6 exposure check =="
ss -lntp 2>/dev/null | grep -v -e '127.0.0.1' -e '\[::1\]' | sed -n '1,12p' || true
systemctl is-active mutaalim-storage 2>/dev/null
curl -s -o /tmp/rafiq-health.json -w 'health_http=%{http_code}\n' http://127.0.0.1:8088/health 2>/dev/null || say "WARN health check failed"
head -c 300 /tmp/rafiq-health.json 2>/dev/null; say ""
say "== 7 sudoers: restart this one unit only =="
SC=$(command -v systemctl 2>/dev/null || echo /usr/bin/systemctl)
TMPF=/tmp/rafiq-sudoers-test
printf '%s ALL=(root) NOPASSWD: %s restart mutaalim-storage\n' "$U" "$SC" > "$TMPF"
chmod 600 "$TMPF"
if visudo -c -f "$TMPF" >/dev/null 2>&1; then
  install -m 440 -o root -g root "$TMPF" /etc/sudoers.d/rafiq-deploy
  res "install /etc/sudoers.d/rafiq-deploy" $?
  if visudo -c >/dev/null 2>&1; then res "visudo -c after install" 0; else rm -f /etc/sudoers.d/rafiq-deploy; res "visudo -c after install (file removed)" 1; fi
else
  say "FAIL sudoers syntax check failed - nothing installed"
  FAIL=$((FAIL+1))
fi
rm -f "$TMPF"
stat -c '%a %U %n' /etc/sudoers.d/rafiq-deploy 2>/dev/null || say "SKIP sudoers file absent"
sudo -l -U "$U" 2>/dev/null | grep -i 'mutaalim-storage' || say "WARN rule not listed for $U"
say "== summary: PASS=$PASS FAIL=$FAIL =="
say "If health_http=200 and the service is active, nothing was broken."
