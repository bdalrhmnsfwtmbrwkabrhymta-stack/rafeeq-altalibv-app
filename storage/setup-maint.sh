#!/bin/bash
# setup-maint v18: verify study tables, test POST /rooms with a session token, then delete the test room
set -u
python3 - <<'PY'
import base64, hashlib, hmac, json, os, sqlite3, time
base = os.path.expanduser("~/rafiq-server")
cfg = json.load(open(os.path.join(base, "config.json"), encoding="utf-8"))
port = int(cfg.get("port") or 8080)
db_path = os.path.join(base, "data", "chat.db")

print("===== tables =====")
conn = sqlite3.connect("file:%s?mode=ro" % db_path, uri=True)
names = [r[0] for r in conn.execute("SELECT name FROM sqlite_master WHERE type='table' ORDER BY name")]
for t in ("study_rooms", "study_room_members", "study_room_pages", "study_room_events",
          "room_members", "room_calls"):
    if t in names:
        print(" ", t, "-> OK | rows =", conn.execute("SELECT COUNT(*) FROM %s" % t).fetchone()[0])
    else:
        print(" ", t, "-> MISSING")
conn.close()

secret = str(cfg.get("session_secret") or "").strip()
if not secret:
    secret = open(os.path.join(base, "session.secret"), encoding="utf-8").read().strip()
uid = str(cfg.get("admin_uid") or "").strip()
exp = int(time.time()) + 600
payload = "|".join(["v1", uid, str(exp), ""])
sig = hmac.new(secret.encode("utf-8"), payload.encode("utf-8"), hashlib.sha256).hexdigest()
token = "s1." + base64.urlsafe_b64encode(payload.encode("utf-8")).decode("ascii").rstrip("=") + "." + sig
print("===== token =====")
print("uid:", uid, "| port:", port, "| token_len:", len(token))
open("/tmp/room-token.txt", "w").write(token)
PY
TOKEN=$(cat /tmp/room-token.txt)
PORT=$(python3 -c "import json,os;print(json.load(open(os.path.expanduser('~/rafiq-server/config.json')))['port'])")
echo "===== POST /rooms ====="
curl -s -m 20 -X POST -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{"title":"قعدة اختبار","name":"اختبار","character":"tester"}' "http://127.0.0.1:$PORT/rooms" -o /tmp/room-resp.json -w 'http=%{http_code}\n'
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
echo "MAINT18_DONE"
