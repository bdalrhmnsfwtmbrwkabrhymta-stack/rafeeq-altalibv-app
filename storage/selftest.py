#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""اختبار شامل لسيرفر متعلم — بيتشغّل على اللابتوب نفسه.

    curl -fsSL <raw>/storage/selftest.py | python3

بيطبع سطر PASS/FAIL لكل بند وآخر سطر RESULT: n/10.
**مبيطبعش التوكن ولا أي سر** — بيقراه من ~/rafiq-server/token جوه السكربت.
"""

import glob
import hashlib
import json
import os
import random
import subprocess
import sys
import time
import urllib.error
import urllib.request

BASE = os.environ.get("RAFIQ_BASE", "http://127.0.0.1:8088").rstrip("/")
HOME = os.environ.get("RAFIQ_HOME_DIR") or os.path.expanduser("~")
SERVER_DIR = os.path.join(HOME, "rafiq-server")
TOKEN_FILE = os.path.join(SERVER_DIR, "token")
BACKUP_DIR = os.path.join(SERVER_DIR, "backups")
CONFIG_FILE = os.path.join(SERVER_DIR, "config.json")
ROOM = "_selftest"
SENDER = "selftest"
results = []


def token():
    try:
        with open(TOKEN_FILE, "r", encoding="utf-8") as handle:
            return handle.read().strip()
    except OSError:
        return ""


TOKEN = token()


def report(number, name, ok, note=""):
    results.append(bool(ok))
    print("%d) %s: %s%s" % (number, name, "PASS" if ok else "FAIL", ("  " + note) if note else ""))


def call(method, path, body=None, raw=None, headers=None, with_token=True):
    data = raw
    hdrs = dict(headers or {})
    if with_token and TOKEN:
        hdrs["X-Token"] = TOKEN
    if body is not None:
        data = json.dumps(body).encode("utf-8")
        hdrs["Content-Type"] = "application/json"
    request = urllib.request.Request(BASE + path, data=data, headers=hdrs, method=method)
    try:
        with urllib.request.urlopen(request, timeout=20) as response:
            return response.status, response.read()
    except urllib.error.HTTPError as error:
        return error.code, error.read()
    except Exception as error:  # noqa: BLE001
        return 0, str(error).encode("utf-8")


def jcall(method, path, body=None, **kwargs):
    status, payload = call(method, path, body=body, **kwargs)
    try:
        return status, json.loads(payload.decode("utf-8"))
    except Exception:  # noqa: BLE001
        return status, {}


def messages(room=ROOM, since_id=0):
    status, payload = jcall("GET", "/msgs?room=%s&since_id=%d&limit=100" % (room, since_id))
    return status, payload.get("messages") or [], payload


def main():
    stamp = int(time.time())
    client = "self-%d-%d" % (stamp, random.randint(1000, 9999))

    # 1) health
    status, payload = jcall("GET", "/health", with_token=False)
    report(1, "health", status == 200 and payload.get("ok") is True,
           "uptime=%ss" % payload.get("uptime") if status == 200 else "code=%s" % status)

    # 2) whoami
    status, payload = jcall("GET", "/whoami")
    report(2, "whoami", status == 200 and payload.get("ok") is True and payload.get("auth") == "shared",
           "auth=%s" % payload.get("auth") if status == 200 else
           ("code=%s" % status if TOKEN else "التوكن مش موجود في ~/rafiq-server/token"))

    # 3) رسالة نص + قراءتها
    body_text = "اختبار السيرفر %d" % stamp
    status, sent = jcall("POST", "/msg", {"room": ROOM, "sender": SENDER, "sender_name": "اختبار",
                                          "kind": "text", "body": body_text, "client_id": client})
    message_id = sent.get("id")
    status2, items, _ = messages()
    found = any(item.get("id") == message_id and item.get("body") == body_text for item in items)
    report(3, "msg+msgs", status == 200 and status2 == 200 and found, "id=%s" % message_id)

    # 4) رياكشن
    status, reacted = jcall("POST", "/react", {"message_id": message_id, "sender": SENDER, "emoji": "✅"})
    status2, items, _ = messages()
    target = [item for item in items if item.get("id") == message_id]
    reactions = target[0].get("reactions") if target else []
    report(4, "react", status == 200 and any(r.get("emoji") == "✅" for r in reactions or []),
           "reactions=%d" % len(reactions or []))

    # 5) رفع ملف + تنزيله
    blob = ("rafiq-selftest-%d" % stamp).encode() * 40
    path = "%s/file-%d.bin" % (ROOM, stamp)
    status, payload = call("PUT", "/f/" + path, raw=blob)
    try:
        uploaded = json.loads(payload.decode("utf-8"))
    except Exception:  # noqa: BLE001
        uploaded = {}
    digest_ok = uploaded.get("sha256") == hashlib.sha256(blob).hexdigest()
    status2, downloaded = call("GET", "/f/" + path)
    report(5, "upload+download", status == 200 and digest_ok and status2 == 200 and downloaded == blob,
           "sha256=%s" % ("ok" if digest_ok else "مختلف"))

    # 6) رسالة بمرفق
    status, attached = jcall("POST", "/msg", {
        "room": ROOM, "sender": SENDER, "sender_name": "اختبار", "body": "مع مرفق",
        "attachments": [{"kind": "file", "file_path": path, "size": len(blob),
                         "mime": "application/octet-stream"}],
        "client_id": client + "-att"})
    status2, items, _ = messages(since_id=message_id)
    attachment_ok = False
    for item in items:
        for attachment in item.get("attachments") or []:
            if attachment.get("file_url") == "/f/" + path:
                attachment_ok = True
    report(6, "msg+attachment", status == 200 and attachment_ok,
           "code=%s" % status if status != 200 else "")

    # 7) مقروء
    status, all_items, page = messages()
    last_id = page.get("last_id") or 0
    status2, read = jcall("POST", "/read", {"room": ROOM, "sender": SENDER, "last_id": last_id})
    status3, unread = jcall("GET", "/unread?room=%s&sender=%s" % (ROOM, SENDER))
    report(7, "read+unread", status2 == 200 and status3 == 200 and isinstance(unread.get("unread"), int),
           "unread=%s" % unread.get("unread"))

    # 8) حدود الرسالة
    status, _ = jcall("POST", "/msg", {"room": ROOM, "sender": SENDER, "body": "x" * 4000,
                                       "client_id": client + "-4000"})
    status2, _ = jcall("POST", "/msg", {"room": ROOM, "sender": SENDER, "body": "x" * 4001,
                                        "client_id": client + "-4001"})
    report(8, "limits 4000/4001", status == 200 and status2 == 400, "%s/%s" % (status, status2))

    # 9) مؤقت النسخ الاحتياطي + آخر نسخة
    try:
        timer = subprocess.run(["systemctl", "is-active", "mutaalim-storage-backup.timer"],
                               capture_output=True, text=True, timeout=10).stdout.strip()
    except Exception:  # noqa: BLE001
        timer = ""
    backups = sorted(glob.glob(os.path.join(BACKUP_DIR, "chat-*.db")))
    report(9, "backup timer", timer == "active" and bool(backups),
           "timer=%s backups=%d" % (timer or "?", len(backups)))

    # 10) معرّف مشروع Firebase موجود في الإعدادات (من غير طباعة القيمة)
    present = False
    try:
        with open(CONFIG_FILE, "r", encoding="utf-8") as handle:
            config = json.load(handle)
        present = bool(str(config.get("firebase_project_id") or "").strip())
    except Exception:  # noqa: BLE001
        present = False
    report(10, "config firebase_project_id", present, "موجود" if present else "مش موجود")

    # تنظيف الملف المرفوع
    call("DELETE", "/f/" + path)

    passed = sum(1 for item in results if item)
    print("RESULT: %d/%d" % (passed, len(results)))
    return 0 if passed == len(results) else 1


if __name__ == "__main__":
    sys.exit(main())
