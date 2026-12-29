#!/bin/bash
# setup-maint v24: READ-ONLY diag copy of the running server.py.
# Copies ~/rafiq-server/server.py into the public media tree under a name that the
# /media/ route can actually serve, then prints the URL path + size + sha256.
# Does NOT restart, does NOT modify server.py, does NOT delete anything.
#
# Why the name shape: handle_media_get serves only two shapes —
#   /media/adhan/catalog.json
#   /media/adhan/<id>.mp3        (id must match ^[A-Za-z0-9][A-Za-z0-9_-]{0,63}$)
# Anything else (including /media/_diag/...) returns 404 by design.
set -u

APP=$HOME/rafiq-server
SRC=$APP/server.py
TS=$(date +%s)
HEX=$(head -c 6 /dev/urandom | od -An -tx1 | tr -d ' \n')
ID="srv${TS}${HEX}"
REL="adhan/${ID}.mp3"
DEST=$APP/media/$REL

say() { echo "[$(date -u +%H:%M:%S)] $*"; }

say "== setup-maint v24 (diag copy only) =="

if [ ! -f "$SRC" ]; then
  say "DIAG_FAIL server.py not found at $SRC"
  exit 1
fi

mkdir -p "$APP/media/adhan" || { say "DIAG_FAIL mkdir"; exit 1; }
cp "$SRC" "$DEST" || { say "DIAG_FAIL copy"; exit 1; }
chmod 644 "$DEST" 2>/dev/null || true

SIZE=$(stat -c %s "$DEST" 2>/dev/null || echo 0)
SUM=$(sha256sum "$DEST" 2>/dev/null | cut -d' ' -f1)

say "DIAG_OK $REL"
say "size=$SIZE"
say "sha256=$SUM"
say "url=/media/$REL"
say "local=$DEST"
exit 0
