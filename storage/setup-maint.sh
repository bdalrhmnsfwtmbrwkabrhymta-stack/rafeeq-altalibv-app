#!/bin/bash
# setup-maint v3: install the fixed watchdog.py (sudo -n first), verify, then test a real restart
set -u
SHA="${RAFIQ_SETUP_SHA:-}"
W="$HOME/rafiq-server/watchdog.py"
say() { echo; echo "===== $* ====="; }
say "1. current installed watchdog"
md5sum "$W" 2>&1
grep -n "sudo" "$W" 2>/dev/null | head -5 || echo "NO sudo in the installed watchdog"
say "2. download the fixed version from the same commit"
curl -sS --max-time 40 -o /tmp/wd-new.py "https://raw.githubusercontent.com/bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app/$SHA/storage/watchdog.py"
wc -l /tmp/wd-new.py; md5sum /tmp/wd-new.py
grep -n '"sudo", "-n"' /tmp/wd-new.py | head -3
python3 -m py_compile /tmp/wd-new.py && echo COMPILE_OK || echo COMPILE_FAIL
say "3. install with backup"
if [ -s /tmp/wd-new.py ] && grep -q '"sudo", "-n"' /tmp/wd-new.py; then
  cp -p "$W" "$W.bak-$(date +%Y%m%d-%H%M%S)"
  cat /tmp/wd-new.py > "$W"
  chmod 755 "$W"
  md5sum "$W"
  echo "sudo lines: $(grep -c sudo "$W")"
  echo WATCHDOG_INSTALLED
else
  echo WATCHDOG_NOT_INSTALLED
fi
say "4. watchdog one manual run"
timeout 60 /usr/bin/python3 "$W" 2>&1 | tail -5; echo "wd_rc=$?"
say "5. sudoers entries mentioning systemctl"
sudo -n -l 2>/dev/null | grep -i "systemctl" || echo "(none listed)"
say "6. real restart test with the exact watchdog command"
sudo -n systemctl restart mutaalim-storage; echo "restart_rc=$?"
say "MAINT3_DONE"
