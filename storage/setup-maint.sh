#!/bin/bash
# setup-maint v21: rooms subject/seats + admin session epoch test
set -u
BASE="$HOME/rafiq-server"
PORT=8088
code=$(curl -s -m 5 -o /dev/null -w '%{http_code}' "http://127.0.0.1:$PORT/health")
echo "MAINT21_START health_$PORT=$code"
if [ "$code" != "200" ]; then
  PORT=$( (ss -ltnp 2>/dev/null || netstat -ltnp 2>/dev/null) | grep -oE ':(80[0-9]{2}|9[0-9]{3}) ' | head -1 | tr -d ': ')
  echo "fallback_port=${PORT:-none}"
fi
[ -n "${PORT:-}" ] || { echo "MAINT21_FAIL no listening port"; exit 1; }

python3 - "$BASE" "$PORT" <<'PY'
import base64, hashlib, hmac, json, os, shutil, sqlite3, sys, time
import urllib.request, urllib.error

base, port = sys.argv[1], sys.argv[2]
cfg_path = os.path.join(base, "config.json")
cfg = json.load(open(cfg_path, encoding="utf-8"))
secret = str(cfg.get("session_secret") or "").strip()
if not secret:
    secret = open(os.path.join(base, "session.secret"), encoding="utf-8").read().strip()
uid = str(cfg.get("admin_uid") or "").strip()
base_url = "http://127.0.0.1:%s" % port
results = []


def b64(raw):
    return base64.urlsafe_b64encode(raw).decode("ascii").rstrip("=")


def token(who, ttl=900, epoch=""):
    exp = int(time.time()) + ttl
    fields = ["v1", who, str(exp), ""]
    if epoch:
        fields.append(epoch)
    payload = "|".join(fields)
    sig = hmac.new(secret.encode(), payload.encode(), hashlib.sha256).hexdigest()
    return "s1." + b64(payload.encode()) + "." + sig


def req(method, path, body=None, tok=None):
    data = json.dumps(body).encode() if body is not None else None
    request = urllib.request.Request(base_url + path, data=data, method=method)
    if data:
        request.add_header("Content-Type", "application/json")
    if tok:
        request.add_header("Authorization", "Bearer " + tok)
    try:
        with urllib.request.urlopen(request, timeout=30) as resp:
            return resp.status, resp.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as exc:
        return exc.code, exc.read().decode("utf-8", "replace")
    except Exception as exc:  # noqa: BLE001
        return 0, str(exc)


def check(name, ok, detail=""):
    results.append(ok)
    print(("PASS " if ok else "FAIL ") + name + (" | " + detail[:130] if detail else ""))


def epoch_of(raw):
    return hashlib.sha256(("admin-epoch|" + str(raw).strip()).encode()).hexdigest()[:16]


def write_cfg(data):
    tmp = cfg_path + ".tmp"
    with open(tmp, "w", encoding="utf-8") as handle:
        json.dump(data, handle, ensure_ascii=False, indent=2)
    os.replace(tmp, cfg_path)
    time.sleep(1.3)


# ---------- 1) rooms: subject + seats ----------
utok = token(uid)
status, body = req("POST", "/rooms", {"title": "غرفة اختبار", "subject": "رياضيات",
                                     "name": "اختبار", "character": "tester", "seats": 4}, utok)
room = {}
try:
    room = json.loads(body).get("room", {})
except Exception:  # noqa: BLE001
    pass
check("rooms.create", status == 200, "http=%s code=%s" % (status, room.get("code")))
check("rooms.subject", room.get("subject") == "رياضيات", repr(room.get("subject")))
check("rooms.seats", room.get("seats") == 4, repr(room.get("seats")))
room_code = str(room.get("code") or "")

status2, body2 = req("POST", "/rooms", {"title": "سيء", "name": "اختبار", "seats": 9}, utok)
check("rooms.seats_rejected", status2 == 400, "http=%s %s" % (status2, body2[:80]))

try:
    conn = sqlite3.connect(os.path.join(base, "data", "chat.db"))
    if room_code:
        row = conn.execute("SELECT id FROM study_rooms WHERE code = ?", (room_code,)).fetchone()
        if row:
            rid = row[0]
            for table in ("study_room_members", "study_room_pages", "study_room_events"):
                conn.execute("DELETE FROM %s WHERE room_id = ?" % table, (rid,))
            conn.execute("DELETE FROM study_rooms WHERE id = ?", (rid,))
            conn.commit()
    left = {t: conn.execute("SELECT COUNT(*) FROM %s" % t).fetchone()[0]
            for t in ("study_rooms", "study_room_members", "study_room_pages", "study_room_events")}
    conn.close()
    check("rooms.cleanup", all(v == 0 for v in left.values()), str(left))
except Exception as exc:  # noqa: BLE001
    check("rooms.cleanup", False, str(exc)[:110])

# ---------- 2) admin session epoch ----------
raw_hash = str(cfg.get("admin_secret_hash") or "").strip()
admin_uids = cfg.get("admin_uids") or []
wired = uid in admin_uids if isinstance(admin_uids, list) else False
print("CFG admin_uid_set=%s admin_uids_n=%s wired=%s" %
      (bool(uid), len(admin_uids) if isinstance(admin_uids, list) else "?", wired))

atok = token(uid, 900, epoch_of(raw_hash))
status3, body3 = req("GET", "/whoami", None, atok)
check("epoch.session_valid_before", status3 == 200, "http=%s" % status3)

backup = cfg_path + ".epoch-backup"
shutil.copy2(cfg_path, backup)
try:
    # force admin_uids to include the admin uid so the epoch check applies
    forced = dict(cfg)
    forced["admin_uids"] = sorted({*(admin_uids if isinstance(admin_uids, list) else []), uid})
    write_cfg(forced)
    status4, _ = req("GET", "/whoami", None, atok)
    check("epoch.valid_with_admin_uids", status4 == 200, "http=%s" % status4)

    broken = dict(forced)
    broken["admin_secret_hash"] = hashlib.sha256(b"epoch-test-temporary").hexdigest()
    write_cfg(broken)
    status5, body5 = req("GET", "/whoami", None, atok)
    check("epoch.rejected_after_hash_change", status5 == 401 and "انتهت" in body5,
          "http=%s %s" % (status5, body5[:90]))

    write_cfg(forced)
    status6, _ = req("GET", "/whoami", None, atok)
    check("epoch.valid_after_hash_restore", status6 == 200, "http=%s" % status6)
finally:
    shutil.copy2(backup, cfg_path)
    os.remove(backup)
    time.sleep(1.3)

restored = json.load(open(cfg_path, encoding="utf-8"))
same = (str(restored.get("admin_secret_hash") or "").strip() == raw_hash
        and (restored.get("admin_uids") or []) == admin_uids)
check("epoch.config_restored", same, "")
status7, _ = req("GET", "/whoami", None, atok)
check("epoch.session_valid_after_restore", status7 == 200, "http=%s" % status7)

status8, body8 = req("POST", "/admin/login", {"phone": str(cfg.get("admin_phone") or ""),
                                              "password": "wrong-password-xyz"})
check("login.wrong_password_401", status8 == 401, "http=%s %s" % (status8, body8[:70]))

print("MAINT21_SUMMARY pass=%d fail=%d" % (len([r for r in results if r]),
                                          len([r for r in results if not r])))
PY
echo "MAINT21_DONE"
