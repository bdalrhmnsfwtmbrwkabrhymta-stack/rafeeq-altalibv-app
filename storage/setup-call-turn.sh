#!/usr/bin/env bash
# setup-call-turn.sh - give /call/ice a working TURN server.
#
# WebRTC needs a relay on a reachable port; Funnel only carries HTTPS, so the relay has
# to be a public TURN provider. Three modes, all read from files next to the server so
# nothing secret is ever typed on a command line:
#
#   turn-api.txt        two lines: credentials URL, then the API key
#                       (or one line: a full URL that already contains apiKey=)
#   turn-credentials.txt one line: username:password  (static credentials)
#   turn-url.txt        optional: the TURN urls, comma separated
#
# No file -> it still writes the TURN urls and says that credentials are missing.
# Secrets are never printed; the script only prints the public part and the live
# /call/ice answer, which is what the app receives.
# Prints: TURN_OK ... | TURN_PARTIAL ... | TURN_FAIL <reason>
set -u

APP=/home/et/rafiq-server
CONFIG=$APP/config.json
TOKENFILE=$APP/token
BASE=http://127.0.0.1:8088
DEFAULT_URLS="turns:global.relay.metered.ca:443?transport=tcp,turn:global.relay.metered.ca:443?transport=tcp,turn:global.relay.metered.ca:443"

say() { echo "[$(date -u +%H:%M:%S)] $*"; }
fail() { say "TURN_FAIL $*"; exit 0; }

say "== setup-call-turn: user=$(id -un) =="
[ -f "$CONFIG" ] || fail "no config at $CONFIG"

URLS=$DEFAULT_URLS
if [ -s "$APP/turn-url.txt" ]; then
  URLS=$(tr -d '\n\r' < "$APP/turn-url.txt")
  say "turn urls from turn-url.txt"
fi

API_FILE=$APP/turn-api.txt
CRED_FILE=$APP/turn-credentials.txt

python3 - "$CONFIG" "$URLS" "$API_FILE" "$CRED_FILE" <<'PY'
import json, os, sys

config_path, urls, api_path, cred_path = sys.argv[1:5]
with open(config_path, "r", encoding="utf-8") as handle:
    config = json.load(handle)
if not isinstance(config, dict):
    config = {}

config["turn_url"] = urls
mode = "urls-only"

if os.path.isfile(api_path):
    lines = [line.strip() for line in open(api_path, encoding="utf-8").read().splitlines() if line.strip()]
    if len(lines) >= 2:
        config["turn_api_url"] = lines[0]
        config["turn_api_key"] = lines[1]
        mode = "api"
    elif len(lines) == 1 and "apikey=" in lines[0].lower():
        config["turn_api_url"] = lines[0]
        config["turn_api_key"] = ""
        mode = "api-url"
elif os.path.isfile(cred_path):
    line = open(cred_path, encoding="utf-8").read().strip()
    if ":" in line:
        user, _, password = line.partition(":")
        config["turn_username"] = user.strip()
        config["turn_credential"] = password.strip()
        mode = "static"

temp = config_path + ".new"
with open(temp, "w", encoding="utf-8") as handle:
    json.dump(config, handle, ensure_ascii=False, indent=1)
os.replace(temp, config_path)
os.chmod(config_path, 0o600)
print("TURN_MODE %s" % mode)
print("TURN_URLS %s" % urls)
print("TURN_API_SET %s" % ("yes" if config.get("turn_api_url") else "no"))
print("TURN_STATIC_SET %s" % ("yes" if config.get("turn_username") else "no"))
PY
RC=$?
[ "$RC" = "0" ] || fail "config write failed (rc=$RC)"

# the server re-reads config.json per request, so no restart is needed
[ -f "$TOKENFILE" ] || fail "no token file at $TOKENFILE"
TOKEN=$(tr -d '\n\r \t' < "$TOKENFILE" 2>/dev/null)
[ -n "${TOKEN:-}" ] || fail "token file is empty"

OUT=$(curl -sS -m 25 "$BASE/call/ice?token=$TOKEN" 2>&1)
if [ -z "${OUT:-}" ]; then
  fail "server did not answer on $BASE/call/ice"
fi
say "live /call/ice:"
printf '%s\n' "$OUT" | python3 -c "
import json, sys
data = json.load(sys.stdin)
servers = data.get('ice_servers') or []
print(json.dumps(data, ensure_ascii=False, indent=1))
turn = [s for s in servers if any(str(u).startswith('turn') for u in s.get('urls') or [])]
print('TURN_ENTRIES %d' % len(turn))
"
printf '%s' "$OUT" | grep -q '"turn' || {
  say "TURN_PARTIAL no TURN entry in the answer - calls stay STUN-only (credentials missing)"
  say "put turn-api.txt (url + key) or turn-credentials.txt (user:pass) and run this again"
  exit 0
}
say "TURN_OK the answer now carries TURN - the app picks it up from /call/ice unchanged"
