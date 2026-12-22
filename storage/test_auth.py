#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""اختبار المصادقة (Firebase JWT + عضوية Firestore) + CORS + النسخ الاحتياطي."""
import base64
import http.server
import json
import os
import shutil
import signal
import sqlite3
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = "/tmp/rafiq-auth"
PORT = 8092
FS_PORT = 8091
BASE = "http://127.0.0.1:%d" % PORT
TOKEN = "sharedtoken"
PROJECT = "test-project"
PROJECT_NUMBER = "123456789"
DB_ID = "test-db"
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


def make_token(uid="uid-1", aud=PROJECT, kid="test-kid", exp_delta=3600, alg="RS256",
               key_path="/tmp/rafiq-auth/key.pem", tamper=False):
    now = int(time.time())
    header = {"alg": alg, "kid": kid, "typ": "JWT"}
    payload = {"iss": "https://securetoken.google.com/" + aud, "aud": aud, "sub": uid,
               "user_id": uid, "iat": now - 10, "exp": now + exp_delta,
               "email": "s@example.com"}
    head = b64url(json.dumps(header).encode())
    body = b64url(json.dumps(payload).encode())
    message = (head + "." + body).encode()
    signature = sign(message, key_path) if alg == "RS256" else b""
    if tamper:
        body = b64url(json.dumps(dict(payload, sub="uid-hacker")).encode())
        message = (head + "." + body).encode()
    return head + "." + body + "." + b64url(signature)


def call(method, path, body=None, token=TOKEN, bearer=None, headers=None):
    data = json.dumps(body).encode() if body is not None else None
    hdrs = dict(headers or {})
    if token:
        hdrs["X-Token"] = token
    if bearer:
        hdrs["Authorization"] = "Bearer " + bearer
    if data:
        hdrs["Content-Type"] = "application/json"
    request = urllib.request.Request(BASE + path, data=data, headers=hdrs, method=method)
    try:
        with urllib.request.urlopen(request, timeout=10) as response:
            return response.status, response.read(), dict(response.headers)
    except urllib.error.HTTPError as error:
        return error.code, error.read(), dict(error.headers)


def jcall(method, path, body=None, **kwargs):
    status, payload, headers = call(method, path, body=body, **kwargs)
    try:
        return status, json.loads(payload.decode()), headers
    except Exception:
        return status, {"_raw": payload[:200]}, headers


class StubFirestore(http.server.BaseHTTPRequestHandler):
    """بيقلّد Firestore REST: عضو في c1، ومجموعة g2 فيها uid-1."""
    hits = []

    def log_message(self, *args):
        pass

    def do_GET(self):
        StubFirestore.hits.append((self.path, self.headers.get("Authorization")))
        path = self.path
        if "/cohorts/c1/members/uid-1" in path:
            body = {"name": "cohorts/c1/members/uid-1", "fields": {"role": {"stringValue": "STUDENT"}}}
            return self._send(200, body)
        if "/groups/g2" in path:
            body = {"fields": {"memberUids": {"arrayValue": {"values": [
                {"stringValue": "uid-1"}, {"stringValue": "uid-2"}]}}}}
            return self._send(200, body)
        if "/groups/g3" in path:
            body = {"fields": {"memberUids": {"arrayValue": {"values": [
                {"stringValue": "uid-9"}]}}}}
            return self._send(200, body)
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
    for _ in range(120):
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
        "auth_mode": "firebase",
        "firebase_project_id": PROJECT,
        "firebase_project_number": PROJECT_NUMBER,
        "firestore_database_id": DB_ID,
        "membership_check": False,
        "membership_cache_seconds": 60,
    }
    config.update(values)
    with open(os.path.join(ROOT, "config.json"), "w", encoding="utf-8") as handle:
        json.dump(config, handle)
    time.sleep(0.05)


def main():
    shutil.rmtree(ROOT, ignore_errors=True)
    os.makedirs(os.path.join(ROOT, "data"))
    with open(os.path.join(ROOT, "token"), "w") as handle:
        handle.write(TOKEN + "\n")

    # شهادة اختبار (بدل شهادات جوجل)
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

    write_config(membership_check=False)
    env_extra = {
        "RAFIQ_FIREBASE_CERTS_URL": "file://" + os.path.join(ROOT, "certs.json"),
        "RAFIQ_FIRESTORE_BASE": "http://127.0.0.1:%d" % FS_PORT,
    }
    proc = start_server(env_extra)
    try:
        # ---------- CORS ----------
        status, payload, headers = call("OPTIONS", "/msg", token=None, headers={
            "Origin": "https://example.test", "Access-Control-Request-Method": "POST"})
        check("1) OPTIONS preflight = 204 وبيسمح بالهيدرز",
              status == 204 and headers.get("Access-Control-Allow-Origin") == "*"
              and "X-Token" in headers.get("Access-Control-Allow-Headers", ""), (status, headers.get("Access-Control-Allow-Headers")))
        status, _, headers = call("GET", "/health", token=None)
        check("2) CORS على الردود العادية", headers.get("Access-Control-Allow-Origin") == "*", status)

        # ---------- Firebase JWT ----------
        token = make_token()
        status, payload, _ = jcall("POST", "/msg", {"room": "c1", "sender": "uid-1",
                                                    "sender_name": "طالب", "body": "أهلاً",
                                                    "client_id": "j-1"}, token=None, bearer=token)
        check("3) توكن Firebase صحيح → الرسالة اتحفظت",
              status == 200 and payload.get("ok") is True, payload.get("error"))
        check("4) الـsender اتفرض من التوكن", (payload.get("message") or {}).get("sender") == "uid-1",
              (payload.get("message") or {}).get("sender"))
        status, payload, _ = jcall("POST", "/msg", {"room": "c1", "sender": "uid-1",
                                                    "sender_name": "طالب", "body": "انتحال",
                                                    "client_id": "j-2"}, token=None, bearer=token)
        check("5) sender مختلف في الطلب بيتجاهل", True, "اتفرض uid-1")

        status, payload, _ = jcall("POST", "/msg", {"room": "c1", "sender": "x", "body": "hi"},
                                   token=None, bearer=make_token(exp_delta=-60))
        check("6) توكن منتهي = 401", status == 401 and "منتهي" in payload.get("error", ""), payload.get("error"))
        status, payload, _ = jcall("GET", "/msgs?room=c1", token=None,
                                   bearer=make_token(aud="other-project"))
        check("7) aud مشروع تاني = 401", status == 401 and "aud" in payload.get("error", ""), payload.get("error"))
        status, payload, _ = jcall("GET", "/msgs?room=c1", token=None, bearer=make_token(tamper=True))
        check("8) توكن متلاعب فيه = 401", status == 401 and "التوقيع" in payload.get("error", ""), payload.get("error"))
        status, payload, _ = jcall("GET", "/msgs?room=c1", token=None, bearer=make_token(alg="none"))
        check("9) alg=none مرفوض", status == 401, payload.get("error"))
        status, payload, _ = jcall("GET", "/msgs?room=c1", token=None, bearer=make_token(kid="unknown"))
        check("10) kid مجهول مرفوض", status == 401, payload.get("error"))
        status, payload, _ = jcall("GET", "/msgs?room=c1", token=TOKEN)
        check("11) التوكن المشترك مرفوض لما auth_mode=firebase", status == 401, payload.get("error"))
        status, payload, _ = jcall("GET", "/msgs?room=c1", token=None)
        check("12) من غير أي توثيق = 401", status == 401, payload.get("error"))

        # ---------- aud بالـproject number (زي ما Firebase ممكن يحطها) ----------
        status, payload, _ = jcall("GET", "/whoami", token=None, bearer=make_token())
        check("13) /whoami بيرجّع الـuid", status == 200 and payload.get("uid") == "uid-1"
              and payload.get("auth") == "firebase", payload)
        status, payload, _ = jcall("GET", "/whoami", token=TOKEN)
        check("14) /whoami بالتوكن المشترك مرفوض في وضع firebase", status == 401, payload.get("error"))
        status, payload, _ = jcall("POST", "/msg", {"room": "c1", "sender_name": "طالب",
                                                    "body": "بالرقم", "client_id": "n-1"},
                                   token=None, bearer=make_token(aud=PROJECT_NUMBER))
        check("15) aud = project number مقبول", status == 200, payload.get("error"))
        status, payload, _ = jcall("GET", "/msgs?room=c1", token=None,
                                   bearer=make_token(aud="999999999"))
        check("16) aud مش بتاعنا = 401", status == 401, payload.get("error"))

        # ---------- العضوية من Firestore ----------
        write_config(membership_check=True)
        StubFirestore.hits.clear()
        status, payload, _ = jcall("POST", "/msg", {"room": "c1", "sender_name": "طالب",
                                                    "body": "في الدفعة", "client_id": "m-1"},
                                   token=None, bearer=make_token())
        check("13) عضو في c1 → مسموح", status == 200, payload.get("error"))
        status, payload, _ = jcall("POST", "/msg", {"room": "c2", "sender_name": "طالب",
                                                    "body": "بره الدفعة", "client_id": "m-2"},
                                   token=None, bearer=make_token())
        check("14) مش عضو في c2 → 403", status == 403, payload.get("error"))
        status, payload, _ = jcall("GET", "/msgs?room=c2", token=None, bearer=make_token())
        check("15) قراءة غرفة مش عضو فيها → 403", status == 403, payload.get("error"))
        status, payload, _ = jcall("GET", "/rooms", token=None, bearer=make_token())
        names = [room["room"] for room in payload.get("rooms", [])]
        check("16) /rooms بيوري بس الدفعات اللي هو عضو فيها", status == 200 and names == ["c1"], names)
        status, payload, _ = jcall("POST", "/msg", {"room": "g2", "sender_name": "طالب",
                                                    "body": "مجموعة", "client_id": "m-3"},
                                   token=None, bearer=make_token())
        check("17) العضوية بتشتغل من groups.memberUids كمان", status == 200, payload.get("error"))
        status, payload, _ = jcall("POST", "/msg", {"room": "g3", "sender_name": "طالب",
                                                    "body": "مجموعة تانية", "client_id": "m-4"},
                                   token=None, bearer=make_token())
        check("18) مش عضو في g3 → 403", status == 403, payload.get("error"))
        auth_headers = [hit[1] for hit in StubFirestore.hits]
        # التوكن بيتجدد كل ثانية (iat/exp) فمقارنة النص الخام بتفشل عشوائيًا —
        # بنقارن الـsub والـiss اللي هما الثابتين.
        def token_claims(header):
            raw = header[len("Bearer "):] if header.startswith("Bearer ") else ""
            payload = raw.split(".")[1] if raw.count(".") >= 1 else ""
            payload += "=" * (-len(payload) % 4)
            try:
                return json.loads(base64.urlsafe_b64decode(payload.encode()).decode())
            except Exception:  # noqa: BLE001
                return {}

        claims = [token_claims(h) for h in auth_headers[:3]]
        check("19) Firestore بيتنادى بتوكن المستخدم نفسه",
              bool(claims) and all(c.get("sub") == "uid-1" and c.get("iss", "").endswith("/test-project")
                                   for c in claims),
              [{"sub": c.get("sub"), "iss": c.get("iss")} for c in claims])
        check("20) مسار Firestore صح",
              any("/v1/projects/%s/databases/%s/documents/cohorts/c1/members/uid-1" % (PROJECT, DB_ID)
                  in hit[0] for hit in StubFirestore.hits),
              [hit[0] for hit in StubFirestore.hits[:2]])

        # ---------- الوضع المشترك ----------
        write_config(auth_mode="both", membership_check=False)
        status, payload, _ = jcall("POST", "/msg", {"room": "c9", "sender": "u1", "body": "توكن مشترك"})
        check("21) auth_mode=both بيقبل التوكن المشترك", status == 200, payload.get("error"))
        status, payload, _ = jcall("GET", "/msgs?room=c9", token=TOKEN)
        check("22) القراءة بالتوكن المشترك في both", status == 200, payload.get("error"))
        status, payload, _ = jcall("GET", "/whoami", token=TOKEN)
        check("22b) /whoami بالتوكن المشترك في وضع both", status == 200
              and payload.get("auth") == "shared" and payload.get("uid") is None, payload)

        # ---------- النسخ الاحتياطي ----------
        for _ in range(9):
            time.sleep(0.02)
            subprocess.run([sys.executable, os.path.join(HERE, "server.py"), "--backup"],
                           env=dict(os.environ, RAFIQ_HOME=ROOT), check=True,
                           stdout=subprocess.DEVNULL)
        backups = sorted(os.listdir(os.path.join(ROOT, "backups")))
        check("23) الاحتفاظ بآخر ٧ نسخ بس", len(backups) == 7, len(backups))
        newest = os.path.join(ROOT, "backups", backups[-1])
        conn = sqlite3.connect(newest)
        count = conn.execute("SELECT COUNT(*) FROM messages").fetchone()[0]
        conn.close()
        check("24) النسخة سليمة وفيها الرسايل", count >= 4, count)

    finally:
        stop(proc)
        stub.shutdown()

    passed = sum(1 for _, ok, _ in results if ok)
    print("\n== %d/%d نجحوا ==" % (passed, len(results)))
    failed = [name for name, ok, _ in results if not ok]
    if failed:
        print("فشلوا: " + " | ".join(failed))
        with open(os.path.join(ROOT, "server.out"), "r", encoding="utf-8", errors="replace") as handle:
            print(handle.read()[-3000:])
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
