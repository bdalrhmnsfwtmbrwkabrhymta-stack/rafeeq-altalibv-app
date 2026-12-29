#!/bin/bash
# setup-maint v25: READ-ONLY diag copy of the running bot.py (not server.py).
# Copies ~/rafiq-server/bot.py into the public media tree under a name the
# /media/ route can actually serve, then prints the URL path + size + sha256.
# Does NOT restart anything, does NOT modify bot.py, does NOT delete anything.
#
# Name shape matters: handle_media_get serves only
#   /media/adhan/catalog.json
#   /media/adhan/<id>.mp3        (id must match ^[A-Za-z0-9][A-Za-z0-9_-]{0,63}$)
set -u

APP=$HOME/rafiq-server
SRC=$APP/bot.py
TS=$(date +%s)
HEX=$(head -c 6 /dev/urandom | od -An -tx1 | tr -d ' \n')
ID="srvb${TS}${HEX}"
REL="adhan/${ID}.mp3"
DEST=$APP/media/$REL

say() { echo "[$(date -u +%H:%M:%S)] $*"; }

say "== setup-maint v25 (bot.py diag copy only) =="

if [ ! -f "$SRC" ]; then
  say "DIAG_FAIL bot.py not found at $SRC"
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
