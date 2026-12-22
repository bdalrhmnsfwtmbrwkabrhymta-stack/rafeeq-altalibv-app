#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""اختبار الربط بتليجرام + جدول المذاكرة."""
import json
import os
import shutil
import signal
import sqlite3
import subprocess
import sys
import time
import urllib.error
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = "/tmp/rafiq-link"
PORT = 8087
BASE = "http://127.0.0.1:%d" % PORT
TOKEN = "linktoken"
results = []


def check(name, ok, detail=""):
    results.append((name, ok, detail))
    print(("PASS " if ok else "FAIL ") + name + (("  |  " + str(detail)) if detail else ""))


def call(method, path, body=None, token=TOKEN, internal=None):
    data = json.dumps(body).encode() if body is not None else None
    headers = {}
    if token:
        headers["X-Token"] = token
    if internal:
        headers["X-Internal"] = internal
    if data:
        headers["Content-Type"] = "application/json"
    request = urllib.request.Request(BASE + path, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(request, timeout=15) as response:
            return response.status, json.loads(response.read().decode())
    except urllib.error.HTTPError as error:
        try:
            return error.code, json.loads(error.read().decode())
        except Exception:  # noqa: BLE001
            return error.code, {}
    except Exception as error:  # noqa: BLE001
        return 0, {"error": str(error)}


def main():
    shutil.rmtree(ROOT, ignore_errors=True)
    os.makedirs(os.path.join(ROOT, "data"))
    with open(os.path.join(ROOT, "token"), "w") as handle:
        handle.write(TOKEN + "\n")
    with open(os.path.join(ROOT, "config.json"), "w", encoding="utf-8") as handle:
        json.dump({"auth_mode": "shared", "bot_username": "motaaalim_helper_bot"}, handle)

    env = dict(os.environ, RAFIQ_HOME=ROOT, PORT=str(PORT), PYTHONUNBUFFERED="1")
    proc = subprocess.Popen([sys.executable, os.path.join(HERE, "server.py")], env=env,
                            stdout=open(os.path.join(ROOT, "out.log"), "wb"),
                            stderr=subprocess.STDOUT)
    try:
        for _ in range(120):
            try:
                with urllib.request.urlopen(BASE + "/health", timeout=2):
                    break
            except Exception:  # noqa: BLE001
                time.sleep(0.1)

        secret_path = os.path.join(ROOT, "internal.secret")
        check("0) السر الداخلي اتولّد بصلاحية ٦٠٠",
              os.path.isfile(secret_path) and (os.stat(secret_path).st_mode & 0o777) == 0o600,
              oct(os.stat(secret_path).st_mode & 0o777) if os.path.isfile(secret_path) else "مش موجود")
        with open(secret_path, encoding="utf-8") as handle:
            secret = handle.read().strip()

        # ١-٢) توليد الكود
        status, payload = call("POST", "/link/code", {"sender": "u1"}, token=None)
        check("1) /link/code من غير توثيق = 401", status == 401, payload.get("error"))
        status, payload = call("POST", "/link/code", {"sender": "u1"})
        code1 = payload.get("code") or ""
        check("2) توليد كود ربط", status == 200 and len(code1) == 8
              and payload.get("deep_link", "").endswith("?start=" + code1)
              and "motaaalim_helper_bot" in payload.get("deep_link", "")
              and payload.get("expires_in") == 600, payload)

        # ٣-٦) استخدام الكود
        status, payload = call("POST", "/link/claim", {"code": code1, "chat_id": 111})
        check("3) /link/claim من غير السر الداخلي = 401", status == 401, payload.get("error"))
        status, payload = call("POST", "/link/claim", {"code": code1, "chat_id": 111}, token=None, internal="wrong")
        check("4) السر الغلط = 401", status == 401, payload.get("error"))
        status, payload = call("POST", "/link/claim",
                               {"code": code1, "chat_id": 111, "phone": "+201000000000"}, token=None, internal=secret)
        check("5) الربط نجح", status == 200 and payload.get("uid") == "u1", payload)
        status, payload = call("POST", "/link/claim", {"code": code1, "chat_id": 222}, token=None, internal=secret)
        check("6) نفس الكود تاني مرفوض", status == 409, payload.get("error"))

        # ٧) البحث بالـchat_id
        status, payload = call("GET", "/link/lookup?chat_id=111", token=None, internal=secret)
        check("7) /link/lookup بيرجّع uid", status == 200 and payload.get("uid") == "u1"
              and payload.get("phone") == "+201000000000", payload)
        status, payload = call("GET", "/link/lookup?chat_id=999", token=None, internal=secret)
        check("8) chat مش مربوط → uid null", status == 200 and payload.get("uid") is None, payload)

        # ٩) كود مش موجود + كود منتهي
        status, payload = call("POST", "/link/claim", {"code": "ZZZZZZZZ", "chat_id": 333}, token=None, internal=secret)
        check("9) كود مش موجود = 404", status == 404, payload.get("error"))
        conn = sqlite3.connect(os.path.join(ROOT, "data", "chat.db"))
        conn.execute("INSERT INTO link_codes (code, uid, created_at, expires_at, used, attempts)"
                     " VALUES ('EXPIRED1', 'u9', ?, ?, 0, 0)", (int(time.time()) - 700, int(time.time()) - 100))
        conn.commit()
        conn.close()
        status, payload = call("POST", "/link/claim", {"code": "EXPIRED1", "chat_id": 333}, token=None, internal=secret)
        check("10) كود منتهي = 400", status == 400, payload.get("error"))

        # ١١) إعادة ربط نفس الشات بحساب تاني
        status, payload = call("POST", "/link/code", {"sender": "u2"})
        code2 = payload.get("code")
        status, payload = call("POST", "/link/claim", {"code": code2, "chat_id": 111}, token=None, internal=secret)
        status2, lookup = call("GET", "/link/lookup?chat_id=111", token=None, internal=secret)
        check("11) إعادة الربط بتنقل الشات للحساب الجديد", status == 200 and lookup.get("uid") == "u2", lookup)

        # ١٢-١٤) الجدول
        sessions = [
            {"day": 1, "subject": "عربي", "start": "17:00", "end": "18:00", "note": "الوحدة ٣"},
            {"day": 3, "subject": "إنجليزي", "start": "09:30", "end": "10:30", "room": "أونلاين"},
        ]
        status, payload = call("PUT", "/schedule", {"sender": "u1", "sessions": sessions}, token=None)
        check("12) PUT /schedule من غير توثيق = 401", status == 401, payload.get("error"))
        status, payload = call("PUT", "/schedule", {"sender": "u1", "sessions": sessions})
        check("13) حفظ الجدول", status == 200 and payload.get("count") == 2, payload)
        status, payload = call("GET", "/schedule?uid=u1", token=None, internal=secret)
        got = payload.get("sessions") or []
        same = len(got) == 2 and all(
            got[i]["day"] == sessions[i]["day"] and got[i]["subject"] == sessions[i]["subject"]
            and got[i]["start"] == sessions[i]["start"] and got[i]["end"] == sessions[i]["end"]
            for i in range(2)) and got[0]["note"] == "الوحدة ٣" and got[1]["room"] == "أونلاين"
        check("14) قراءة الجدول زي ما اتكتب",
              status == 200 and same and bool(payload.get("updated_at")), got)
        status, payload = call("GET", "/schedule?uid=u1")
        check("15) قراءة الجدول من غير السر = 401", status == 401, payload.get("error"))
        status, payload = call("PUT", "/schedule", {"sender": "u1", "sessions": [
            {"day": 8, "subject": "عربي", "start": "17:00", "end": "18:00"}]})
        check("16) يوم ٨ مرفوض", status == 400, payload.get("error"))
        status, payload = call("PUT", "/schedule", {"sender": "u1", "sessions": [
            {"day": 2, "subject": "عربي", "start": "25:00", "end": "18:00"}]})
        check("17) وقت 25:00 مرفوض", status == 400, payload.get("error"))
        status, payload = call("PUT", "/schedule", {"sender": "u1", "sessions": [
            {"day": 2, "subject": "", "start": "10:00", "end": "11:00"}]})
        check("18) مادة فاضية مرفوضة", status == 400, payload.get("error"))
        status, payload = call("PUT", "/schedule", {"sender": "u1",
                                                    "sessions": [{"day": 2, "subject": "x",
                                                                  "start": "10:00", "end": "11:00"}] * 101})
        check("19) أكتر من ١٠٠ جلسة مرفوض", status == 400, payload.get("error"))
        status, payload = call("PUT", "/schedule", {"sender": "u1", "sessions": []})
        status2, payload2 = call("GET", "/schedule?uid=u1", token=None, internal=secret)
        check("20) جدول فاضي بيمسح القديم", status == 200 and payload2.get("sessions") == [], payload2)
        status, payload = call("GET", "/schedule?uid=ghost", token=None, internal=secret)
        check("21) مستخدم من غير جدول → قايمة فاضية", status == 200 and payload.get("sessions") == [], payload)
    finally:
        proc.send_signal(signal.SIGTERM)
        try:
            proc.wait(timeout=5)
        except subprocess.TimeoutExpired:
            proc.kill()

    passed = sum(1 for _, ok, _ in results if ok)
    print("\n== %d/%d نجحوا ==" % (passed, len(results)))
    failed = [name for name, ok, _ in results if not ok]
    if failed:
        print("فشلوا: " + " | ".join(failed))
        with open(os.path.join(ROOT, "out.log"), "r", encoding="utf-8", errors="replace") as handle:
            print(handle.read()[-2500:])
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
