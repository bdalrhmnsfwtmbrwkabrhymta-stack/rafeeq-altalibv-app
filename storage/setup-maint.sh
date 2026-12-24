#!/bin/bash
# setup-maint: remove the phone TTS artifacts, gather diagnostics, install the polkit restart rule
set -u
V="$HOME/rafiq-server/voice"
say() { echo; echo "===== $* ====="; }
say "1. cleanup: tts warm service"
pkill -f "tts-server.py" 2>/dev/null
rm -f "$V/tts-server.py" "$V/tts-server.log" "$V/tts-phone.wav"
( crontab -l 2>/dev/null | grep -v "tts-server.py" ) | crontab - 2>/dev/null
echo "crontab now:"; crontab -l 2>/dev/null
echo "voice dir:"; ls -l "$V" | head -12
echo "listening on 9932:"; (ss -ltnp 2>/dev/null || netstat -ltnp 2>/dev/null) | grep 9932 || echo "9932 closed"

say "2. sudo capability"
sudo -n true 2>&1 && echo SUDO_NOPASS_OK || echo SUDO_NOPASS_NO
echo "-- sudo -n -l --"
sudo -n -l 2>&1 | tail -8

say "3. polkit rule"
if sudo -n tee /etc/polkit-1/rules.d/49-rafiq-restart.rules >/dev/null 2>&1 <<'POLKIT_EOF'
polkit.addRule(function(action, subject) {
  if (action.id == "org.freedesktop.systemd1.manage-units" &&
      subject.user == "et" &&
      action.lookup("unit") == "mutaalim-storage.service" &&
      action.lookup("verb") == "restart") {
    return polkit.Result.YES;
  }
});
POLKIT_EOF
then
  echo POLKIT_FILE_WRITTEN
  sudo -n systemctl restart polkit 2>&1 | tail -2 || true
  echo "rule file:"; ls -l /etc/polkit-1/rules.d/49-rafiq-restart.rules 2>&1
else
  echo POLKIT_WRITE_FAILED
fi

say "4. diagnostics"
echo "== uptime =="; uptime
echo "== mem =="; free -m
echo "== disk =="; df -h /
echo "== watchdog tail =="; tail -20 /home/et/rafiq-server/watchdog.log 2>/dev/null || echo "no watchdog.log"
echo "== server errors 24h =="; sudo -n journalctl -u mutaalim-storage --since "24 hours ago" --no-pager 2>/dev/null | grep -iE "error|traceback|exception| 500 " | tail -30 || echo "journalctl unavailable"
echo "== backups =="; ls -lh /home/et/rafiq-server/backups 2>/dev/null | tail -5
echo "== timers =="; systemctl list-timers --all --no-pager 2>/dev/null | grep -i rafiq || echo "no rafiq timers"
echo "== watchdog process =="; ps -eo pid,etime,args | grep -i watchdog | grep -v grep | head -4
echo "== at available =="; command -v at || echo "no at"

say "5. restart test (this kills the setup runner; rc written to /tmp/polkit-restart.rc)"
rm -f /tmp/polkit-restart.rc
sudo -n -u et systemctl restart mutaalim-storage
echo "rc=$?" > /tmp/polkit-restart.rc
echo "MAINT_DONE"
