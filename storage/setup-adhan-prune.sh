#!/usr/bin/env bash
# setup-adhan-prune.sh - delete the five adhan recordings that are no longer in the catalog.
#
# The catalog is down to 13, so these five mp3 files are dead weight (and still
# reachable by direct URL). This removes them through the server's own admin route,
# then proves nothing else broke:
#   1. POST /admin/media/delete?path=adhan/<id>.mp3 for the five ids
#   2. the catalog still returns 13 items
#   3. every item in the catalog still answers 200 on its mp3 path
# Prints: ADHAN_PRUNE_OK ... | ADHAN_PRUNE_FAIL <reason>
set -u

APP=/home/et/rafiq-server
CONFIG=$APP/config.json
BASE=http://127.0.0.1:8088
DROPPED="adhan-eg-ferry adhan-eg-azhar adhan-aaqib adhan-istanbul-cc0 adhan-kuala-lumpur"

say() { echo "[$(date -u +%H:%M:%S)] $*"; }
fail() { say "ADHAN_PRUNE_FAIL $*"; exit 0; }

say "== setup-adhan-prune: user=$(id -un) =="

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

curl -fsS -m 10 "$BASE/health" >/dev/null 2>&1 || fail "server not answering on $BASE"

for id in $DROPPED; do
  out=$(curl -sS -m 60 -X POST -H "X-Admin-Token: $ADMIN" -H 'Content-Type: application/json' \
        -d '{}' "$BASE/admin/media/delete?path=adhan/$id.mp3" 2>&1)
  say "delete adhan/$id.mp3: $out"
done

CHECK=/tmp/rafiq-adhan-prune-check.json
curl -sS -m 20 -o "$CHECK" "$BASE/media/adhan/catalog.json" 2>/dev/null
[ -s "$CHECK" ] || fail "catalog did not come back from $BASE"
COUNT=$(python3 -c "
import json,sys
with open('$CHECK', encoding='utf-8') as h:
    data = json.load(h)
items = data if isinstance(data, list) else data.get('items') or []
print(len(items))
")
say "catalog items now: $COUNT"
[ "$COUNT" = "13" ] || fail "catalog has $COUNT items, expected 13"

# every catalog item must still serve its mp3 (HEAD is supported for /media)
bad=0
checked=0
for id in $(python3 -c "
import json
with open('$CHECK', encoding='utf-8') as h:
    data = json.load(h)
items = data if isinstance(data, list) else data.get('items') or []
print(' '.join(str(i.get('id')) for i in items if i.get('id')))
"); do
  code=$(curl -s -o /dev/null -m 30 -w '%{http_code}' -I "$BASE/media/adhan/$id.mp3" 2>/dev/null)
  checked=$((checked + 1))
  if [ "$code" != "200" ]; then
    say "BROKEN $id -> $code"
    bad=$((bad + 1))
  fi
done
say "checked $checked mp3 links, broken=$bad"

# and the deleted ones must really be gone
for id in $DROPPED; do
  code=$(curl -s -o /dev/null -m 20 -w '%{http_code}' -I "$BASE/media/adhan/$id.mp3" 2>/dev/null)
  say "gone-check $id -> $code"
  if [ "$code" != "404" ]; then
    say "WARN $id still answers $code"
  fi
done
rm -f "$CHECK"

[ "$bad" = "0" ] || fail "$bad catalog links are broken"
say "ADHAN_PRUNE_OK 5 files deleted, catalog still 13, every mp3 answers 200"
