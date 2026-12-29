#!/bin/bash
# setup-maint v22: wire admin_uids (admin powers + session epoch), then verify
set -u
BASE="$HOME/rafiq-server"
PORT=8088
code=$(curl -s -m 5 -o /dev/null -w '%{http_code}' "http://127.0.0.1:$PORT/health")
echo "MAINT22_START health_$PORT=$code"
if [ "$code" != "200" ]; then
  PORT=$( (ss -ltnp 2>/dev/null || netstat -ltnp 2>/dev/null) | grep -oE ':(80[0-9]{2}|9[0-9]{3}) ' | head -1 | tr -d ': ')
  echo "fallback_port=${PORT:-none}"
fi
[ -n "${PORT:-}" ] || { echo "MAINT22_FAIL no listening port"; exit 1; }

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
    print(("PASS " if ok else "FAIL ") + name + (" | " + detail[:120] if detail else ""))


def epoch_of(raw):
    return hashlib.sha256(("admin-epoch|" + str(raw).strip()).encode()).hexdigest()[:16]


def write_cfg(data):
    tmp = cfg_path + ".tmp"
    with open(tmp, "w", encoding="utf-8") as handle:
        json.dump(data, handle, ensure_ascii=False, indent=2)
    os.replace(tmp, cfg_path)
    time.sleep(1.4)


raw_hash = str(cfg.get("admin_secret_hash") or "").strip()
raw_phone = str(cfg.get("admin_phone") or "").strip()
keys_before = set(cfg.keys())
existing_uids = cfg.get("admin_uids") if isinstance(cfg.get("admin_uids"), list) else []
print("CFG uid=%s uids_before=%d keys=%d" % (uid[:8], len(existing_uids), len(keys_before)))

stamp = time.strftime("%Y%m%d-%H%M%S")
backup = "%s.maint-v22-backup-%s" % (cfg_path, stamp)
shutil.copy2(cfg_path, backup)
print("BACKUP %s" % os.path.basename(backup))

atok = token(uid, 900, epoch_of(raw_hash))
test_video_id = "maint-v22-%d" % int(time.time())
video_body = {"module": "maint-test", "title": "اختبار صلاحية", "video_id": test_video_id,
              "url": "https://example.invalid/maint-test"}

status, body = req("POST", "/videos", video_body, atok)
check("admin.before_is_403", status == 403, "http=%s %s" % (status, body[:70]))

# ---- add admin_uids (keep existing entries, no duplicates) ----
new_uids = sorted({*[str(x) for x in existing_uids if isinstance(x, str) and x], uid})
updated = dict(cfg)
updated["admin_uids"] = new_uids
write_cfg(updated)

try:
    disk = json.load(open(cfg_path, encoding="utf-8"))
    check("config.valid_json", isinstance(disk, dict), "")
    check("config.core_untouched",
          str(disk.get("admin_uid") or "").strip() == uid
          and str(disk.get("admin_secret_hash") or "").strip() == raw_hash
          and str(disk.get("admin_phone") or "").strip() == raw_phone, "")
    check("config.no_keys_lost", set(disk.keys()) >= keys_before, "")
    check("config.uid_wired", uid in (disk.get("admin_uids") or []), str(disk.get("admin_uids")))
except Exception as exc:  # noqa: BLE001
    check("config.reload", False, str(exc)[:100])

status2, body2 = req("POST", "/videos", video_body, atok)
check("admin.after_is_200", status2 == 200, "http=%s %s" % (status2, body2[:90]))
status3, body3 = req("GET", "/videos", None, atok)
check("videos.list_200", status3 == 200, "http=%s" % status3)

# ---- epoch test, now that admin_uids is wired (no forcing) ----
status4, _ = req("GET", "/whoami", None, atok)
check("epoch.valid_before", status4 == 200, "http=%s" % status4)

broken = dict(json.load(open(cfg_path, encoding="utf-8")))
broken["admin_secret_hash"] = hashlib.sha256(b"epoch-test-temporary").hexdigest()
write_cfg(broken)
status5, body5 = req("GET", "/whoami", None, atok)
check("epoch.rejected_after_hash_change", status5 == 401 and "انتهت" in body5,
      "http=%s %s" % (status5, body5[:90]))

restore = dict(json.load(open(cfg_path, encoding="utf-8")))
restore["admin_secret_hash"] = raw_hash
write_cfg(restore)
final_cfg = json.load(open(cfg_path, encoding="utf-8"))
check("config.hash_restored", str(final_cfg.get("admin_secret_hash") or "").strip() == raw_hash, "")
check("config.uids_kept", final_cfg.get("admin_uids") == new_uids, str(final_cfg.get("admin_uids")))
status6, _ = req("GET", "/whoami", None, atok)
check("epoch.valid_after_restore", status6 == 200, "http=%s" % status6)

status7, body7 = req("POST", "/admin/login", {"phone": raw_phone, "password": "wrong-password-xyz"})
check("login.wrong_password_401", status7 == 401, "http=%s %s" % (status7, body7[:60]))

# ---- cleanup test video ----
try:
    conn = sqlite3.connect(os.path.join(base, "data", "chat.db"))
    conn.execute("DELETE FROM videos WHERE video_id = ?", (test_video_id,))
    conn.commit()
    left = conn.execute("SELECT COUNT(*) FROM videos WHERE module = 'maint-test'").fetchone()[0]
    conn.close()
    check("cleanup.video_removed", left == 0, "rows=%s" % left)
except Exception as exc:  # noqa: BLE001
    check("cleanup.video_removed", False, str(exc)[:100])

print("MAINT22_SUMMARY pass=%d fail=%d" % (len([r for r in results if r]),
                                          len([r for r in results if not r])))
PY
echo "MAINT22_DONE"
