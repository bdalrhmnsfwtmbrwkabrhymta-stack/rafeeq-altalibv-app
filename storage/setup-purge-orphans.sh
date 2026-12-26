#!/usr/bin/env bash
# setup-purge-orphans.sh - delete the five batches whose owning account is gone.
#
# Their Firestore document is missing (the accounts were deleted), so they are orphans:
# nobody can purge them from the app. This removes them completely on the laptop:
# the cohorts row, members, requests, events, bans, chat messages/attachments/reactions,
# reads, calls, notify state, and the files under data/batches/<id>/.
#
# It uses the documented admin route DELETE /admin/cohorts/<id> {"confirm":"delete"}
# with the admin token read from the local config.json. Only the five ids below are
# touched; anything else is refused before any request.
#
# Prints: PURGE_DONE | PURGE_PARTIAL ... | PURGE_FAIL <reason>
set -u

APP=/home/et/rafiq-server
CONFIG=$APP/config.json
BASE=http://127.0.0.1:8088
IDS="tpHoclHhmtrhZMTgeenZ 5cnZB20DtnwWJ9mdQ1KW Eqqa57I64VHG0H3Ictoe VQ9Od5sDq4t4ju3R7eES lleEYmKENDKH2w4euycL"

say() { echo "[$(date -u +%H:%M:%S)] $*"; }
# anything non-ASCII becomes '?' so the terminal stays readable
clean() { printf '%s' "${1:-}" | LC_ALL=C tr -c '[:print:]' '?'; }
fail() { say "PURGE_FAIL $*"; exit 0; }

say "== setup-purge-orphans: user=$(id -un) =="

[ -f "$CONFIG" ] || fail "no config at $CONFIG"
ADMIN=$(python3 - "$CONFIG" <<'PY'
import json, sys
try:
    data = json.load(open(sys.argv[1], encoding="utf-8"))
except Exception:
    print("")
    raise SystemExit(0)
print(str((data or {}).get("admin_token") or "").strip())
PY
)
[ -n "${ADMIN:-}" ] || fail "admin_token is empty in $CONFIG"

if ! curl -fsS -m 10 "$BASE/health" >/dev/null 2>&1; then
  fail "server not answering on $BASE"
fi
say "server answers on $BASE"

# what the admin listing sees before we touch anything
before=$(curl -sS -m 30 -H "X-Admin-Token: $ADMIN" "$BASE/admin/cohorts" 2>&1)
found=0
for id in $IDS; do
  case "$before" in *"\"$id\""*) found=$((found + 1)) ;; esac
done
say "before: $found of 5 still listed in /admin/cohorts"

for id in $IDS; do
  case "$id" in
    ""|*[!A-Za-z0-9_-]*) fail "refusing unexpected id: $id" ;;
  esac
  out=$(curl -sS -m 180 -X DELETE -H "X-Admin-Token: $ADMIN" -H 'Content-Type: application/json' \
        -d '{"confirm":"delete"}' "$BASE/admin/cohorts/$id" 2>&1)
  say "delete $id: $(clean "$out")"
  sleep 1
done

# read it back: none of the five may still be listed
after=$(curl -sS -m 30 -H "X-Admin-Token: $ADMIN" "$BASE/admin/cohorts" 2>&1)
left=0
for id in $IDS; do
  case "$after" in *"\"$id\""*) left=$((left + 1)); say "STILL LISTED: $id" ;; esac
done
say "after: $left of 5 still listed"

say "leftover folders (should be none):"
ls -d "$APP"/data/batches/tpHoclHhmtrhZMTgeenZ "$APP"/data/batches/5cnZB20DtnwWJ9mdQ1KW \
      "$APP"/data/batches/Eqqa57I64VHG0H3Ictoe "$APP"/data/batches/VQ9Od5sDq4t4ju3R7eES \
      "$APP"/data/batches/lleEYmKENDKH2w4euycL 2>/dev/null | sed 's/^/  /' || true

if [ "$left" -gt 0 ]; then
  say "PURGE_PARTIAL still_listed=$left"
  exit 0
fi
say "PURGE_DONE five cohorts deleted: rows, bans, chat and files"
