#!/bin/bash
# setup-maint v2: read the previous log, check privileges, unit policy, polkit state
set -u
say() { echo; echo "===== $* ====="; }
say "0. previous log head"
head -30 "$HOME/rafiq-server/setup-maint.log" 2>/dev/null | sed -n '1,30p'
say "1. identity"
id
echo "whoami: $(whoami)"
echo "server process owner:"; ps -eo user,pid,args | grep "server.py" | grep -v grep | head -3
say "2. sudo"
sudo -n true 2>&1 && echo SUDO_NOPASS_OK || echo SUDO_NOPASS_NO
sudo -n -l 2>&1 | tail -10
say "3. polkit state"
ls -ld /etc/polkit-1 /etc/polkit-1/rules.d 2>&1
ls -l /etc/polkit-1/rules.d/ 2>&1 | head -8
echo "-- our rule --"; cat /etc/polkit-1/rules.d/49-rafiq-restart.rules 2>&1 | head -12
say "4. unit policy"
systemctl cat mutaalim-storage 2>&1 | grep -iE "Restart|User=|ExecStart|WorkingDirectory" | head -8
systemctl show mutaalim-storage -p Restart -p RestartUSec -p User 2>&1 | head -5
say "5. watchdog: how is it run"
crontab -l 2>/dev/null | grep -i watchdog
sudo -n crontab -l -u root 2>/dev/null | grep -i watchdog || echo "(no root crontab read)"
ls -l "$HOME/rafiq-server/watchdog.py" 2>&1
say "6. watchdog restart call"
grep -n "systemctl\|restart" "$HOME/rafiq-server/watchdog.py" 2>/dev/null | head -8
say "MAINT2_DONE"
