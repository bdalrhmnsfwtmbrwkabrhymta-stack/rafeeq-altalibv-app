#!/usr/bin/env bash
# setup-llama-diag.sh - one compact page that explains the state of the local model.
#
# Built for /admin/setup-status, which returns only the LAST 40 lines of the run log,
# so the most important part (cron.log) is printed LAST and everything before it is
# kept to a handful of single lines.
#
# Read-only. Nothing is started, stopped or written.
set -u

APP=/home/et/rafiq-server
LLM=$APP/llm
PORT=9931
LOG=$LLM/llm.log
CRONLOG=$LLM/cron.log
WRAP=$LLM/run-llama.sh

say() { echo "$*"; }
one() { echo "$*" | tr '\n' ' ' | cut -c1-160; }

say "llama-diag $(date -u +%Y-%m-%dT%H:%M:%SZ) host=$(hostname 2>/dev/null) user=$(id -un)"

# ---- cap, process, health, memory: one line each ----
CAP=$(sed -n 's/^CAP=\([0-9][0-9]*\).*/\1/p' "$WRAP" 2>/dev/null | head -n 1)
CAP=${CAP:-0}

PID=$(pgrep -f 'llama-server' 2>/dev/null | head -n 1)
AGE="?"
PEAK=""
RSS=""
if [ -n "${PID:-}" ]; then
  AGE=$(ps -o etimes= -p "$PID" 2>/dev/null | tr -d ' ')
  AGE=${AGE:-?}
  PEAK=$(awk '/VmPeak/{print $2}' "/proc/$PID/status" 2>/dev/null)
  RSS=$(awk '/VmRSS/{print $2}' "/proc/$PID/status" 2>/dev/null)
fi
PCT="?"
if [ -n "${PEAK:-}" ] && [ "${CAP:-0}" -gt 0 ]; then
  PCT=$(( PEAK * 100 / CAP ))
fi

CODE=$(curl -sS -m 5 -o /dev/null -w '%{http_code}' "http://127.0.0.1:$PORT/health" 2>/dev/null)
case "${CODE:-}" in ''|000) CODE=fail ;; esac
if [ -n "${PEAK:-}" ]; then
  VM="vmpeak=${PEAK}KB($(( PEAK / 1024 ))MB) pct=${PCT}%"
else
  VM="vmpeak=? pct=?"
fi
say "SUMMARY health=${CODE} pid=${PID:-none} age=${AGE}s ${VM} cap=${CAP}KB rss=${RSS:-?}KB"

CRON_STATE=$(systemctl is-active cron 2>/dev/null | head -n 1)
[ -n "${CRON_STATE:-}" ] || CRON_STATE=$(systemctl is-active crond 2>/dev/null | head -n 1)
UNIT_STATE=$(systemctl is-active llama 2>/dev/null | head -n 1)
say "state cron=${CRON_STATE:-unknown} run-llama_lines=$(crontab -l 2>/dev/null | grep -c 'run-llama\.sh') setup-model_lines=$(crontab -l 2>/dev/null | grep -c 'setup-model') unit=${UNIT_STATE:-absent} wrapper=$( [ -f "$WRAP" ] && echo yes || echo NO)"

LASTLOG=$(tail -n 1 "$LOG" 2>/dev/null | cut -c1-100)
say "llm.log size=$(stat -c %s "$LOG" 2>/dev/null || echo 0) mtime=$(stat -c '%y' "$LOG" 2>/dev/null | cut -c1-19) last=$(one "${LASTLOG:-none}")"

AVAIL=$(awk '/MemAvailable/{print int($2/1024)}' /proc/meminfo 2>/dev/null)
SWAP=$(awk '/SwapTotal/{t=$2} /SwapFree/{f=$2} END{print int((t-f)/1024)}' /proc/meminfo 2>/dev/null)
FREE=$(df -P / 2>/dev/null | awk 'NR==2{print int($4/1048576)}')
say "mem available=${AVAIL:-?}MB swap_used=${SWAP:-?}MB disk_free=${FREE:-?}G"

# ---- last few model log lines (the crash message lives here) ----
say "llm.log tail 6:"
tail -n 6 "$LOG" 2>/dev/null | cut -c1-140 || say "(no llm.log)"

# ---- the important part last: the cron wrapper heartbeat ----
say "cron.log tail 25:"
tail -n 25 "$CRONLOG" 2>/dev/null || say "(no cron.log)"
