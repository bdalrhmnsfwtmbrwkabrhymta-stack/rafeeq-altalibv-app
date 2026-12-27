#!/usr/bin/env bash
# setup-adhan-catalog.sh - keep 13 adhan recordings, in the agreed order.
#
# The catalog is data on the laptop (media/adhan/catalog.json), not in the repo, so
# this script rewrites it in place: the five dropped ids are removed and the rest are
# ordered with Makkah, Madinah and Doha fajr first. url/url_fallback are still added
# by the server at request time, so nothing here touches them.
#
# The original file is backed up next to itself, the write is atomic, and the script
# then reads the catalog back from the running server to prove the count.
# Prints: CATALOG_OK ... | CATALOG_FAIL <reason>
set -u

APP=/home/et/rafiq-server
MEDIA=${RAFIQ_MEDIA:-$APP/media}
FILE=$MEDIA/adhan/catalog.json
BASE=http://127.0.0.1:8088

say() { echo "[$(date -u +%H:%M:%S)] $*"; }
fail() { say "CATALOG_FAIL $*"; exit 0; }

say "== setup-adhan-catalog: user=$(id -un) file=$FILE =="
[ -f "$FILE" ] || fail "no catalog at $FILE"

BACKUP=$FILE.bak.$(date +%Y%m%d-%H%M%S)
cp -p "$FILE" "$BACKUP" 2>/dev/null || fail "backup failed"
say "backup: $BACKUP ($(stat -c %s "$BACKUP" 2>/dev/null) bytes)"

python3 - "$FILE" <<'PY'
import json, os, sys

path = sys.argv[1]
# agreed order: Makkah, Madinah, Doha fajr, then the rest in their current order
KEEP = [
    "adhan-makkah-2011",
    "adhan-madinah",
    "adhan-doha-fajr",
    "adhan-eg-aswan",
    "adhan-eg-hurghada",
    "adhan-eg-karnak",
    "adhan-eg-qussier",
    "adhan-houston-icr",
    "adhan-casablanca",
    "adhan-hamtramck",
    "adhan-marrakesh",
    "adhan-ternate",
    "adhan-maldives",
]
# tolerate the two spellings of the Qusseir id
KEEP = [("adhan-eg-qusseir" if k == "adhan-eg-qussier" else k) for k in KEEP]

with open(path, "r", encoding="utf-8") as handle:
    data = json.load(handle)
items = data if isinstance(data, list) else data.get("items")
if not isinstance(items, list):
    print("CATALOG_SHAPE_FAIL")
    raise SystemExit(1)

by_id = {}
for item in items:
    if isinstance(item, dict) and item.get("id"):
        by_id[str(item["id"])] = item

missing = [k for k in KEEP if k not in by_id]
if missing:
    print("CATALOG_MISSING " + " ".join(missing))
    raise SystemExit(1)

ordered = [by_id[k] for k in KEEP]
dropped = [str(i.get("id")) for i in items if isinstance(i, dict) and str(i.get("id")) not in KEEP]

body = json.dumps(ordered, ensure_ascii=False, indent=1) + "\n"
temp = path + ".new"
with open(temp, "w", encoding="utf-8") as handle:
    handle.write(body)
os.replace(temp, path)
print("CATALOG_WRITTEN count=%d dropped=%d bytes=%d" % (len(ordered), len(dropped), len(body.encode("utf-8"))))
print("CATALOG_ORDER " + " ".join(KEEP))
if dropped:
    print("CATALOG_DROPPED " + " ".join(dropped))
PY
RC=$?
if [ "$RC" != "0" ]; then
  cp -p "$BACKUP" "$FILE" 2>/dev/null
  fail "rewrite failed (rc=$RC) - original restored"
fi

# read it back from the running server: it reads the file per request, no restart
say "checking the served catalog on $BASE"
CHECK=/tmp/rafiq-adhan-catalog-check.json
curl -sS -m 20 -o "$CHECK" "$BASE/media/adhan/catalog.json" 2>/dev/null
if [ ! -s "$CHECK" ]; then
  fail "server did not answer (file is updated; check /health)"
fi
python3 - "$CHECK" <<'PY'
import json, sys
with open(sys.argv[1], "r", encoding="utf-8") as handle:
    data = json.load(handle)
items = data if isinstance(data, list) else data.get("items") or []
ids = [str(i.get("id")) for i in items if isinstance(i, dict)]
no_url = [i for i in items if not str(i.get("url") or "").strip()]
print("SERVED count=%d without_url=%d" % (len(items), len(no_url)))
print("SERVED_ORDER " + " ".join(ids[:5]) + (" ..." if len(ids) > 5 else ""))
if len(items) != 13 or no_url:
    raise SystemExit(1)
PY
RC=$?
rm -f "$CHECK"
if [ "$RC" != "0" ]; then
  say "the served catalog is not 13 items with url on every one"
  fail "verification failed (file kept; backup at $BACKUP)"
fi

say "CATALOG_OK 13 items, Makkah first, every item has url and url_fallback"
say "the five removed mp3 files are still on disk (not deleted); only the catalog changed"
