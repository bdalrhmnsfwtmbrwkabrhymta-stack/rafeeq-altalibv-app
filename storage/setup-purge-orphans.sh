#!/usr/bin/env bash
# setup-purge-orphans.sh - delete the five batches whose owning account is gone.
#
# Their Firestore document is missing (the accounts were deleted), so /batch/<id>/purge
# used to refuse them with a misleading message. The route now falls back to the local
# cohort record, and the shared token has no uid so it skips the ownership check
# entirely. This script calls the local endpoint: a dry run per batch first (what will
# be removed), then the real purge, then it prints each result.
#
# Only these five ids are touched. Anything else is refused before any request.
# Prints: PURGE_DONE | PURGE_FAIL <reason>
set -u

APP=/home/et/rafiq-server
TOKENFILE=$APP/token
BASE=http://127.0.0.1:8088
IDS="tpHoclHhmtrhZMTgeenZ 5cnZB20DtnwWJ9mdQ1KW Eqqa57I64VHG0H3Ictoe VQ9Od5sDq4t4ju3R7eES lleEYmKENDKH2w4euycL"

say() { echo "[$(date -u +%H:%M:%S)] $*"; }
# anything non-ASCII becomes '?' so the terminal stays readable
clean() { printf '%s' "${1:-}" | LC_ALL=C tr -c '[:print:]' '?'; }
fail() { say "PURGE_FAIL $*"; exit 0; }

say "== setup-purge-orphans: user=$(id -un) =="

[ -f "$TOKENFILE" ] || fail "no token file at $TOKENFILE"
TOKEN=$(tr -d '\n\r \t' < "$TOKENFILE" 2>/dev/null)
[ -n "${TOKEN:-}" ] || fail "token file is empty"

if ! curl -fsS -m 10 "$BASE/health" >/dev/null 2>&1; then
  fail "server not answering on $BASE"
fi
say "server answers on $BASE"

for id in $IDS; do
  case "$id" in
    ""|*[!A-Za-z0-9_-]*) fail "refusing unexpected id: $id" ;;
  esac
  dry=$(curl -sS -m 40 -X POST -H "X-Token: $TOKEN" -H 'Content-Type: application/json' \
        -d '{"confirm":"delete","dry_run":true}' "$BASE/batch/$id/purge" 2>&1)
  say "dry-run $id: $(clean "$dry")"
done

say "-- purging for real --"
ok=0
bad=0
for id in $IDS; do
  out=$(curl -sS -m 180 -X POST -H "X-Token: $TOKEN" -H 'Content-Type: application/json' \
        -d '{"confirm":"delete"}' "$BASE/batch/$id/purge" 2>&1)
  say "purge $id: $(clean "$out")"
  case "$out" in
    *'"removed": true'*|*'"removed":true'*) ok=$((ok + 1)) ;;
    *) bad=$((bad + 1)) ;;
  esac
  sleep 2
done

say "results: removed=$ok not_removed=$bad of 5"
say "leftover folders (should be none):"
ls -d "$APP"/batches/tpHoclHhmtrhZMTgeenZ "$APP"/batches/5cnZB20DtnwWJ9mdQ1KW \
      "$APP"/batches/Eqqa57I64VHG0H3Ictoe "$APP"/batches/VQ9Od5sDq4t4ju3R7eES \
      "$APP"/batches/lleEYmKENDKH2w4euycL 2>/dev/null | sed 's/^/  /' || true

if [ "$bad" -gt 0 ]; then
  say "PURGE_PARTIAL removed=$ok failed=$bad"
  exit 0
fi
say "PURGE_DONE removed=5"
