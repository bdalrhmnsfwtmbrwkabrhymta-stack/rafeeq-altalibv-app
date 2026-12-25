#!/usr/bin/env bash
# setup-llama-diag.sh - everything needed to explain why the local model stopped.
#
# Read-only. No restart, no writes outside the log it appends one line to.
# Prints (all ASCII):
#   when, who, cron daemon state, the model cron lines, llm dir listing,
#   last 40 lines of llm/cron.log, last 20 lines of llm/llm.log,
#   the llama-server process (pid, rss, vsz, elapsed), VmPeak/VmSize from /proc,
#   free -m, and an HTTP probe of 9931/health.
set -u

APP=/home/et/rafiq-server
LLM=$APP/llm
PORT=9931
CRONLOG=$LLM/cron.log
LOG=$LLM/llm.log
WRAP=$LLM/run-llama.sh

say() { echo "$*"; }
head1() { echo; echo "== $* =="; }

say "llama-diag $(date -u +%Y-%m-%dT%H:%M:%SZ) user=$(id -un) host=$(hostname 2>/dev/null)"

head1 "cron daemon"
CRON_STATE=$(systemctl is-active cron 2>/dev/null | head -n 1)
[ -n "${CRON_STATE:-}" ] || CRON_STATE=$(systemctl is-active crond 2>/dev/null | head -n 1)
say "cron=${CRON_STATE:-unknown}"

head1 "model cron lines"
crontab -l 2>/dev/null | grep -E 'run-llama|setup-model|speedtest' || say "(none)"

head1 "crontab total lines"
say "total=$(crontab -l 2>/dev/null | grep -vc '^#')"

head1 "llm dir"
ls -l "$LLM" 2>/dev/null | head -n 30 || say "(missing)"

head1 "wrapper sha256 and first lines"
if [ -f "$WRAP" ]; then
  say "sha256=$(sha256sum "$WRAP" | cut -d' ' -f1) mode=$(stat -c '%a %U:%G' "$WRAP") mtime=$(stat -c '%y' "$WRAP")"
  sed -n '1,12p' "$WRAP"
else
  say "(no wrapper at $WRAP)"
fi

head1 "cron.log tail 40"
tail -n 40 "$CRONLOG" 2>/dev/null || say "(no cron.log)"

head1 "llm.log tail 20"
tail -n 20 "$LOG" 2>/dev/null || say "(no llm.log)"
say "llm.log size=$(stat -c %s "$LOG" 2>/dev/null || echo 0) mtime=$(stat -c '%y' "$LOG" 2>/dev/null || echo none)"

head1 "llama-server process"
ps -eo pid,ppid,rss,vsz,etime,args 2>/dev/null | grep -F 'llama-server' | grep -v 'grep' || say "(no llama-server process)"

head1 "vm counters of the live model"
for pid in $(pgrep -f 'llama-server' 2>/dev/null); do
  say "pid=$pid $(awk '/VmPeak|VmSize|VmRSS|VmHWM/{printf "%s=%s%s ", $1, $2, $3}' "/proc/$pid/status" 2>/dev/null)"
done

head1 "memory"
free -m 2>/dev/null || say "(free failed)"

head1 "health probe"
curl -sS -m 5 -o /tmp/llama-diag-health.txt -w 'health_http=%{http_code} time=%{time_total}\n' \
  "http://127.0.0.1:$PORT/health" 2>&1 || say "curl failed"
say "body: $(head -c 300 /tmp/llama-diag-health.txt 2>/dev/null)"
rm -f /tmp/llama-diag-health.txt

head1 "systemd unit"
UNIT_STATE=$(systemctl is-active llama 2>/dev/null | head -n 1)
UNIT_ENABLED=$(systemctl is-enabled llama 2>/dev/null | head -n 1)
say "llama=${UNIT_STATE:-absent} enabled=${UNIT_ENABLED:-absent}"

head1 "disk"
df -h / 2>/dev/null | tail -n 1

say
say "LLAMA_DIAG_DONE"
