#!/bin/bash
# setup-maint v7: final verification of the cleanup and the watchdog
set -u
R="$HOME/rafiq-server"; V="$R/voice"
echo "===== voice dir ====="
ls -l "$V" | head -14
echo "tts-server.py present? $(ls "$V/tts-server.py" 2>/dev/null || echo NO)"
echo "tts-phone.wav present? $(ls "$V/tts-phone.wav" 2>/dev/null || echo NO)"
echo "===== port 9932 ====="
(ss -ltn 2>/dev/null || netstat -ltn 2>/dev/null) | grep 9932 || echo "9932 closed"
echo "===== crontab ====="
crontab -l 2>/dev/null
echo "===== watchdog ====="
echo "sudo lines: $(grep -c sudo "$R/watchdog.py")"
echo "backup: $(ls "$R"/watchdog.py.bak-* 2>/dev/null | tail -1)"
echo "===== polkit ====="
ls -l /etc/polkit-1/rules.d/49-rafiq-restart.rules 2>&1 | head -2
sudo -n -l 2>/dev/null | grep -i systemctl
echo "===== voice assistant alive ====="
pgrep -af voice-assistant.py | head -2 || echo "not running"
curl -sk -m 5 "http://127.0.0.1:8443/voice/health" | head -c 120; echo
echo "MAINT7_DONE"
