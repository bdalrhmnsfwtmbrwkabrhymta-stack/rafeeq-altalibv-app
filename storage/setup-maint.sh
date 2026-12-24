#!/bin/bash
# setup-maint v19: POST /rooms with a session token, then delete the test room
set -u
PID=$(pgrep -f "rafiq-server/server.py" | head -1)
echo "server pid: $PID"
PORT=$( (ss -ltnp 2>/dev/null || netstat -ltnp 2>/dev/null) | grep "pid=$PID," | grep -oE ':[0-9]+ ' | head -1 | tr -d ': ')
[ -n "$PORT" ] || PORT=$( (ss -ltn 2>/dev/null) | grep -E ':(8080|8000|5000|3000|9000) ' | head -1 | grep -oE ':[0-9]+' | tr -d ':')
echo "port: ${PORT:-unknown}"
python3 - <<'PY'
import base64, hashlib, hmac, json, os, time
base = os.path.expanduser("~/rafiq-server")
cfg = json.load(open(os.path.join(base, "config.json"), encoding="utf-8"))
secret = str(cfg.get("session_secret") or "").strip()
if not secret:
    secret = open(os.path.join(base, "session.secret"), encoding="utf-8").read().strip()
uid = str(cfg.get("admin_uid") or "").strip()
exp = int(time.time()) + 600
payload = "|".join(["v1", uid, str(exp), ""])
sig = hmac.new(secret.encode("utf-8"), payload.encode("utf-8"), hashlib.sha256).hexdigest()
open("/tmp/room-token.txt", "w").write(
    "s1." + base64.urlsafe_b64encode(payload.encode("utf-8")).decode("ascii").rstrip("=") + "." + sig)
print("token written for uid", uid)
PY
TOKEN=$(cat /tmp/room-token.txt)
echo "===== POST /rooms ====="
curl -s -m 20 -X POST -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{"title":"قعدة اختبار","name":"اختبار","character":"tester"}' "http://127.0.0.1:${PORT}/rooms" -o /tmp/room-resp.json -w 'http=%{http_code}\n'
head -c 300 /tmp/room-resp.json; echo
echo "===== cleanup ====="
python3 - <<'PY'
import json, os, sqlite3
base = os.path.expanduser("~/rafiq-server")
db_path = os.path.join(base, "data", "chat.db")
try:
    resp = json.load(open("/tmp/room-resp.json"))
except Exception as error:
    print("no json:", error); raise SystemExit
code = str(resp.get("code") or resp.get("room", {}).get("code") or "")
print("created code:", code or "(none)")
if not code:
    raise SystemExit
conn = sqlite3.connect(db_path)
row = conn.execute("SELECT id FROM study_rooms WHERE code = ?", (code,)).fetchone()
if not row:
    print("room row not found"); raise SystemExit
room_id = row[0]
for table in ("study_room_members", "study_room_pages", "study_room_events"):
    conn.execute("DELETE FROM %s WHERE room_id = ?" % table, (room_id,))
conn.execute("DELETE FROM study_rooms WHERE id = ?", (room_id,))
conn.commit()
print("deleted room_id", room_id)
for t in ("study_rooms", "study_room_members", "study_room_pages", "study_room_events"):
    print(" ", t, "rows now =", conn.execute("SELECT COUNT(*) FROM %s" % t).fetchone()[0])
conn.close()
PY
rm -f /tmp/room-token.txt
echo "MAINT19_DONE"
