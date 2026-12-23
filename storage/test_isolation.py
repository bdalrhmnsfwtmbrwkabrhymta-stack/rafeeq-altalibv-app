#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""اختبار عزل الملفات لكل دفعة: جلسات قصيرة + روابط موقّعة + 403 لغير الأعضاء.

بيغطي:
  - POST /auth/session: تحقق Firebase + تحقق العضوية في Firestore + الجلسة القصيرة
  - PUT/GET/DELETE /f/: الجلسة، توكن Firebase الخام، التوكن المشترك (انتقالي)
  - POST /f/sign والتنزيل بالرابط الموقّع من غير أي هيدر
  - رفض التوقيع المعدّل / المنتهي / المسار المبدّل
  - مسارات users/<uid> و batches/<id> و groups/<id> والمسار الحر
  - /list و /msgs: اللي الطالب يشوفه بس
"""
import base64
import hashlib
import hmac
import http.server
import json
import os
import shutil
import signal
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = "/tmp/rafiq-isolation"
PORT = 8096
FS_PORT = 8095
BASE = "http://127.0.0.1:%d" % PORT
TOKEN = "sharedtoken"
PROJECT = "test-project"
PROJECT_NUMBER = "123456789"
DB_ID = "test-db"
UID = "uid-1"
OTHER = "uid-9"
results = []


def check(name, ok, detail=""):
    results.append((name, ok, detail))
    print(("PASS " if ok else "FAIL ") + name + (("  |  " + str(detail)) if detail else ""))


def b64url(data):
    return base64.urlsafe_b64encode(data).decode().rstrip("=")


def sign(message, key_path):
    with open("/tmp/jwt-msg.txt", "wb") as handle:
        handle.write(message)
    subprocess.run(["openssl", "dgst", "-sha256", "-sign", key_path,
                    "-out", "/tmp/jwt-sig.bin", "/tmp/jwt-msg.txt"], check=True)
    with open("/tmp/jwt-sig.bin", "rb") as handle:
        return handle.read()


def make_token(uid=UID, aud=PROJECT, kid="test-kid", exp_delta=3600):
    now = int(time.time())
    header = {"alg": "RS256", "kid": kid, "typ": "JWT"}
    payload = {"iss": "https://securetoken.google.com/" + aud, "aud": aud, "sub": uid,
               "user_id": uid, "iat": now - 10, "exp": now + exp_delta,
               "email": "s@example.com"}
    head = b64url(json.dumps(header).encode())
    body = b64url(json.dumps(payload).encode())
    return head + "." + body + "." + b64url(sign((head + "." + body).encode(), "/tmp/rafiq-isolation/key.pem"))


def call(method, path, body=None, token=TOKEN, bearer=None, raw=None, headers=None):
    data = raw if raw is not None else (json.dumps(body).encode() if body is not None else None)
    hdrs = dict(headers or {})
    if token:
        hdrs["X-Token"] = token
    if bearer:
        hdrs["Authorization"] = "Bearer " + bearer
    if body is not None:
        hdrs["Content-Type"] = "application/json"
    if raw is not None:
        hdrs.setdefault("Content-Type", "application/octet-stream")
    request = urllib.request.Request(BASE + path, data=data, headers=hdrs, method=method)
    try:
        with urllib.request.urlopen(request, timeout=20) as response:
            return response.status, response.read(), dict(response.headers)
    except urllib.error.HTTPError as error:
        return error.code, error.read(), dict(error.headers)


def jcall(method, path, body=None, **kwargs):
    status, payload, headers = call(method, path, body=body, **kwargs)
    try:
        return status, json.loads(payload.decode()), headers
    except Exception:
        return status, {"_raw": payload[:300]}, headers


class StubFirestore(http.server.BaseHTTPRequestHandler):
    """بيقلّد Firestore REST: uid-1 عضو في c1 وفي مجموعة g2، ومش عضو في c9 ولا g3."""

    def log_message(self, *args):
        pass

    def do_GET(self):
        path = self.path
        if "/cohorts/c1/members/%s" % UID in path:
            return self._send(200, {"name": "cohorts/c1/members/%s" % UID,
                                    "fields": {"role": {"stringValue": "STUDENT"}}})
        if "/groups/g2" in path:
            return self._send(200, {"fields": {"memberUids": {"arrayValue": {"values": [
                {"stringValue": UID}, {"stringValue": "uid-2"}]}}}})
        if "/groups/g3" in path:
            return self._send(200, {"fields": {"memberUids": {"arrayValue": {"values": [
                {"stringValue": OTHER}]}}}})
        return self._send(404, {"error": {"code": 404, "status": "NOT_FOUND"}})

    def _send(self, status, payload):
        body = json.dumps(payload).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)


def start_server(env_extra):
    env = dict(os.environ, RAFIQ_HOME=ROOT, PORT=str(PORT), PYTHONUNBUFFERED="1", **env_extra)
    log = open(os.path.join(ROOT, "server.out"), "ab")
    proc = subprocess.Popen([sys.executable, os.path.join(HERE, "server.py")], env=env,
                            stdout=log, stderr=subprocess.STDOUT)
    for _ in range(150):
        try:
            with urllib.request.urlopen(BASE + "/health", timeout=2) as response:
                if response.status == 200:
                    return proc
        except Exception:
            time.sleep(0.1)
    raise SystemExit("السيرفر مش بيبدأ")


def stop(proc):
    proc.send_signal(signal.SIGTERM)
    try:
        proc.wait(timeout=5)
    except subprocess.TimeoutExpired:
        proc.kill()


def write_config(**values):
    config = {
        "auth_mode": "both",          # فترة انتقالية: المشترك + Firebase مع بعض
        "firebase_project_id": PROJECT,
        "firebase_project_number": PROJECT_NUMBER,
        "firestore_database_id": DB_ID,
        "membership_check": False,          # الشات مفتوح في الاختبار ده
        "membership_cache_seconds": 60,
        "file_scope": "cohort",
        "file_membership": True,
        "session_ttl": 900,
        "signed_url_ttl": 600,
        "public_url": "https://example.test",
    }
    config.update(values)
    with open(os.path.join(ROOT, "config.json"), "w", encoding="utf-8") as handle:
        json.dump(config, handle)
    time.sleep(0.05)


def session_secret():
    with open(os.path.join(ROOT, "session.secret"), encoding="utf-8") as handle:
        return handle.read().strip().encode()


def craft_session(uid, cohorts, expires, secret=None):
    payload = "|".join(["v1", uid, str(expires), ",".join(cohorts)])
    signature = hmac.new(secret or session_secret(), payload.encode(), hashlib.sha256).hexdigest()
    return "s1." + b64url(payload.encode()) + "." + signature


def main():
    shutil.rmtree(ROOT, ignore_errors=True)
    os.makedirs(os.path.join(ROOT, "data"))
    with open(os.path.join(ROOT, "token"), "w") as handle:
        handle.write(TOKEN + "\n")

    subprocess.run(["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes",
                    "-keyout", os.path.join(ROOT, "key.pem"),
                    "-out", os.path.join(ROOT, "cert.pem"),
                    "-days", "2", "-subj", "/CN=securetoken.test"],
                   check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    with open(os.path.join(ROOT, "cert.pem"), encoding="utf-8") as handle:
        cert = handle.read()
    with open(os.path.join(ROOT, "certs.json"), "w", encoding="utf-8") as handle:
        json.dump({"test-kid": cert}, handle)

    stub = http.server.ThreadingHTTPServer(("127.0.0.1", FS_PORT), StubFirestore)
    threading.Thread(target=stub.serve_forever, daemon=True).start()

    write_config()
    env_extra = {
        "RAFIQ_FIREBASE_CERTS_URL": "file://" + os.path.join(ROOT, "certs.json"),
        "RAFIQ_FIRESTORE_BASE": "http://127.0.0.1:%d" % FS_PORT,
    }
    proc = start_server(env_extra)
    try:
        id_token = make_token()

        # ---------- 1) الجلسة ----------
        status, body, _ = jcall("POST", "/auth/session", {"cohorts": ["c1", "c9", "bad id!"]},
                                token=None, bearer=id_token)
        session = body.get("session") or ""
        check("1) POST /auth/session = 200 وجلسة موقّعة", status == 200 and session.startswith("s1."), body.get("error"))
        check("2) الدفعات المتحققة = c1 بس (c9 مش عضو، والمسار الغلط مرفوض)",
              body.get("cohorts") == ["c1"] and body.get("rejected_cohorts") == ["c9"], body.get("cohorts"))
        check("3) الجلسة ١٥ دقيقة", body.get("expires_in") == 900, body.get("expires_in"))

        status, body, _ = jcall("POST", "/auth/session", {"cohorts": ["c1"]}, token=None, bearer="garbage")
        check("4) /auth/session بتوكن Firebase غلط = 401", status == 401, status)

        status, body, _ = jcall("POST", "/auth/session", {"cohorts": ["c1"]}, bearer=session)
        check("5) /auth/session بجلسة (مش Firebase) = 401", status == 401, body.get("error"))

        status, body, _ = jcall("GET", "/whoami", token=None, bearer=session)
        check("6) /whoami بالجلسة: auth=session وuid وcohorts",
              status == 200 and body.get("auth") == "session" and body.get("uid") == UID
              and body.get("cohorts") == ["c1"], body)

        # ---------- 2) الرفع ----------
        audio = b"OggS" + os.urandom(4096)
        status, body, _ = jcall("PUT", "/f/batches/c1/voice/a.ogg", raw=audio, token=None, bearer=session)
        check("7) رفع لدفعته بالجلسة = 200", status == 200 and body.get("size") == len(audio), body)

        status, body, _ = jcall("PUT", "/f/batches/c9/voice/b.ogg", raw=b"x" * 100, token=None, bearer=session)
        check("8) رفع لدفعة تانية بالجلسة = 403", status == 403, (status, body.get("error")))

        status, body, _ = jcall("PUT", "/f/batches/c9/voice/b.ogg", raw=b"y" * 100)
        check("9) نفس المسار بالتوكن المشترك = 200 (فترة انتقالية)", status == 200, (status, body.get("error")))

        status, body, _ = jcall("PUT", "/f/test/loose.bin", raw=b"z" * 50, token=None, bearer=session)
        check("10) رفع على مسار حر بالجلسة = 403", status == 403, (status, body.get("error")))

        status, body, _ = jcall("PUT", "/f/test/loose.bin", raw=b"z" * 50)
        check("11) نفس المسار الحر بالتوكن المشترك = 200", status == 200, (status, body.get("error")))

        status, body, _ = jcall("PUT", "/f/batches/c1/voice/a2.ogg", raw=audio, token=None, bearer=id_token)
        check("12) رفع بتوكن Firebase خام (بدون جلسة) لعضو حقيقي = 200", status == 200,
              (status, body.get("error")))

        status, body, _ = jcall("PUT", "/f/batches/c9/voice/c.ogg", raw=b"q" * 10, token=None, bearer=id_token)
        check("13) رفع بتوكن Firebase خام لدفعة مش عضو فيها = 403", status == 403, (status, body.get("error")))

        status, body, _ = jcall("PUT", "/f/batches/c1/voice/x.ogg", raw=b"q" * 10, token=None, bearer=None)
        check("14) رفع من غير أي توكن = 401", status == 401, status)

        # ---------- 3) التنزيل ----------
        status, payload, _ = call("GET", "/f/batches/c1/voice/a.ogg", token=None, bearer=session)
        check("15) تنزيل ملفه بالجلسة = 200 ونفس البايتات", status == 200 and payload == audio, status)

        status, payload, _ = call("GET", "/f/batches/c9/voice/b.ogg", token=None, bearer=session)
        check("16) تنزيل ملف دفعة تانية = 403", status == 403, status)

        status, payload, _ = call("GET", "/f/batches/c9/voice/b.ogg", token=None, bearer=id_token)
        check("17) نفس التنزيل بتوكن Firebase خام = 403", status == 403, status)

        status, payload, _ = call("GET", "/f/batches/c1/voice/a.ogg", token=None, bearer=id_token)
        check("18) تنزيل ملف دفعته بتوكن Firebase خام = 200", status == 200 and payload == audio, status)

        # ---------- 4) الرابط الموقّع ----------
        status, body, _ = jcall("POST", "/f/sign", {"path": "batches/c1/voice/a.ogg"}, token=None, bearer=session)
        signed = body.get("url") or ""
        check("19) POST /f/sign لملفه = 200 ورابط فيه sig وexp",
              status == 200 and "sig=" in signed and "exp=" in signed, body.get("error"))

        status, payload, _ = call("GET", signed, token=None, bearer=None)
        check("20) التنزيل بالرابط الموقّع من غير أي هيدر = 200 ونفس البايتات",
              status == 200 and payload == audio, status)

        status, body, _ = jcall("POST", "/f/sign", {"path": "batches/c9/voice/b.ogg"}, token=None, bearer=session)
        check("21) /f/sign لدفعة مش عضو فيها = 403", status == 403, body.get("error"))

        parsed = urllib.parse.urlsplit(signed)
        query = urllib.parse.parse_qs(parsed.query)
        tampered = parsed.path + "?" + urllib.parse.urlencode(
            {"sig": "0" * 64, "exp": query["exp"][0], "u": query.get("u", [""])[0]})
        status, _, _ = call("GET", tampered, token=None, bearer=None)
        check("22) توقيع معدّل = 403", status == 403, status)

        expired = parsed.path + "?" + urllib.parse.urlencode(
            {"sig": query["sig"][0], "exp": str(int(time.time()) - 5), "u": query.get("u", [""])[0]})
        status, _, _ = call("GET", expired, token=None, bearer=None)
        check("23) رابط منتهي = 403", status == 403, status)

        swapped = "/f/batches/c9/voice/b.ogg?" + parsed.query
        status, _, _ = call("GET", swapped, token=None, bearer=None)
        check("24) توقيع صالح على مسار تاني (تبديل المسار) = 403", status == 403, status)

        status, body, _ = jcall("POST", "/f/sign", {"path": "batches/c1/voice/a.ogg", "ttl": 999999},
                                token=None, bearer=session)
        check("25) ttl بيتقصّ على الأقصى (3600)", status == 200 and body.get("expires_in") == 3600,
              body.get("expires_in"))

        # ---------- 5) جلسة منتهية/مزوّرة ----------
        status, body, _ = jcall("GET", "/whoami", token=None, bearer=craft_session(UID, ["c1"], int(time.time()) - 1))
        check("26) جلسة منتهية = 401", status == 401, body.get("error"))

        status, body, _ = jcall("GET", "/whoami", token=None, bearer=craft_session(UID, ["c9"], int(time.time()) + 600,
                                                                                  secret=b"wrong-secret"))
        check("27) جلسة بتوقيع غلط = 401", status == 401, body.get("error"))

        status, body, _ = jcall("PUT", "/f/batches/c10/voice/x.ogg", raw=b"t" * 10, token=None, bearer=session)
        check("28) مسار c10 مش بيدخل جوّه صلاحية c1 (مفيش تداخل بادئات)", status == 403, body.get("error"))

        # ---------- 6) users/ و groups/ ----------
        status, body, _ = jcall("PUT", "/f/users/%s/avatar.png" % UID, raw=b"p" * 10, token=None, bearer=session)
        check("29) users/<uid> بتاع نفسه = 200", status == 200, body.get("error"))

        status, body, _ = jcall("PUT", "/f/users/%s/avatar.png" % OTHER, raw=b"p" * 10, token=None, bearer=session)
        check("30) users/<uid> بتاع حد تاني = 403", status == 403, body.get("error"))

        status, body, _ = jcall("PUT", "/f/groups/g2/voice/g.ogg", raw=b"g" * 10, token=None, bearer=id_token)
        check("31) groups/g2 (عضو فيها) بتوكن Firebase = 200", status == 200, body.get("error"))

        status, body, _ = jcall("PUT", "/f/groups/g3/voice/g.ogg", raw=b"g" * 10, token=None, bearer=id_token)
        check("32) groups/g3 (مش عضو) = 403", status == 403, body.get("error"))

        # ---------- 7) /list و /msgs ----------
        status, listing, _ = jcall("GET", "/list", token=None, bearer=session)
        paths = [item.get("path") for item in listing] if isinstance(listing, list) else []
        check("33) /list بالجلسة بيسيب ملفات دفعة تانية",
              status == 200 and "batches/c1/voice/a.ogg" in paths
              and "batches/c9/voice/b.ogg" not in paths and "test/loose.bin" not in paths, paths)

        status, listing, _ = jcall("GET", "/list")
        paths = [item.get("path") for item in listing] if isinstance(listing, list) else []
        check("34) /list بالتوكن المشترك بيشوف كل حاجة",
              status == 200 and "batches/c9/voice/b.ogg" in paths, len(paths))

        status, body, _ = jcall("POST", "/msg", {"room": "c1", "sender": UID, "sender_name": "طالب",
                                                 "kind": "voice", "body": "",
                                                 "file_path": "batches/c1/voice/a.ogg",
                                                 "client_id": "iso-1"})
        check("35) رسالة بمرفق على مسار الدفعة", status == 200, body.get("error"))

        status, body, _ = jcall("GET", "/msgs?room=c1&limit=5", token=None, bearer=id_token)
        messages = body.get("messages") or []
        url = (messages[0].get("file_url") or "") if messages else ""
        check("36) /msgs للطالب بيرجّع رابط موقّع بدل التوكن في الـURL",
              status == 200 and "sig=" in url and "token=" not in url, url[:80])

        status, body, _ = jcall("GET", "/msgs?room=c1&limit=5")
        url = ((body.get("messages") or [{}])[0].get("file_url") or "")
        check("37) /msgs بالتوكن المشترك بيرجّع المسار العادي (توافق)",
              status == 200 and url == "/f/batches/c1/voice/a.ogg", url)

        status, body, _ = jcall("GET", "/whoami?path=batches/c9/voice/b.ogg", token=None, bearer=session)
        check("38) /whoami?path= بيشرح المسموح/المرفوض",
              status == 200 and body.get("allowed") is False and body.get("reason"), body)

        # ---------- 7ج) حالة ربط تليجرام ----------
        with open(os.path.join(ROOT, "internal.secret"), encoding="utf-8") as handle:
            internal = handle.read().strip()
        status, body, _ = jcall("GET", "/link/status", token=None, bearer=session)
        check("38b) /link/status قبل الربط = linked:false",
              status == 200 and body.get("linked") is False, (status, body))

        status, body, _ = jcall("POST", "/link/code", {"sender": UID}, token=None, bearer=session)
        code = body.get("code") or ""
        check("38c) /link/code بيرجّع كود وديب لينك",
              status == 200 and len(code) == 8 and "start=" + code in (body.get("deep_link") or ""), body)

        status, body, _ = jcall("POST", "/link/claim", {"code": code, "chat_id": 555000111},
                                token=None, headers={"X-Internal": internal})
        check("38d) البوت بيربط الكود بالـchat_id", status == 200, (status, body.get("error")))

        status, body, _ = jcall("GET", "/link/status", token=None, bearer=session)
        check("38e) بعد الربط = linked:true والـchat_id صح",
              status == 200 and body.get("linked") is True and body.get("chat_id") == 555000111
              and body.get("linked_at"), body)

        status, body, _ = jcall("GET", "/link/status")
        check("38f) /link/status بالتوكن المشترك = 401 (محتاج حساب)",
              status == 401, (status, body.get("error")))

        other_session = craft_session(OTHER, ["c1"], int(time.time()) + 600)
        status, body, _ = jcall("GET", "/link/status", token=None, bearer=other_session)
        check("38g) حساب تاني مايشوفش ربط حد غيره (linked:false)",
              status == 200 and body.get("linked") is False and body.get("chat_id") is None,
              (status, body))

        # ---------- 8) الحذف ----------
        status, body, _ = jcall("DELETE", "/f/batches/c9/voice/b.ogg", token=None, bearer=session)
        check("39) حذف ملف دفعة تانية بالجلسة = 403", status == 403, body.get("error"))

        status, body, _ = jcall("DELETE", "/f/batches/c1/voice/a2.ogg", token=None, bearer=session)
        check("40) حذف ملفه بالجلسة = 200", status == 200 and body.get("deleted") is True, body)

        status, body, _ = jcall("DELETE", "/f/chat.db", token=None, bearer=session)
        check("41) مسار محجوز لسه مرفوض", status == 400, body.get("error"))

        # ---------- 9) مسار الفشل القديم لسه شغال ----------
        status, payload, _ = call("GET", "/f/batches/c9/voice/b.ogg?token=" + TOKEN, token=None)
        check("42) ?token= المشترك في الـURL لسه شغال (انتقالي)", status == 200, status)
    finally:
        stop(proc)
        stub.shutdown()

    passed = sum(1 for _n, ok, _d in results if ok)
    total = len(results)
    print("\n%d/%d" % (passed, total))
    return 0 if passed == total else 1


if __name__ == "__main__":
    sys.exit(main())
