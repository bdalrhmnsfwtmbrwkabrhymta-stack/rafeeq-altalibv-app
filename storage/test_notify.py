#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""اختبار إشعارات FCM: توقيع OAuth بـPython بس + الإرسال + الصلاحيات + تنضيف التوكنات.

كل جوجل مزيّفة هنا:
  - خادم OAuth بيتأكد من توقيع الـassertion بـopenssl (يعني التوقيع الحقيقي بيتفحص)
  - خادم FCM بيسجّل الرسايل وبيرجّع UNREGISTERED للتوكنات الميتة
  - خادم Firestore بيقلّد المستندات والاستعلامات (requests / members / push_tokens)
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
ROOT = "/tmp/rafiq-notify"
PORT = 8098
GOOG_PORT = 8097
BASE = "http://127.0.0.1:%d" % PORT
GOOG = "http://127.0.0.1:%d" % GOOG_PORT
TOKEN = "sharedtoken"
PROJECT = "test-project"
PROJECT_NUMBER = "123456789"
DB_ID = "test-db"
SUPERVISOR = "uid-sup"
STUDENT = "uid-stu"
OTHER = "uid-other"
results = []


def check(name, ok, detail=""):
    ok = bool(ok)
    results.append((name, ok, detail))
    print(("PASS " if ok else "FAIL ") + name + (("  |  " + str(detail)) if detail else ""))


def b64url(data):
    return base64.urlsafe_b64encode(data).decode().rstrip("=")


# ---------- المستندات المزيّفة (Firestore) ----------
DOCS = {
    "users/" + SUPERVISOR: {"displayName": {"stringValue": "أ. محمد"}},
    "cohorts/c1": {"cohortId": {"stringValue": "c1"}, "title": {"stringValue": "الثالث الثانوي"},
                   "creatorUid": {"stringValue": SUPERVISOR}},
    "cohorts/c1/members/" + SUPERVISOR: {"userId": {"stringValue": SUPERVISOR},
                                         "cohortId": {"stringValue": "c1"},
                                         "role": {"stringValue": "SUPERVISOR"}},
    "cohorts/c1/members/" + STUDENT: {"userId": {"stringValue": STUDENT},
                                      "cohortId": {"stringValue": "c1"},
                                      "role": {"stringValue": "STUDENT"}},
    "cohorts/c1/requests/" + STUDENT: {"userId": {"stringValue": STUDENT},
                                       "displayName": {"stringValue": "أحمد محمود"},
                                       "status": {"stringValue": "PENDING"}},
    "push_tokens/tok-sup": {"token": {"stringValue": "tok-sup"}, "uid": {"stringValue": SUPERVISOR},
                            "platform": {"stringValue": "android"},
                            "updatedAt": {"timestampValue": "2026-12-23T07:00:00Z"}},
    "push_tokens/tok-stu": {"token": {"stringValue": "tok-stu"}, "uid": {"stringValue": STUDENT},
                            "platform": {"stringValue": "android"},
                            "updatedAt": {"timestampValue": "2026-12-23T07:30:00Z"}},
    "push_tokens/tok-dead": {"token": {"stringValue": "tok-dead"}, "uid": {"stringValue": STUDENT},
                             "platform": {"stringValue": "android"}},
    "push_tokens/tok-other": {"token": {"stringValue": "tok-other"}, "uid": {"stringValue": OTHER},
                              "platform": {"stringValue": "android"},
                              "updatedAt": {"timestampValue": "2026-12-22T07:00:00Z"}},
}
EXISTING_ACCOUNTS = {SUPERVISOR, STUDENT, OTHER}
# حسابات Firebase Auth المزيّفة (للقراءة والحذف) — ٣ اختبار + ٢ حقيقيين
ACCOUNTS = {
    "uid-e2e-1": {"localId": "uid-e2e-1", "email": "bat-e2e-1@example.com",
                  "createdAt": "1798000000000", "lastLoginAt": "1798000100000",
                  "providerUserInfo": [{"providerId": "password"}]},
    "uid-e2e-2": {"localId": "uid-e2e-2", "email": "bat-e2e-2@example.com",
                  "createdAt": "1798000200000", "lastLoginAt": "1798000300000",
                  "providerUserInfo": [{"providerId": "password"}]},
    "uid-e2e-3": {"localId": "uid-e2e-3", "email": "e2e-harness@example.com",
                  "createdAt": "1798000400000", "lastLoginAt": "1798000500000",
                  "providerUserInfo": [{"providerId": "password"}]},
    "uid-real-1": {"localId": "uid-real-1", "email": "abdalrahman.safwat@gmail.com",
                   "createdAt": "1797000000000", "lastLoginAt": "1798000600000",
                   "providerUserInfo": [{"providerId": "google.com"}]},
    "uid-real-2": {"localId": "uid-real-2", "email": "teacher@hotmail.com",
                   "createdAt": "1797000100000", "lastLoginAt": "1798000700000",
                   "providerUserInfo": [{"providerId": "password"}]},
}
NOW_ISO = time.strftime("%Y-%m-%dT%H:%M:%S.000Z", time.gmtime())
SENT = []          # رسايل FCM الواصلة
FS_DOWN = [False]  # True = Firestore بيرجّع 429 (محاكاة الحصة الخلصت)
OAUTH_HITS = []    # (assertion ok?, scopes)


def field_text(fields, name):
    value = (fields or {}).get(name) or {}
    return value.get("stringValue") or ""


class GoogleStub(http.server.BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    # ---------- OAuth ----------
    def do_POST(self):
        if FS_DOWN[0] and "/documents/" in self.path:
            return self._send(429, {"error": {"code": 429, "status": "RESOURCE_EXHAUSTED"}})
        length = int(self.headers.get("Content-Length") or 0)
        raw = self.rfile.read(length) if length else b""
        if self.path.endswith("/token"):
            form = urllib.parse.parse_qs(raw.decode())
            assertion = (form.get("assertion") or [""])[0]
            ok = verify_assertion(assertion)
            scopes = decode_claims(assertion).get("scope", "")
            OAUTH_HITS.append((ok, scopes))
            if not ok:
                return self._send(400, {"error": "invalid_grant"})
            return self._send(200, {"access_token": "stub-access-token", "expires_in": 3600,
                                    "token_type": "Bearer"})
        if "listCollectionIds" in self.path:
            parent = ""
            if "/documents/" in self.path:
                parent = self.path.split("/documents/", 1)[1].split(":listCollectionIds")[0].strip("/")
            prefix = (parent + "/") if parent else ""
            ids = sorted({key[len(prefix):].split("/")[0] for key in DOCS
                          if key.startswith(prefix) and key != parent})
            return self._send(200, {"collectionIds": ids} if ids else {})
        if "accounts:batchDelete" in self.path:
            body = json.loads(raw or b"{}")
            for uid in (body.get("localIds") or []):
                ACCOUNTS.pop(uid, None)
                EXISTING_ACCOUNTS.discard(uid)
            return self._send(200, {})
        if "accounts:lookup" in self.path:
            body = json.loads(raw or b"{}")
            users = [{"localId": uid} for uid in (body.get("localId") or []) if uid in EXISTING_ACCOUNTS]
            return self._send(200, {"users": users} if users else {})
        if ":runQuery" in self.path:
            body = json.loads(raw or b"{}")
            parent = ""
            if "/documents/" in self.path:
                tail = self.path.split("/documents/", 1)[1]
                parent = tail.split(":runQuery")[0].strip("/")
            return self._send(200, run_query(body.get("structuredQuery") or {}, parent))
        if "/messages:send" in self.path:
            body = json.loads(raw or b"{}")
            message = body.get("message") or {}
            token = message.get("token") or ""
            if token.startswith("tok-dead"):
                return self._send(404, {"error": {
                    "code": 404, "status": "NOT_FOUND",
                    "details": [{"@type": "type.googleapis.com/google.firebase.fcm.v1.FcmError",
                                 "errorCode": "UNREGISTERED"}]}})
            android = message.get("android") or {}
            SENT.append({"token": token,
                         "title": (message.get("notification") or {}).get("title"),
                         "body": (message.get("notification") or {}).get("body"),
                         "data": message.get("data") or {},
                         "channel": (android.get("notification") or {}).get("channel_id"),
                         "collapse_key": android.get("collapse_key"),
                         "ttl": android.get("ttl"),
                         "visible": "notification" in message})
            return self._send(200, {"name": "projects/test/messages/1"})
        return self._send(404, {"error": "not found"})

    def do_GET(self):
        if FS_DOWN[0] and "/documents/" in self.path:
            return self._send(429, {"error": {"code": 429, "status": "RESOURCE_EXHAUSTED"}})
        if "accounts:batchGet" in self.path:
            query = urllib.parse.parse_qs(urllib.parse.urlsplit(self.path).query)
            start = int((query.get("pageToken") or ["0"])[0] or 0)
            items = sorted(ACCOUNTS.values(), key=lambda item: item["localId"])
            page = items[start:start + 2]          # صفحتين للاختبار
            body = {"users": page}
            if start + 2 < len(items):
                body["nextPageToken"] = str(start + 2)
            return self._send(200, body)
        if "/documents/" in self.path:
            path = self.path.split("/documents/", 1)[1].split("?")[0].strip("/")
            if path == "push_tokens":   # قايمة الكوليكشن (للتشخيص)
                docs = [{"name": "projects/p/databases/d/documents/" + key, "fields": fields}
                        for key, fields in DOCS.items() if key.startswith("push_tokens/")]
                return self._send(200, {"documents": docs})
            if path in DOCS:
                return self._send(200, {"name": "projects/p/databases/d/documents/" + path,
                                        "fields": DOCS[path]})
            prefix = path + "/"
            docs = [{"name": "projects/p/databases/d/documents/" + key, "fields": fields}
                    for key, fields in DOCS.items()
                    if key.startswith(prefix) and "/" not in key[len(prefix):]]
            if docs:
                return self._send(200, {"documents": docs})
            return self._send(404, {"error": {"code": 404, "status": "NOT_FOUND"}})
        return self._send(404, {"error": "not found"})

    def do_DELETE(self):
        if "/documents/" in self.path:
            path = self.path.split("/documents/", 1)[1].strip("/")
            if path in DOCS:
                DOCS.pop(path)
                return self._send(200, {})
            return self._send(404, {"error": {"code": 404, "status": "NOT_FOUND"}})
        return self._send(404, {"error": "not found"})

    def _send(self, status, payload):
        body = json.dumps(payload).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)


def decode_claims(jwt):
    parts = (jwt or "").split(".")
    if len(parts) != 3:
        return {}
    try:
        return json.loads(base64.urlsafe_b64decode(parts[1] + "=" * (-len(parts[1]) % 4)))
    except Exception:
        return {}


def verify_assertion(jwt):
    """بيتأكد من توقيع RS256 بمفتاح عام حقيقي — مش بيتقبل توكن ملفّق."""
    parts = (jwt or "").split(".")
    if len(parts) != 3:
        return False
    message = (parts[0] + "." + parts[1]).encode()
    signature = base64.urlsafe_b64decode(parts[2] + "=" * (-len(parts[2]) % 4))
    with open("/tmp/assertion-msg.bin", "wb") as handle:
        handle.write(message)
    with open("/tmp/assertion-sig.bin", "wb") as handle:
        handle.write(signature)
    proc = subprocess.run(
        ["openssl", "dgst", "-sha256", "-verify", os.path.join(ROOT, "public.pem"),
         "-signature", "/tmp/assertion-sig.bin", "/tmp/assertion-msg.bin"],
        stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    return proc.returncode == 0


def run_query(query, parent):
    from_ = (query.get("from") or [{}])[0]
    collection = from_.get("collectionId") or ""
    descendants = bool(from_.get("allDescendants"))
    field_filter = query.get("where", {}).get("fieldFilter") or {}
    field = (field_filter.get("field") or {}).get("fieldPath") or ""
    raw_value = field_filter.get("value") or {}
    value = raw_value.get("stringValue") or raw_value.get("timestampValue") or ""
    timestamp_mode = "timestampValue" in raw_value
    found = []
    for path, fields in DOCS.items():
        bits = path.split("/")
        if parent:
            if not path.startswith(parent + "/"):
                continue
            rest = path[len(parent) + 1:].split("/")
            if len(rest) != 2 or rest[0] != collection:
                continue
        elif descendants:
            if len(bits) < 2 or bits[-2] != collection:
                continue
        else:
            if len(bits) != 2 or bits[0] != collection:
                continue
        if field == "createdAt" and timestamp_mode:
            stamp = ((fields.get("createdAt") or {}).get("timestampValue") or "")
            if not stamp or stamp <= value:
                continue
        elif field and field_text(fields, field) != value:
            continue
        found.append({"document": {"name": "projects/p/databases/d/documents/" + path, "fields": fields}})
    return found


# ---------- أدوات الاختبار ----------
def make_id_token(uid, exp_delta=3600):
    now = int(time.time())
    header = {"alg": "RS256", "kid": "test-kid", "typ": "JWT"}
    payload = {"iss": "https://securetoken.google.com/" + PROJECT, "aud": PROJECT, "sub": uid,
               "user_id": uid, "iat": now - 10, "exp": now + exp_delta}
    head = b64url(json.dumps(header).encode())
    body = b64url(json.dumps(payload).encode())
    with open("/tmp/id-msg.txt", "wb") as handle:
        handle.write((head + "." + body).encode())
    subprocess.run(["openssl", "dgst", "-sha256", "-sign", os.path.join(ROOT, "key.pem"),
                    "-out", "/tmp/id-sig.bin", "/tmp/id-msg.txt"], check=True)
    with open("/tmp/id-sig.bin", "rb") as handle:
        signature = handle.read()
    return head + "." + body + "." + b64url(signature)


def call(method, path, body=None, token=TOKEN, bearer=None, raw=None, internal=None):
    data = raw if raw is not None else (json.dumps(body).encode() if body is not None else None)
    headers = {}
    if token:
        headers["X-Token"] = token
    if bearer:
        headers["Authorization"] = "Bearer " + bearer
    if internal:
        headers["X-Internal"] = internal
    if data:
        headers["Content-Type"] = "application/octet-stream" if raw is not None else "application/json"
    request = urllib.request.Request(BASE + path, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(request, timeout=20) as response:
            return response.status, response.read()
    except urllib.error.HTTPError as error:
        return error.code, error.read()


def jcall(method, path, body=None, **kwargs):
    status, payload = call(method, path, body=body, **kwargs)
    try:
        return status, json.loads(payload.decode())
    except Exception:
        return status, {"_raw": payload[:300]}


def write_config(**values):
    config = {
        "auth_mode": "both",
        "firebase_project_id": PROJECT,
        "firebase_project_number": PROJECT_NUMBER,
        "firestore_database_id": DB_ID,
        "membership_check": False,
        "file_scope": "cohort",
        "file_membership": True,
        "notify_enabled": True,
        "notify_watch": False,        # الاختبار بينادي /notify/watch بنفسه
        "notify_poll_seconds": 3600,
    }
    config.update(values)
    with open(os.path.join(ROOT, "config.json"), "w", encoding="utf-8") as handle:
        json.dump(config, handle)
    time.sleep(0.05)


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


def main():
    shutil.rmtree(ROOT, ignore_errors=True)
    os.makedirs(os.path.join(ROOT, "data"))
    with open(os.path.join(ROOT, "token"), "w") as handle:
        handle.write(TOKEN + "\n")
    # سر الجلسات جاهز من الأول عشان نقدر نصنع جلسة في الاختبار
    with open(os.path.join(ROOT, "session.secret"), "wb") as handle:
        handle.write(b"test-session-secret-0123456789abcdef")

    # مفاتيح: واحد لـFirebase ID tokens (زي أي اختبار) وواحد للـservice account
    subprocess.run(["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes",
                    "-keyout", os.path.join(ROOT, "key.pem"),
                    "-out", os.path.join(ROOT, "cert.pem"),
                    "-days", "2", "-subj", "/CN=securetoken.test"],
                   check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    subprocess.run(["openssl", "genrsa", "-out", os.path.join(ROOT, "sa.pem"), "2048"],
                   check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    subprocess.run(["openssl", "rsa", "-in", os.path.join(ROOT, "sa.pem"), "-pubout",
                    "-out", os.path.join(ROOT, "public.pem")],
                   check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    with open(os.path.join(ROOT, "cert.pem"), encoding="utf-8") as handle:
        cert = handle.read()
    with open(os.path.join(ROOT, "certs.json"), "w", encoding="utf-8") as handle:
        json.dump({"test-kid": cert}, handle)
    with open(os.path.join(ROOT, "sa.pem"), encoding="utf-8") as handle:
        private_key = handle.read()
    # PKCS#8 (زي ما جوجل بتنزّل) — نتأكد إن السيرفر بيفكّه
    subprocess.run(["openssl", "pkcs8", "-topk8", "-nocrypt", "-in", os.path.join(ROOT, "sa.pem"),
                    "-out", os.path.join(ROOT, "sa8.pem")],
                   check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    with open(os.path.join(ROOT, "sa8.pem"), encoding="utf-8") as handle:
        private_key8 = handle.read()
    with open(os.path.join(ROOT, "fcm-service-account.json"), "w", encoding="utf-8") as handle:
        json.dump({
            "type": "service_account",
            "project_id": PROJECT,
            "private_key_id": "kid-1",
            "private_key": private_key8,
            "client_email": "notify@test-project.iam.gserviceaccount.com",
            "token_uri": GOOG + "/token",
        }, handle)

    stub = http.server.ThreadingHTTPServer(("127.0.0.1", GOOG_PORT), GoogleStub)
    threading.Thread(target=stub.serve_forever, daemon=True).start()

    write_config()
    env_extra = {
        "RAFIQ_FIREBASE_CERTS_URL": "file://" + os.path.join(ROOT, "certs.json"),
        "RAFIQ_FIRESTORE_BASE": GOOG,
        "RAFIQ_OAUTH_BASE": GOOG,
        "RAFIQ_FCM_BASE": GOOG,
        "RAFIQ_FCM_KEY_FILE": os.path.join(ROOT, "fcm-service-account.json"),
        "RAFIQ_IDENTITY_BASE": GOOG,
    }
    proc = start_server(env_extra)
    try:
        sup_token = make_id_token(SUPERVISOR)
        stu_token = make_id_token(STUDENT)
        other_token = make_id_token(OTHER)

        # ---------- 1) التظبيط ----------
        status, body = jcall("GET", "/notify/status")
        check("1) /notify/status: متظبط والمشروع من الملف",
              status == 200 and body.get("configured") is True and body.get("project_id") == PROJECT,
              (status, body.get("error")))
        check("2) مش بيسرّب المفتاح نفسه",
              "private_key" not in json.dumps(body), "ok")

        # ---------- 2) التوقيع ----------
        status, body = jcall("POST", "/notify", {"event": "join_request", "cohort": "c1"},
                             token=None, bearer=stu_token)
        check("3) join_request من طالب عنده طلب PENDING = 200",
              status == 200 and body.get("ok") is True, (status, body.get("error")))
        check("4) جوجل قبلت توقيع الـJWT (RS256 بـPython القياسي)",
              bool(OAUTH_HITS) and all(hit[0] for hit in OAUTH_HITS), OAUTH_HITS[:2])
        check("5) السكوبس فيها messaging وdatastore",
              any("firebase.messaging" in hit[1] and "datastore" in hit[1] for hit in OAUTH_HITS), OAUTH_HITS)
        check("6) الإشعار راح للمشرف بس (توكنه)",
              len(SENT) == 1 and SENT[0]["token"] == "tok-sup", [item["token"] for item in SENT])
        check("7) نص الإشعار فيه اسم الطالب واسم الدفعة",
              "أحمد محمود" in (SENT[0]["body"] or "") and "الثالث الثانوي" in (SENT[0]["body"] or ""),
              SENT[0]["body"])
        check("8) البيانات فيها route وbatchId وقناة الأندرويد الصح",
              SENT[0]["data"].get("route") == "dofaati" and SENT[0]["data"].get("batchId") == "c1"
              and SENT[0]["channel"] == "mutaalim_push_v1", SENT[0]["data"])

        # ---------- 3) الصلاحيات ----------
        status, body = jcall("POST", "/notify", {"event": "join_request", "cohort": "c1"},
                             token=None, bearer=other_token)
        check("9) join_request من حد مالوش طلب = 404", status == 404, (status, body.get("error")))

        status, body = jcall("POST", "/notify",
                             {"event": "join_approved", "cohort": "c1", "to_uid": STUDENT},
                             token=None, bearer=stu_token)
        check("10) الطالب مايقدرش يبعت «تم القبول» = 403", status == 403, (status, body.get("error")))

        status, body = jcall("POST", "/notify",
                             {"event": "join_approved", "cohort": "c1", "to_uid": STUDENT},
                             token=None, bearer=sup_token)
        check("11) المشرف مايقدرش يبعت قبول والطلب لسه PENDING = 409",
              status == 409 and body.get("status") == "PENDING", (status, body.get("error")))

        DOCS["cohorts/c1/requests/" + STUDENT]["status"] = {"stringValue": "APPROVED"}
        SENT.clear()
        status, body = jcall("POST", "/notify",
                             {"event": "join_approved", "cohort": "c1", "to_uid": STUDENT},
                             token=None, bearer=sup_token)
        check("12) بعد ما الطلب اتقبل فعلًا: 200 وراح للطالب",
              status == 200 and body.get("sent") == 1
              and [item["token"] for item in SENT] == ["tok-stu"], (status, body))
        check("12b) الرد فيه message_id من جوجل (دليل القبول)",
              bool(body.get("message_ids")) and body["message_ids"][0].startswith("projects/"),
              body.get("message_ids"))
        check("13) نص القبول مكتوب من السيرفر مش من التطبيق",
              "تم قبولك" in (SENT[0]["title"] or ""), SENT[0]["title"])

        # ---------- 4) الإشعار الحر ----------
        status, body = jcall("POST", "/notify",
                             {"to_uid": SUPERVISOR, "title": "سؤال", "body": "فيه سؤال"},
                             token=None, bearer=stu_token)
        check("14) الطالب مايقدرش يبعت إشعار حر للمشرف = 403", status == 403, (status, body.get("error")))

        SENT.clear()
        status, body = jcall("POST", "/notify",
                             {"to_uid": STUDENT, "title": "تذكير", "body": "الحصة بكرة ٨"},
                             token=None, bearer=sup_token)
        check("15) المشرف يقدر يبعت لعضو في دفعته = 200",
              status == 200 and body.get("sent") == 1, (status, body.get("error")))

        status, body = jcall("POST", "/notify",
                             {"to_uid": OTHER, "title": "تذكير", "body": "خارج الدفعة"},
                             token=None, bearer=sup_token)
        check("16) المشرف مايقدرش يبعت لحد بره دفعته = 403", status == 403, (status, body.get("error")))

        status, body = jcall("POST", "/notify", {"to_uid": STUDENT, "title": "", "body": ""})
        check("17) title/body فاضيين = 400", status == 400, (status, body.get("error")))

        status, body = jcall("POST", "/notify", {"to_uid": STUDENT, "title": "t", "body": "b"}, token=None)
        check("18) من غير أي توثيق = 401", status == 401, status)

        # ---------- 5) التوكن الميت ----------
        DOCS["push_tokens/tok-dead"] = {"token": {"stringValue": "tok-dead"},
                                        "uid": {"stringValue": STUDENT}}
        SENT.clear()
        status, body = jcall("POST", "/notify",
                             {"to_uid": STUDENT, "title": "تذكير", "body": "رسالة لتوكنين"},
                             token=None, bearer=sup_token)
        check("19) توكن ميت (UNREGISTERED) بيتشال من Firestore",
              status == 200 and body.get("removed") == 1 and "push_tokens/tok-dead" not in DOCS,
              (body.get("removed"), list(DOCS.keys())))
        check("20) والتوكن الشغال التاني بيوصل عادي",
              body.get("sent") == 1 and body.get("failed") == 1, body)

        # ---------- 6) المراقب في الخلفية ----------
        DOCS["cohorts/c1/requests/" + OTHER] = {"userId": {"stringValue": OTHER},
                                                "displayName": {"stringValue": "سارة"},
                                                "status": {"stringValue": "PENDING"}}
        SENT.clear()
        status, body = jcall("POST", "/notify/watch", {}, token=None, bearer=sup_token)
        check("21) /notify/watch لقى الطلب الجديد وبعت للمشرف",
              status == 200 and body.get("new_requests") == 1
              and [item["token"] for item in SENT] == ["tok-sup"], (status, body))

        SENT.clear()
        status, body = jcall("POST", "/notify/watch", {}, token=None, bearer=sup_token)
        check("22) الدورة التانية مش بتبعت تاني (مفيش تكرار)",
              status == 200 and body.get("new_requests") == 0 and body.get("sent") == 0
              and not SENT, body)

        DOCS["cohorts/c1/requests/" + OTHER]["status"] = {"stringValue": "REJECTED"}
        SENT.clear()
        status, body = jcall("POST", "/notify/watch", {}, token=None, bearer=sup_token)
        check("23) تغيّر الحالة لـREJECTED → إشعار للطالب",
              status == 200 and body.get("decided") == 1
              and [item["token"] for item in SENT] == ["tok-other"], (status, body))

        SENT.clear()
        status, body = jcall("POST", "/notify/watch", {}, token=None, bearer=sup_token)
        check("24) بعد ما اتعالج ما بيرجعش تاني", body.get("decided") == 0 and not SENT, body)

        # ---------- 6ب) مسح دفعة كاملة ----------
        status, body = jcall("PUT", "/f/batches/c1/voice/a.ogg", raw=b"a" * 40)
        status, body = jcall("PUT", "/f/batches/c1/files/b.pdf", raw=b"b" * 60)
        check("24b) ملفين اترفعوا للدفعة", status == 200, body.get("error"))

        status, body = jcall("POST", "/batch/c1/purge", {"confirm": "delete"},
                             token=None, bearer=stu_token)
        check("24c) الطالب (مش صاحب الدفعة) مايقدرش يمسحها = 403",
              status == 403 and "صاحب الدفعة" in (body.get("error") or ""), (status, body.get("error")))

        status, body = jcall("POST", "/batch/c1/purge", {}, token=None, bearer=sup_token)
        check("24d) من غير confirm=delete = 400", status == 400, (status, body.get("error")))

        status, body = jcall("POST", "/batch/c1/purge", {"confirm": "delete", "dry_run": True},
                             token=None, bearer=sup_token)
        check("24e) dry_run بيعد من غير ما يمسح",
              status == 200 and body.get("files") == 2 and body.get("removed") is False, body)

        status, listing = jcall("GET", "/list?prefix=batches/c1/")
        check("24f) الملفات لسه موجودة بعد dry_run", len(listing or []) == 2, len(listing or []))

        status, body = jcall("POST", "/batch/c1/purge", {"confirm": "delete"},
                             token=None, bearer=sup_token)
        check("24g) صاحب الدفعة يمسح كل ملفاتها = 200",
              status == 200 and body.get("files") == 2 and body.get("bytes") == 100
              and body.get("removed") is True, body)

        status, listing = jcall("GET", "/list?prefix=batches/c1/")
        check("24h) مفيش ملف فاضل تحت batches/c1/", not listing, listing)

        status, body = jcall("POST", "/batch/c1/purge", {"confirm": "delete"},
                             token=None, bearer=sup_token)
        check("24i) المسح تاني idempotent", status == 200 and body.get("files") == 0, body)

        status, body = jcall("POST", "/batch/..%2F..%2Fetc/purge", {"confirm": "delete"},
                             token=None, bearer=sup_token)
        check("24j) معرّف دفعة فيه محاولة خروج مرفوض", status == 400, (status, body.get("error")))

        status, body = jcall("POST", "/batch/gone/purge", {"confirm": "delete"},
                             token=None, bearer=sup_token)
        check("24k) دفعة مش موجودة في Firestore = 403 برسالة واضحة",
              status == 403 and "Firestore" in (body.get("error") or ""), (status, body.get("error")))

        # ---------- 6و) إشعار رسالة جديدة في شات الدفعة ----------
        DOCS["cohorts/c1/messages/m1"] = {
            "cohortId": {"stringValue": "c1"},
            "senderUid": {"stringValue": STUDENT},
            "senderName": {"stringValue": "أحمد محمود"},
            "text": {"stringValue": "السلام عليكم يا شباب"},
            "attachmentType": {"stringValue": "NONE"},
            "createdAt": {"timestampValue": NOW_ISO},
        }
        SENT.clear()
        status, body = jcall("POST", "/notify",
                             {"event": "chat_message", "cohort": "c1", "message_id": "m1"},
                             token=None, bearer=stu_token)
        check("24i1) إشعار برسالة جديدة = 200 وراح للمشرف مش للمرسل",
              status == 200 and body.get("sent") == 1
              and [item["token"] for item in SENT] == ["tok-sup"], (status, body))

        check("24i2) الـpayload فيه cohort وmessageId ونوع المحتوى",
              SENT and SENT[0]["data"].get("messageId") == "m1"
              and SENT[0]["data"].get("batchId") == "c1"
              and SENT[0]["data"].get("type") == "chat_message"
              and SENT[0]["data"].get("kind") == "text"
              and SENT[0]["data"].get("route") == "dofaati", SENT[0]["data"] if SENT else None)

        check("24i3) نص الإشعار فيه اسم المرسل ونص الرسالة",
              SENT and "أحمد محمود" in (SENT[0]["title"] or "")
              and "السلام عليكم" in (SENT[0]["body"] or ""), SENT[0] if SENT else None)

        SENT.clear()
        status, body = jcall("POST", "/notify",
                             {"event": "chat_message", "cohort": "c1", "message_id": "m1"},
                             token=None, bearer=stu_token)
        check("24i4) نفس الرسالة تاني = duplicate ومفيش إرسال مكرر",
              status == 200 and body.get("duplicate") is True and not SENT, body)

        status, body = jcall("POST", "/notify",
                             {"event": "chat_message", "cohort": "c1", "message_id": "m1"},
                             token=None, bearer=other_token)
        check("24i5) حد مش المرسل مايقدرش يبعت إشعار عن الرسالة = 403", status == 403,
              (status, body.get("error")))

        DOCS["cohorts/c1/messages/m2"] = {
            "cohortId": {"stringValue": "c1"},
            "senderUid": {"stringValue": SUPERVISOR},
            "senderName": {"stringValue": "أ. محمد"},
            "text": {"stringValue": ""},
            "attachmentType": {"stringValue": "FILE"},
            "attachmentName": {"stringValue": "الواجب.pdf"},
            "createdAt": {"timestampValue": NOW_ISO},
        }
        SENT.clear()
        status, body = jcall("POST", "/notify",
                             {"event": "chat_message", "cohort": "c1", "message_id": "m2"},
                             token=None, bearer=sup_token)
        check("24i6) ملف جديد: الإشعار بيقول ملف باسمه وراح للطالب",
              status == 200 and body.get("sent") == 1
              and [item["token"] for item in SENT] == ["tok-stu"]
              and SENT[0]["data"].get("kind") == "file"
              and "الواجب.pdf" in (SENT[0]["body"] or ""), (body, SENT[0]["body"] if SENT else None))

        # المراقب في الخلفية بيلقط الرسايل كمان (من غير نداء التطبيق)
        jcall("POST", "/notify/watch", {})          # أول دورة = بتحدد نقطة البداية
        DOCS["cohorts/c1/messages/m3"] = {
            "cohortId": {"stringValue": "c1"},
            "senderUid": {"stringValue": STUDENT},
            "senderName": {"stringValue": "أحمد محمود"},
            "text": {"stringValue": "رسالة من غير نداء"},
            "attachmentType": {"stringValue": "NONE"},
            "createdAt": {"timestampValue": NOW_ISO},
        }
        SENT.clear()
        status, body = jcall("POST", "/notify/watch", {})
        check("24i7) المراقب بيلقط الرسالة لوحده من غير نداء التطبيق",
              status == 200 and body.get("chat_messages", 0) >= 1
              and any(item["token"] == "tok-sup" for item in SENT), (body, [i["token"] for i in SENT]))

        SENT.clear()
        status, body = jcall("POST", "/notify/watch", {})
        check("24i8) الدورة اللي بعدها مش بتكرر نفس الرسالة", not SENT, [i["token"] for i in SENT])

        # ---------- 6ز) جلسة من غير دفعات معلنة: العضوية بتتحقق من Firestore ----------
        with open(os.path.join(ROOT, "session.secret"), "rb") as handle:
            secret = handle.read().strip()

        def craft(uid, cohorts, ttl=600):
            payload = "|".join(["v1", uid, str(int(time.time()) + ttl), ",".join(cohorts)])
            sig = hmac.new(secret, payload.encode(), hashlib.sha256).hexdigest()
            return "s1." + b64url(payload.encode()) + "." + sig

        stu_session = craft(STUDENT, [])       # زي التطبيق: بيعمل جلسة بقايمة فاضية
        status, body = jcall("PUT", "/f/batches/c1/voice/n.ogg", raw=b"a" * 64,
                             token=None, bearer=stu_session)
        check("24j1) جلسة بقايمة دفعات فاضية: العضو يقدر يرفع (العضوية من Firestore)",
              status == 200, (status, body))

        status, body = jcall("PUT", "/f/batches/cX/voice/n.ogg", raw=b"a" * 64,
                             token=None, bearer=stu_session)
        check("24j2) نفس الجلسة على دفعة مش عضو فيها = 403", status == 403, (status, body))

        status, body = jcall("PUT", "/f/batches/c1/voice/n2.ogg", raw=b"a" * 64,
                             token=None, bearer=craft(OTHER, []))
        check("24j3) حد مش عضو = 403 حتى بجلسة سليمة", status == 403, (status, body))

        status, payload = call("GET", "/f/batches/c1/voice/n.ogg", token=None, bearer=stu_session)
        check("24j4) نفس الجلسة تنزّل الملف اللي رفعه", status == 200, status)

        # ---------- 6ح) إشعار مكالمة جاية (الرنين والتطبيق مقفول) ----------
        SENT.clear()
        status, body = jcall("POST", "/call/start",
                             {"room": "c1", "to": STUDENT, "sender": SUPERVISOR})
        call_id = body.get("call_id")
        check("24k1) بدء مكالمة = 200", status == 200 and isinstance(call_id, int), (status, body))

        pushed = []
        for _ in range(40):                       # الإشعار بيتبعت في الخلفية بعد الرد
            pushed = [item for item in SENT if item["data"].get("type") == "call_ring"]
            if pushed:
                break
            time.sleep(0.05)
        check("24k2) إشعار مكالمة وصل للمستلم (مش للمتصل)",
              len(pushed) == 1 and pushed[0]["token"] == "tok-stu",
              [(item["token"], item["data"].get("type")) for item in SENT])

        check("24k3) بيانات الإشعار فيها callId وroom والاسم",
              pushed and pushed[0]["data"].get("callId") == str(call_id)
              and pushed[0]["data"].get("room") == "c1"
              and pushed[0]["data"].get("batchId") == "c1"
              and pushed[0]["data"].get("fromUid") == SUPERVISOR
              and pushed[0]["data"].get("fromName") == "أ. محمد",
              pushed[0]["data"] if pushed else None)

        check("24k4) العنوان فيه اسم المتصل + مفتاح الدمج + مدة قصيرة",
              pushed and pushed[0]["title"] == "مكالمة من أ. محمد"
              and pushed[0]["collapse_key"] == "call_%s" % call_id
              and pushed[0]["ttl"] == "60s" and pushed[0]["visible"] is True,
              pushed[0] if pushed else None)

        SENT.clear()
        status, body = jcall("POST", "/call/signal",
                             {"call_id": call_id, "sender": SUPERVISOR, "type": "hangup"})
        cancelled = []
        for _ in range(40):
            cancelled = [item for item in SENT if item["data"].get("type") == "call_cancel"]
            if cancelled:
                break
            time.sleep(0.05)
        check("24k5) قفل قبل الرد = إلغاء رنين للمستلم من غير إشعار ظاهر",
              status == 200 and len(cancelled) == 1
              and cancelled[0]["token"] == "tok-stu"
              and cancelled[0]["visible"] is False
              and cancelled[0]["collapse_key"] == "call_%s" % call_id,
              (status, [(item["token"], item["visible"], item["data"].get("type")) for item in SENT]))

        # ---------- 6ط) مكالمة جماعية: إشعار لكل الأعضاء ما عدا المايسترو ----------
        SENT.clear()
        status, body = jcall("POST", "/call/room/start",
                             {"room": "c1", "sender": SUPERVISOR})
        room_id = body.get("call_id")
        rings = []
        for _ in range(40):
            rings = [item for item in SENT if item["data"].get("type") == "call_ring"]
            if rings:
                break
            time.sleep(0.05)
        check("24k6) مكالمة جماعية = 200 والكل مدعو ما عدا المايسترو",
              status == 200 and body.get("ringing") == [STUDENT]
              and len(body.get("members") or []) == 2, (status, body.get("ringing")))

        check("24k7) إشعار المكالمة الجماعية فيه groupCall ومفتاح دمج مختلف",
              len(rings) == 1 and rings[0]["token"] == "tok-stu"
              and rings[0]["data"].get("groupCall") == "1"
              and rings[0]["data"].get("callId") == str(room_id)
              and rings[0]["data"].get("room") == "c1"
              and rings[0]["collapse_key"] == "call_g%s" % room_id,
              rings[0] if rings else None)

        SENT.clear()
        status, body = jcall("POST", "/call/room/leave",
                             {"call_id": room_id, "sender": SUPERVISOR})
        ends = []
        for _ in range(40):
            ends = [item for item in SENT if item["data"].get("type") == "call_cancel"]
            if ends:
                break
            time.sleep(0.05)
        check("24k8) خروج المايسترو = إلغاء رنين للباقي من غير إشعار ظاهر",
              status == 200 and body.get("closed") is True
              and len(ends) == 1 and ends[0]["token"] == "tok-stu"
              and ends[0]["visible"] is False
              and ends[0]["data"].get("groupCall") == "1",
              (status, [(item["token"], item["visible"]) for item in SENT]))

        # ---------- 6ي) بيانات الدفعات على السيرفر (المرحلة 1) ----------
        sup_session = craft(SUPERVISOR, [])
        other_session = craft(OTHER, [])
        with open(os.path.join(ROOT, "internal.secret"), encoding="utf-8") as handle:
            internal = handle.read().strip()
        DOCS.update({
        "cohorts/cb1": {"title": {"stringValue": "دفعة السيرفر"},
                        "creatorUid": {"stringValue": SUPERVISOR},
                        "educationalStage": {"stringValue": "ثانوي"},
                        "gradeYear": {"integerValue": "3"},
                        "visibility": {"stringValue": "PRIVATE"},
                        "approvalRequired": {"booleanValue": True},
                        "createdAt": {"timestampValue": "2026-12-20T10:00:00.000Z"},
                        "updatedAt": {"timestampValue": "2026-12-22T10:00:00.000Z"}},
        "cohorts/cb1/members/" + SUPERVISOR: {"userId": {"stringValue": SUPERVISOR},
                                              "displayName": {"stringValue": "أ. محمد"},
                                              "role": {"stringValue": "SUPERVISOR"},
                                              "joinedAt": {"timestampValue": "2026-12-20T10:00:00.000Z"}},
        "cohorts/cb1/members/" + STUDENT: {"userId": {"stringValue": STUDENT},
                                           "displayName": {"stringValue": "أحمد محمود"},
                                           "role": {"stringValue": "STUDENT"},
                                           "joinedAt": {"timestampValue": "2026-12-21T10:00:00.000Z"}},
        "cohorts/cb1/requests/" + OTHER: {"userId": {"stringValue": OTHER},
                                          "displayName": {"stringValue": "طالب جديد"},
                                          "status": {"stringValue": "PENDING"},
                                          "requestedAt": {"timestampValue": "2026-12-22T09:00:00.000Z"}},
        "cohorts/cb1/messages/m-old1": {
            "cohortId": {"stringValue": "cb1"},
            "senderUid": {"stringValue": SUPERVISOR},
            "senderName": {"stringValue": "أ. محمد"},
            "senderInitial": {"stringValue": "أ"},
            "text": {"stringValue": "رسالة قديمة من فايربيز"},
            "attachmentType": {"stringValue": "NONE"},
            "reactions": {"mapValue": {"fields": {"👍": {"integerValue": "3"}}}},
            "createdAt": {"timestampValue": "2026-12-21T09:00:00.000Z"}},
        "cohorts/cb1/messages/m-old2": {
            "cohortId": {"stringValue": "cb1"},
            "senderUid": {"stringValue": STUDENT},
            "senderName": {"stringValue": "أحمد محمود"},
            "text": {"stringValue": "رد قديم"},
            "replyToId": {"stringValue": "m-old1"},
            "attachmentType": {"stringValue": "AUDIO"},
            "attachmentName": {"stringValue": "تسجيل قديم"},
            "attachmentUrl": {"stringValue": "https://x.ts.net/f/batches/cb1/voice/old.m4a"},
            "audioDurationSec": {"integerValue": "5"},
            "createdAt": {"timestampValue": "2026-12-21T09:05:00.000Z"}},
        "cohorts/cb1/members/uid-fsban": {"userId": {"stringValue": "uid-fsban"},
                                          "cohortId": {"stringValue": "cb1"},
                                          "displayName": {"stringValue": "محظور من فايربيز"},
                                          "role": {"stringValue": "STUDENT"}},
        "cohorts/cb1/bans/uid-fsban": {"reason": {"stringValue": "شغب"},
                                       "bannedBy": {"stringValue": SUPERVISOR},
                                       "bannedAt": {"timestampValue": "2026-12-22T08:00:00.000Z"}},
        "cohorts/cb2": {"title": {"stringValue": "دفعة تانية"},
                        "creatorUid": {"stringValue": OTHER},
                        "createdAt": {"timestampValue": "2026-12-19T10:00:00.000Z"},
                        "updatedAt": {"timestampValue": "2026-12-19T10:00:00.000Z"}},
        "cohorts/cb2/members/" + OTHER: {"userId": {"stringValue": OTHER},
                                         "role": {"stringValue": "SUPERVISOR"},
                                         "joinedAt": {"timestampValue": "2026-12-19T10:00:00.000Z"}},
        })

        status, body = jcall("GET", "/batch", token=None, bearer=stu_session)
        check("25a) /batch قبل الاستيراد = فاضي", status == 200 and body.get("count") == 0, body)

        status, body = jcall("POST", "/admin/import/firestore", {"dry_run": True}, internal=internal)
        check("25b) استيراد تجريبي بيعد من غير ما يكتب",
              status == 200 and body.get("cohorts", 0) >= 2 and body.get("members", 0) >= 3
              and body.get("requests", 0) >= 1 and body.get("dry_run") is True, body)

        status, body = jcall("GET", "/batch", token=None, bearer=stu_session)
        check("25c) الاستيراد التجريبي ماحفظش حاجة", body.get("count") == 0, body)

        status, body = jcall("POST", "/admin/import/firestore", {}, internal=internal)
        check("25d) الاستيراد الحقيقي كتب كل حاجة",
              status == 200 and body.get("cohorts", 0) >= 2 and body.get("members", 0) >= 3
              and body.get("requests", 0) >= 1 and body.get("dry_run") is False, body)

        status, body = jcall("GET", "/batch", token=None, bearer=stu_session)
        ids = [item["id"] for item in body.get("batches") or []]
        cb1 = [item for item in body.get("batches") or [] if item["id"] == "cb1"]
        check("25e) الطالب بيشوف دفعته ومش الدفعة التانية",
              status == 200 and cb1 and "cb2" not in ids
              and cb1[0]["role"] == "STUDENT", (status, ids))

        status, body = jcall("GET", "/batch/cb1", token=None, bearer=stu_session)
        check("25f) تفاصيل الدفعة للعضو: الدور والأعداد",
              status == 200 and body["me"]["role"] == "STUDENT"
              and body["me"]["canManage"] is False
              and body["counts"] == {"members": 2, "pending": 1}
              and body["cohort"]["title"] == "دفعة السيرفر", body)

        status, body = jcall("GET", "/batch/cb1", token=None, bearer=other_session)
        check("25g) دفعة مش بتاعته = 403 موحّد",
              status == 403 and "مش متاحة" in (body.get("error") or ""), (status, body.get("error")))

        status, body = jcall("GET", "/batch/cb1", token=None, bearer=sup_session)
        check("25h) صاحب الدفعة/المشرف: canManage = true",
              status == 200 and body["me"]["role"] in ("CREATOR", "SUPERVISOR")
              and body["me"]["canManage"] is True, body.get("me"))

        status, body = jcall("GET", "/batch/cb1/members", token=None, bearer=stu_session)
        roles = [item["role"] for item in body.get("members") or []]
        check("25i) قايمة الأعضاء بالأدوار (المشرف الأول)",
              status == 200 and body.get("count") == 2 and roles == ["SUPERVISOR", "STUDENT"]
              and body["members"][1]["displayName"] == "أحمد محمود", (roles, body.get("count")))

        status, body = jcall("GET", "/batch/cb1/members", token=None, bearer=other_session)
        check("25j) قايمة الأعضاء ممنوعة على غير العضو", status == 403, status)

        status, body = jcall("GET", "/batch")
        check("25k) من غير توكن مستخدم = 401", status == 401, status)

        status, body = jcall("POST", "/admin/import/firestore", {}, internal=internal)
        check("25l) الاستيراد تاني idempotent (مفيش تكرار)",
              status == 200 and body.get("members", 0) >= 3, body)
        status, body = jcall("GET", "/batch/cb1/members", token=None, bearer=stu_session)
        check("25m) لسه عضوين مش أكتر", body.get("count") == 2, body.get("count"))

        status, body = jcall("GET", "/batch/cb2", token=None, bearer=other_session)
        check("25n) صاحب الدفعة التانية بيشوفها (CREATOR)",
              status == 200 and body["me"]["role"] == "CREATOR", body.get("me"))

        # ---------- 6ك) المرحلة 2: العضوية والطلبات والحظر ----------
        newbie = "uid-new"
        newbie_session = craft(newbie, [])

        status, body = jcall("POST", "/batch/cb1/join", {}, token=None, bearer=stu_session)
        check("26a) عضو موجود لو حاول ينضم تاني = JOINED", status == 200
              and body.get("state") == "JOINED", body)

        status, body = jcall("POST", "/batch/cb1/join", {}, token=None, bearer=newbie_session)
        check("26b) حساب جديد = طلب PENDING",
              status == 200 and body.get("state") == "PENDING", body)

        status, body = jcall("POST", "/batch/cb1/join",
                             {"client_op_id": "op-join-1"}, token=None, bearer=newbie_session)
        check("26c) نفس client_op_id مايعملش طلب تاني",
              status == 200 and body.get("state") == "PENDING", body)

        status, body = jcall("GET", "/batch/cb1/requests", token=None, bearer=stu_session)
        check("26d) الطالب مايشوفش طلبات الانضمام = 403", status == 403, status)

        status, body = jcall("GET", "/batch/cb1/requests", token=None, bearer=sup_session)
        uids = [item["uid"] for item in body.get("requests") or []]
        check("26e) المشرف بيشوف الطلبات المعلقة", status == 200 and newbie in uids,
              (status, uids))

        status, body = jcall("POST", "/batch/cb1/requests/" + newbie, {"action": "approve"},
                             token=None, bearer=stu_session)
        check("26f) الطالب مايقبلش طلبات = 403", status == 403, status)

        status, body = jcall("POST", "/batch/cb1/requests/" + newbie, {"action": "approve"},
                             token=None, bearer=sup_session)
        check("26g) قبول الطلب = APPROVED + عضوية جديدة",
              status == 200 and body.get("status") == "APPROVED"
              and (body.get("member") or {}).get("role") == "STUDENT", body)

        status, body = jcall("GET", "/batch/cb1/members", token=None, bearer=sup_session)
        check("26h) العضو الجديد بقى في القايمة", body.get("count") == 3, body.get("count"))
        check("26h2) /members بيرجّع cohort كـobject (زي ما التطبيق بيقرا) وفيه id",
              isinstance(body.get("cohort"), dict) and (body.get("cohort") or {}).get("id") == "cb1"
              and all(isinstance(m.get("gradeYear"), str) for m in body.get("members") or []),
              type(body.get("cohort")).__name__)

        status, body = jcall("POST", "/batch/cb1/requests/" + newbie, {"action": "reject"},
                             token=None, bearer=sup_session)
        check("26i) الطلب المتقرر مايتقررش تاني = 409", status == 409, (status, body.get("status")))

        status, body = jcall("PATCH", "/batch/cb1/members/" + newbie, {"role": "SUPERVISOR"},
                             token=None, bearer=sup_session)
        check("26j) ترقية عضو لمشرف", status == 200
              and (body.get("member") or {}).get("role") == "SUPERVISOR", body)

        status, body = jcall("PATCH", "/batch/cb1/members/" + SUPERVISOR, {"role": "STUDENT"},
                             token=None, bearer=sup_session)
        check("26k) دور صاحب الدفعة مايتغيّرش = 409", status == 409, status)

        status, body = jcall("PATCH", "/batch/cb1/members/" + STUDENT,
                             {"role": "SUPERVISOR", "rev": 1}, token=None, bearer=sup_session)
        check("26l) rev قديم = 409", status == 409, (status, body.get("rev")))

        status, body = jcall("DELETE", "/batch/cb1/members/" + SUPERVISOR,
                             token=None, bearer=stu_session)
        check("26m) عضو عادي مايشيلش عضو تاني = 403", status == 403, status)

        status, body = jcall("DELETE", "/batch/cb1/members/" + newbie, token=None, bearer=newbie_session)
        check("26n) العضو يقدر ينسحب", status == 200 and body.get("removed") == newbie, body)

        status, body = jcall("POST", "/admin/bans?uid=" + newbie, {"reason": "اختبار"},
                             internal=internal)
        check("26o) الحظر من الأدمن", status == 200 and body.get("banned") is True, body)

        status, body = jcall("GET", "/bans/me", token=None, bearer=newbie_session)
        check("26p) المحظور بيشوف إنه محظور", status == 200 and body.get("banned") is True, body)

        status, body = jcall("POST", "/batch/cb1/join", {}, token=None, bearer=newbie_session)
        check("26q) المحظور ماينضمش = 403", status == 403, (status, body.get("error")))

        status, body = jcall("DELETE", "/admin/bans?uid=" + newbie, internal=internal)
        check("26r) رفع الحظر", status == 200 and body.get("banned") is False, body)

        status, body = jcall("GET", "/batch/cb1/permissions", token=None, bearer=stu_session)
        check("26s) الصلاحيات للطالب: يبعت ومش بيدير",
              status == 200 and body.get("canSend") is True
              and body.get("canManage") is False, body)

        status, body = jcall("GET", "/batch/cb1/events/poll?since=0&wait=1",
                             token=None, bearer=sup_session)
        kinds = [item["kind"] for item in body.get("events") or []]
        check("26t) long-poll بيرجّع الأحداث اللي حصلت",
              status == 200 and "request_new" in kinds and "request_approved" in kinds,
              (status, kinds))
        cursor = body.get("last_id")
        status, body = jcall("GET", "/batch/cb1/events/poll?since=%d&wait=0" % (cursor or 0),
                             token=None, bearer=sup_session)
        check("26u) الكورسور بيمنع التكرار", status == 200 and not body.get("events"),
              body.get("events"))

        # ---------- 6ل) المرحلة ٤: شات الدفعة على السيرفر ----------
        jcall("PATCH", "/batch/cb1", {"uploadPermission": "ALL"}, token=None, bearer=sup_session)
        status, body = jcall("POST", "/batch/cb1/messages",
                             {"text": "أول رسالة", "client_id": "chat-op-1",
                              "senderName": "أحمد محمود"},
                             token=None, bearer=stu_session)
        first = body.get("message") or {}
        chat_first_id = body.get("id")
        check("27a) إرسال رسالة نصية = 200 بشكل CloudCohortMessage",
              status == 200 and first.get("senderUid") == STUDENT
              and first.get("text") == "أول رسالة"
              and first.get("attachmentType") == "NONE"
              and first.get("senderInitial") == "أ"
              and (first.get("createdAt") or 0) > 0, (status, first))

        status, body = jcall("POST", "/batch/cb1/messages",
                             {"text": "أول رسالة", "client_id": "chat-op-1"},
                             token=None, bearer=stu_session)
        check("27b) نفس client_id مايعملش رسالة تانية",
              status == 200 and body.get("duplicate") is True
              and body.get("id") == chat_first_id, (status, body.get("id")))

        status, body = jcall("POST", "/batch/cb1/messages", {"text": "   "},
                             token=None, bearer=stu_session)
        check("27c) رسالة فاضية = 400", status == 400, (status, body.get("error")))

        status, body = jcall("POST", "/batch/cb1/messages", {"text": "هاي"},
                             token=None, bearer=other_session)
        check("27d) غير العضو مايبعتش = 403", status == 403, (status, body.get("error")))

        status, body = jcall("GET", "/batch/cb1/messages", token=None, bearer=stu_session)
        ids = [item["id"] for item in body.get("messages") or []]
        check("27e) قراية الرسايل + me.canSend",
              status == 200 and chat_first_id in ids
              and (body.get("me") or {}).get("canSend") is True, (status, ids))

        status, body = jcall("PUT", "/f/batches/cb1/voice/v1.m4a", raw=b"v" * 128,
                             token=None, bearer=stu_session)
        check("27f1) رفع تسجيل صوتي على السيرفر", status == 200, (status, body))

        status, body = jcall("POST", "/batch/cb1/messages",
                             {"attachmentType": "AUDIO",
                              "attachmentPath": "batches/cb1/voice/v1.m4a",
                              "attachmentName": "تسجيل صوتي",
                              "attachmentMime": "audio/mp4",
                              "audioDurationSec": 7, "client_id": "chat-op-voice"},
                             token=None, bearer=stu_session)
        voice = body.get("message") or {}
        check("27f2) رسالة صوتية: النوع والمدة والحجم والرابط",
              status == 200 and voice.get("attachmentType") == "AUDIO"
              and voice.get("audioDurationSec") == 7
              and voice.get("attachmentSize") == 128
              and bool(voice.get("attachmentUrl"))
              and voice.get("attachmentName") == "تسجيل صوتي", (status, voice))

        status, body = jcall("POST", "/batch/cb1/messages",
                             {"attachmentType": "IMAGE",
                              "attachmentPath": "batches/cb2/x.jpg"},
                             token=None, bearer=stu_session)
        check("27g) مرفق من دفعة تانية = 400", status == 400, (status, body.get("error")))

        status, body = jcall("POST", "/batch/cb1/messages",
                             {"attachmentType": "FILE",
                              "attachmentPath": "batches/cb1/file/missing.pdf"},
                             token=None, bearer=stu_session)
        check("27h) مرفق مش مرفوع = 400", status == 400, (status, body.get("error")))

        status, body = jcall("POST", "/batch/cb1/messages",
                             {"text": "رد على الأولى", "replyToId": chat_first_id,
                              "client_id": "chat-op-reply"},
                             token=None, bearer=sup_session)
        reply = body.get("message") or {}
        check("27i) الرد بيرجّع معاينة الرسالة الأصلية",
              status == 200 and reply.get("replyToId") == chat_first_id
              and reply.get("replyToPreview") == "أول رسالة", (status, reply))

        status, body = jcall("POST", "/batch/cb1/messages/" + chat_first_id + "/react",
                             {"emoji": "👍"}, token=None, bearer=stu_session)
        check("27j) رياكشن = عدد ١ وmyReaction",
              status == 200 and body.get("reactions") == {"👍": 1}
              and body.get("myReaction") == "👍", (status, body))

        status, body = jcall("POST", "/batch/cb1/messages/" + chat_first_id + "/react",
                             {"emoji": "👍"}, token=None, bearer=stu_session)
        check("27k) نفس الإيموجي تاني = إزالة",
              status == 200 and body.get("reactions") == {}
              and body.get("myReaction") == "", (status, body))

        status, body = jcall("POST", "/batch/cb1/messages/" + chat_first_id + "/react",
                             {"emoji": "❤"}, token=None, bearer=sup_session)
        status2, body2 = jcall("GET", "/batch/cb1/messages", token=None, bearer=stu_session)
        mine = [m for m in body2.get("messages") or [] if m["id"] == chat_first_id]
        check("27l) رياكشن المشرف بيبان للطالب",
              status == 200 and mine and mine[0]["reactions"] == {"❤": 1},
              (status, mine[0]["reactions"] if mine else None))

        status, body = jcall("DELETE", "/batch/cb1/messages/" + str(reply.get("id")),
                             token=None, bearer=stu_session)
        check("27m) الطالب مايمسحش رسالة غيره = 403", status == 403, (status, body.get("error")))

        status, body = jcall("DELETE", "/batch/cb1/messages/" + chat_first_id,
                             token=None, bearer=stu_session)
        check("27n) صاحب الرسالة يمسحها (مسح ناعم)", status == 200, (status, body))

        status, body = jcall("GET", "/batch/cb1/messages", token=None, bearer=stu_session)
        gone = [m for m in body.get("messages") or [] if m["id"] == chat_first_id]
        check("27n2) الرسالة الممسوحة بتفضل في القايمة بنص فاضي",
              gone and gone[0]["deleted"] is True and gone[0]["text"] == "",
              gone[0] if gone else None)

        started = time.time()
        status, body = jcall("GET", "/batch/cb1/messages/poll?since_id=%s&since_updated=%s&wait=1"
                             % (body.get("last_id"), body.get("last_updated")),
                             token=None, bearer=stu_session)
        elapsed = time.time() - started
        check("27o) long-poll بيستنى ومايرجعش حاجة لو مفيش جديد",
              status == 200 and not body.get("messages") and elapsed >= 0.9,
              (status, round(elapsed, 2)))

        last_id = body.get("last_id")
        last_updated = body.get("last_updated")
        jcall("POST", "/batch/cb1/messages", {"text": "رسالة جديدة", "client_id": "chat-op-new"},
              token=None, bearer=sup_session)
        status, body = jcall("GET", "/batch/cb1/messages/poll?since_id=%s&since_updated=%s&wait=5"
                             % (last_id, last_updated), token=None, bearer=stu_session)
        texts = [m.get("text") for m in body.get("messages") or []]
        check("27p) long-poll بيرجّع الرسالة الجديدة فورًا",
              status == 200 and "رسالة جديدة" in texts, (status, texts))

        old_id = reply.get("id")
        jcall("POST", "/batch/cb1/messages/" + str(old_id) + "/react", {"emoji": "😀"},
              token=None, bearer=stu_session)
        status, body = jcall("GET", "/batch/cb1/messages/poll?since_id=%s&since_updated=%s&wait=5"
                             % (body.get("last_id"), body.get("last_updated")),
                             token=None, bearer=sup_session)
        changed = [m for m in body.get("messages") or [] if m["id"] == str(old_id)]
        check("27q) poll بيجيب الرياكشن على رسالة قديمة",
              status == 200 and changed and changed[0]["reactions"] == {"😀": 1},
              (status, changed[0]["reactions"] if changed else None))

        status, body = jcall("GET", "/batch/cb1/messages/poll?wait=0", token=None, bearer=stu_session)
        check("27r) أول poll من غير كورسور = آخر ٥٠ رسالة + initial",
              status == 200 and body.get("initial") is True and body.get("count") >= 2,
              (status, body.get("count")))

        jcall("POST", "/admin/bans?uid=" + STUDENT, {"reason": "اختبار شات"}, internal=internal)
        status, body = jcall("POST", "/batch/cb1/messages", {"text": "وأنا محظور"},
                             token=None, bearer=stu_session)
        check("27s) المحظور مايبعتش في الشات = 403", status == 403, (status, body.get("error")))
        jcall("DELETE", "/admin/bans?uid=" + STUDENT, internal=internal)

        status, body = jcall("GET", "/batch/cb2/messages", token=None, bearer=sup_session)
        check("27t1) عضو cb1 مايقراش شات cb2 = 403", status == 403, (status, body.get("error")))
        status, body = jcall("GET", "/batch/cb2/messages", token=None, bearer=other_session)
        other_ids = [m["id"] for m in body.get("messages") or []]
        check("27t2) صاحب cb2 بيقرا شاتها ومش شايف رسايل cb1",
              status == 200 and not other_ids, (status, other_ids))

        # جلسة جديدة من غير Firestore خالص: العضوية من الداتابيز المحلية
        saved_docs = {key: DOCS.pop(key) for key in list(DOCS) if key.startswith("cohorts/cb1")}
        try:
            status, body = jcall("POST", "/auth/session", {"cohorts": ["cb1", "cb-ghost"]},
                                 token=None, bearer=make_id_token(STUDENT))
            cohorts = body.get("cohorts") or []
            check("27u) /auth/session بيعتمد على العضوية المحلية (Firestore مقفول لـcb1)",
                  status == 200 and "cb1" in cohorts and "cb-ghost" not in cohorts,
                  (status, cohorts))

            status, body = jcall("PUT", "/f/batches/cb1/voice/v2.m4a", raw=b"w" * 32,
                                 token=None, bearer=body.get("session"))
            check("27u2) الجلسة دي بترفع ملف في الدفعة (من غير Firestore)",
                  status == 200, (status, body))
        finally:
            DOCS.update(saved_docs)

        # ---------- 6م) استيراد شات فايربيز القديم ----------
        status, body = jcall("GET", "/batch/cb1/messages?limit=100", token=None, bearer=sup_session)
        items = body.get("messages") or []
        old_text = [m for m in items if m.get("text") == "رسالة قديمة من فايربيز"]
        check("28a) الرسالة القديمة اتنقلت بالنص واسم المرسل",
              status == 200 and old_text and old_text[0]["senderName"] == "أ. محمد"
              and old_text[0]["senderUid"] == SUPERVISOR, (status, len(items)))

        check("28b) الرياكشنز القديمة اتنقلت بأعدادها",
              old_text and old_text[0]["reactions"] == {"👍": 3},
              old_text[0]["reactions"] if old_text else None)

        old_reply = [m for m in items if m.get("text") == "رد قديم"]
        check("28c) الرد القديم اتربط بالرسالة الأصلية",
              old_reply and old_reply[0]["replyToPreview"] == "رسالة قديمة من فايربيز"
              and old_reply[0]["replyToId"] == (old_text[0]["id"] if old_text else None),
              (old_reply[0]["replyToId"], old_reply[0]["replyToPreview"]) if old_reply else None)

        check("28d) التسجيل الصوتي القديم بالنوع والمدة والمسار",
              old_reply and old_reply[0]["attachmentType"] == "AUDIO"
              and old_reply[0]["audioDurationSec"] == 5
              and old_reply[0]["attachmentPath"] == "batches/cb1/voice/old.m4a"
              and "/f/batches/cb1/voice/old.m4a" in (old_reply[0]["attachmentUrl"] or ""),
              old_reply[0] if old_reply else None)

        before = len(items)
        status, body = jcall("POST", "/admin/import/firestore", {}, internal=internal)
        status2, body2 = jcall("GET", "/batch/cb1/messages?limit=100", token=None, bearer=sup_session)
        check("28e) استيراد تاني مايعملش نسخ مكررة",
              status == 200 and body.get("messages") == 0
              and len(body2.get("messages") or []) == before,
              (body.get("messages"), before, len(body2.get("messages") or [])))

        # ---------- 6س) حالة طلبي أنا لغير الأعضاء ----------
        stranger = craft("uid-stranger", [])
        status, body = jcall("GET", "/batch/cb1/request/me", token=None, bearer=stranger)
        check("30a) حساب مالوش طلب = NONE ومن غير عنوان الدفعة",
              status == 200 and body.get("state") == "NONE"
              and (body.get("cohortInfo") or {}).get("title") is None, (status, body))

        pending_user = craft("uid-pending", [])
        jcall("POST", "/batch/cb1/join", {}, token=None, bearer=pending_user)
        status, body = jcall("GET", "/batch/cb1/request/me", token=None, bearer=pending_user)
        check("30b) صاحب طلب معلق بيشوف PENDING والعنوان",
              status == 200 and body.get("state") == "PENDING"
              and (body.get("request") or {}).get("status") == "PENDING"
              and (body.get("cohortInfo") or {}).get("title") == "دفعة السيرفر", (status, body))

        status, body = jcall("GET", "/batch/cb1/request/me", token=None, bearer=newbie_session)
        check("30b2) مقبول بس مش عضو (انسحب بعد القبول) = APPROVED من غير عضو",
              status == 200 and body.get("state") == "APPROVED"
              and body.get("member") is None, (status, body.get("state")))

        status, body = jcall("GET", "/batch/cb1/request/me", token=None, bearer=sup_session)
        check("30c) العضو بيشوف MEMBER", status == 200 and body.get("state") == "MEMBER"
              and (body.get("me") or {}).get("role") == "CREATOR", (status, body))

        status, body = jcall("GET", "/batch/cb1/request/me", token=None)
        check("30d) من غير توثيق = 401", status == 401, status)

        # long-poll: بيستنى وهو PENDING، وبيرجع فورًا أول ما يتقبل
        late = craft("uid-waiter", [])
        jcall("POST", "/batch/cb1/join", {}, token=None, bearer=late)
        started = time.time()
        import threading as _th
        def _approve():
            time.sleep(1.0)
            jcall("POST", "/batch/cb1/requests/uid-waiter", {"action": "approve"},
                  token=None, bearer=sup_session)
        _th.Thread(target=_approve, daemon=True).start()
        status, body = jcall("GET", "/batch/cb1/request/me?wait=8", token=None, bearer=late)
        elapsed = time.time() - started
        check("30e) long-poll بيرجع أول ما الطلب يتقبل",
              status == 200 and body.get("state") == "MEMBER" and elapsed < 5,
              (status, body.get("state"), round(elapsed, 2)))

        # الرفض
        rejected = craft("uid-rejected", [])
        jcall("POST", "/batch/cb1/join", {}, token=None, bearer=rejected)
        jcall("POST", "/batch/cb1/requests/uid-rejected", {"action": "reject"},
              token=None, bearer=sup_session)
        status, body = jcall("GET", "/batch/cb1/request/me", token=None, bearer=rejected)
        check("30f) المرفوض بيشوف REJECTED", status == 200 and body.get("state") == "REJECTED",
              (status, body.get("state")))

        jcall("POST", "/admin/bans?uid=uid-rejected", {"reason": "اختبار"}, internal=internal)
        status, body = jcall("GET", "/batch/cb1/request/me", token=None, bearer=rejected)
        check("30g) المحظور بيشوف BANNED", status == 200 and body.get("state") == "BANNED",
              (status, body.get("state")))
        jcall("DELETE", "/admin/bans?uid=uid-rejected", internal=internal)

        status, body = jcall("GET", "/batch/ghost/request/me", token=None, bearer=late)
        check("30h) دفعة مش موجودة = 403 موحّد", status == 403, (status, body.get("error")))

        # ---------- 6ف) البحث بالاسم/الكود + إنشاء دفعة + انضمام بالكود ----------
        status, body = jcall("POST", "/batch",
                             {"title": "دفعة البحث", "educationalStage": "ثانوي",
                              "gradeYear": "الصف الثالث الثانوي",
                              "approvalRequired": True,
                              "subjectNames": ["فيزياء", "كيمياء"]},
                             token=None, bearer=sup_session)
        created = body.get("cohort") or {}
        new_id = body.get("id")
        new_code = body.get("code") or ""
        check("33a) إنشاء دفعة: معرّف وكود ٨ أرقام وصاحبها CREATOR",
              status == 200 and new_id and len(new_code) == 8 and new_code.isdigit()
              and created.get("role") == "CREATOR"
              and created.get("gradeYear") == "الصف الثالث الثانوي"
              and created.get("subjectNames") == ["فيزياء", "كيمياء"],
              (status, body.get("error"), new_code, created.get("gradeYear")))

        status, body = jcall("GET", "/batch", token=None, bearer=sup_session)
        mine = [item for item in body.get("batches") or [] if item["id"] == new_id]
        check("33b) الدفعة الجديدة ظاهرة في قايمة صاحبها", status == 200 and mine, new_id)

        status, body = jcall("GET", "/batch/search?q=" + urllib.parse.quote("دفعة البحث"),
                             token=None, bearer=other_session)
        hits = body.get("batches") or []
        hit = hits[0] if hits else {}
        check("33c) غير عضو يلاقيها بالبحث بالاسم",
              status == 200 and hit.get("id") == new_id, (status, [h.get("id") for h in hits]))
        check("33d) نتيجة البحث مابتسرّبش كود ولا عدد أعضاء ولا تعليق",
              "code" not in hit and "studentsCount" not in hit and "pinnedNotice" not in hit,
              sorted(hit.keys()))
        check("33e) ولسه فيه الاسم والمرحلة والصف",
              hit.get("title") == "دفعة البحث" and hit.get("gradeYear") == "الصف الثالث الثانوي",
              hit.get("title"))

        status, body = jcall("GET", "/batch/search?q=" + new_code, token=None, bearer=other_session)
        by_code = (body.get("batches") or [{}])[0]
        check("33f) البحث بالكود الثمانية بيرجّع الدفعة", status == 200 and by_code.get("id") == new_id,
              (status, by_code.get("id")))

        status, body = jcall("POST", "/batch/join-by-code", {"code": new_code},
                             token=None, bearer=other_session)
        check("33g) انضمام بالكود = طلب معلق (الدفعة بتوافق)",
              status == 200 and body.get("state") == "PENDING"
              and body.get("cohort") == new_id, (status, body.get("state")))

        status, body = jcall("POST", "/batch/join-by-code", {"code": "00000000"},
                             token=None, bearer=other_session)
        check("33h) كود غلط = 404", status == 404, (status, body.get("error")))

        status, body = jcall("POST", "/batch/join-by-code", {"code": "123"},
                             token=None, bearer=other_session)
        check("33i) كود مش ٨ أرقام = 400", status == 400, (status, body.get("error")))

        status, body = jcall("GET", "/batch/search?q=", token=None, bearer=other_session)
        check("33j) بحث فاضي = صفر نتائج", status == 200 and body.get("count") == 0, status)

        status, body = jcall("GET", "/batch/search?q=%25", token=None, bearer=other_session)
        check("33k) علامة % مش بتتفسّر كـwildcard",
              status == 200 and body.get("count") == 0, (status, body.get("count")))

        status, body = jcall("GET", "/batch/" + new_id, token=None, bearer=sup_session)
        check("33l) الدفعة الجديدة بتتفتح لصاحبها",
              status == 200 and (body.get("cohort") or {}).get("code") == new_code, status)

        status, body = jcall("PATCH", "/batch/" + new_id,
                             {"pinnedNotice": "الامتحان يوم الأحد"}, token=None, bearer=sup_session)
        check("33m) المشرف يعدّل التعليق المثبّت",
              status == 200 and (body.get("cohort") or {}).get("pinnedNotice") == "الامتحان يوم الأحد",
              (status, body.get("error")))

        status, body = jcall("PATCH", "/batch/" + new_id,
                             {"pinnedNotice": "محاولة طالب"}, token=None, bearer=other_session)
        check("33n) الطالب مايعدّلش الدفعة = 403", status == 403, (status, body.get("error")))

        status, body = jcall("PATCH", "/batch/" + new_id,
                             {"title": "اسم جديد", "rev": 1}, token=None, bearer=sup_session)
        check("33o) تعديل بـrev قديم = 409", status == 409, (status, body.get("error")))

        status, body = jcall("GET", "/batch/" + new_id, token=None, bearer=sup_session)
        check("33p) التعليق المثبّت ظاهر لصاحب الدفعة",
              status == 200 and (body.get("cohort") or {}).get("pinnedNotice") == "الامتحان يوم الأحد",
              (body.get("cohort") or {}).get("pinnedNotice"))

        # ---------- 6ق) حظر عضو من الدفعة (مشرف) + صلاحية الرفع ----------
        banned_uid = "uid-banme"
        banned_session = craft(banned_uid, [])
        jcall("POST", "/batch/" + new_id + "/join", {"display_name": "طالب هيتحظر"},
              token=None, bearer=banned_session)
        jcall("POST", "/batch/" + new_id + "/requests/" + banned_uid, {"action": "approve"},
              token=None, bearer=sup_session)

        status, body = jcall("POST", "/batch/" + new_id + "/bans/" + banned_uid,
                             {"reason": "إزعاج"}, token=None, bearer=other_session)
        check("34a) غير المشرف مايحظرش = 403", status == 403, (status, body.get("error")))

        status, body = jcall("POST", "/batch/" + new_id + "/bans/" + banned_uid,
                             {"reason": "إزعاج"}, token=None, bearer=sup_session)
        check("34b) المشرف يحظر عضو", status == 200 and body.get("banned") is True, (status, body))

        status, body = jcall("GET", "/batch/" + new_id + "/members", token=None, bearer=sup_session)
        members_now = body.get("members") or []
        check("34c) المحظور طلع من الأعضاء وكل صف فيه banned",
              banned_uid not in [m["uid"] for m in members_now]
              and members_now and all("banned" in m for m in members_now),
              [(m["uid"], m.get("banned")) for m in members_now])

        status, body = jcall("POST", "/batch/" + new_id + "/join", {}, token=None, bearer=banned_session)
        check("34d) المحظور ماينضمش تاني = 403", status == 403, (status, body.get("error")))

        status, body = jcall("POST", "/batch/join-by-code", {"code": new_code},
                             token=None, bearer=banned_session)
        check("34e) ولا بالكود = 403", status == 403, (status, body.get("error")))

        status, body = jcall("GET", "/bans/me", token=None, bearer=banned_session)
        check("34f) /bans/me بيقول إنه محظور", status == 200 and body.get("banned") is True, body)

        status, body = jcall("GET", "/batch/" + new_id + "/bans", token=None, bearer=sup_session)
        check("34g) قايمة المحظورين فيها",
              status == 200 and [b["uid"] for b in body.get("bans") or []] == [banned_uid], body)

        status, body = jcall("DELETE", "/batch/" + new_id + "/bans/" + banned_uid,
                             token=None, bearer=sup_session)
        check("34h) رفع الحظر", status == 200 and body.get("banned") is False, body)

        status, body = jcall("POST", "/batch/" + new_id + "/join", {}, token=None, bearer=banned_session)
        check("34i) بعد رفع الحظر يقدر يطلب تاني",
              status == 200 and body.get("state") == "PENDING", (status, body.get("state")))

        # الحظر دفعة واحدة بس مش الحساب كله
        jcall("POST", "/batch/" + new_id + "/requests/" + banned_uid, {"action": "approve"},
              token=None, bearer=sup_session)
        status, body = jcall("POST", "/batch/" + new_id + "/bans/" + banned_uid, {}, token=None, bearer=sup_session)
        status2, body2 = jcall("GET", "/bans/me", token=None, bearer=stu_session)
        check("34j) حظر دفعة مايحظرش الحساب في دفعة تانية",
              status == 200 and body2.get("banned") is False, (status, body2))

        # صلاحية الرفع — الطالب لازم يبقى عضو الأول
        jcall("POST", "/batch/" + new_id + "/join", {}, token=None, bearer=stu_session)
        jcall("POST", "/batch/" + new_id + "/requests/" + STUDENT, {"action": "approve"},
              token=None, bearer=sup_session)
        status, body = jcall("GET", "/batch/" + new_id + "/permissions", token=None, bearer=stu_session)
        check("34k) الافتراضي: الطالب مايرفعش (ADMIN_ONLY)",
              status == 200 and body.get("canPostFiles") is False
              and body.get("uploadPermission") == "ADMIN_ONLY", body)

        status, body = jcall("PATCH", "/batch/" + new_id, {"uploadPermission": "ALL"},
                             token=None, bearer=sup_session)
        check("34l) المشرف يفتح الرفع للكل",
              status == 200 and (body.get("cohort") or {}).get("uploadPermission") == "ALL",
              (status, body.get("error")))

        status, body = jcall("GET", "/batch/" + new_id + "/permissions", token=None, bearer=stu_session)
        check("34m) بعد الفتح الطالب يقدر يرفع", status == 200 and body.get("canPostFiles") is True, body)

        status, body = jcall("PATCH", "/batch/" + new_id, {"uploadPermission": "WHATEVER"},
                             token=None, bearer=sup_session)
        check("34n) قيمة غلط = 400", status == 400, (status, body.get("error")))

        status, body = jcall("PATCH", "/batch/" + new_id, {"uploadPermission": "ADMIN_ONLY"},
                             token=None, bearer=sup_session)
        jcall("PUT", "/f/batches/" + new_id + "/voice/blocked.m4a", raw=b"q" * 16,
              token=None, bearer=stu_session)
        status, body = jcall("POST", "/batch/" + new_id + "/messages",
                             {"attachmentType": "AUDIO",
                              "attachmentPath": "batches/" + new_id + "/voice/blocked.m4a"},
                             token=None, bearer=stu_session)
        check("34o) المرفق مرفوض للطالب لما الرفع مقفول = 403",
              status == 403, (status, body.get("error")))

        status, body = jcall("POST", "/batch/" + new_id + "/messages", {"text": "نص عادي مسموح"},
                             token=None, bearer=stu_session)
        check("34p) النص العادي لسه مسموح للطالب", status == 200, (status, body.get("error")))

        # ---------- 6ع) الطالب يقدر يكلّم عضو في دفعته ----------
        DOCS["cohorts/cb1/members/uid-late-import"] = {
            "userId": {"stringValue": "uid-late-import"},
            "cohortId": {"stringValue": "cb1"},
            "role": {"stringValue": "STUDENT"},
            "joinedAt": {"timestampValue": "2026-12-22T09:00:00.000Z"}}
        late_import = craft("uid-late-import", [])
        write_config(membership_check=True)
        try:
            status, body = jcall("POST", "/call/start",
                                 {"room": "cb1", "to": SUPERVISOR, "sender": STUDENT},
                                 token=None, bearer=stu_session)
            call_id = body.get("call_id")
            check("32a) الطالب يبدأ مكالمة لعضو في دفعته = 200",
                  status == 200 and call_id, (status, body.get("error")))
            if call_id:
                jcall("POST", "/call/signal", {"call_id": call_id, "sender": STUDENT,
                                               "type": "hangup", "payload": {}},
                      token=None, bearer=stu_session)

            status, body = jcall("POST", "/call/start",
                                 {"room": "cb1", "to": SUPERVISOR, "sender": "uid-nobody"},
                                 token=None, bearer=craft("uid-nobody", []))
            check("32b) غير العضو (مش في فايربيز ولا محليًا) = 403 «مش عضو في الدفعة دي»",
                  status == 403 and "مش عضو" in (body.get("error") or ""),
                  (status, body.get("error")))

            status, body = jcall("POST", "/call/start",
                                 {"room": "cb1", "to": SUPERVISOR, "sender": "uid-late-import"},
                                 token=None, bearer=late_import)
            late_call = body.get("call_id")
            check("32c) عضو في فايربيز ولسه مش مستورد محليًا بيقدر يبدأ مكالمة",
                  status == 200 and late_call, (status, body.get("error")))
            if late_call:
                jcall("POST", "/call/signal", {"call_id": late_call,
                                               "sender": "uid-late-import",
                                               "type": "hangup", "payload": {}},
                      token=None, bearer=late_import)

            status, body = jcall("POST", "/auth/session", {"cohorts": ["cb1"]},
                                 token=None, bearer=make_id_token("uid-late-import"))
            check("32d) ونفس العضو بيدخل الجلسة لحد ما الاستيراد يتم",
                  status == 200 and "cb1" in (body.get("cohorts") or []),
                  (status, body.get("cohorts")))
        finally:
            write_config()

        # ---------- 6ص) مسح الدفعة نهائيًا (DELETE /batch/<id>) ----------
        DOCS.update({
            "cohorts/cb3": {"title": {"stringValue": "دفعة هتتمسح"},
                            "creatorUid": {"stringValue": SUPERVISOR},
                            "approvalRequired": {"booleanValue": True},
                            "createdAt": {"timestampValue": "2026-12-20T10:00:00.000Z"}},
            "cohorts/cb3/members/" + SUPERVISOR: {"userId": {"stringValue": SUPERVISOR},
                                                  "role": {"stringValue": "SUPERVISOR"}},
            "cohorts/cb3/members/" + STUDENT: {"userId": {"stringValue": STUDENT},
                                               "role": {"stringValue": "STUDENT"}},
            "cohorts/cb3/messages/m3": {"cohortId": {"stringValue": "cb3"},
                                        "senderUid": {"stringValue": STUDENT},
                                        "senderName": {"stringValue": "أحمد محمود"},
                                        "text": {"stringValue": "رسالة قديمة في دفعة هتتمسح"},
                                        "attachmentType": {"stringValue": "NONE"},
                                        "createdAt": {"timestampValue": "2026-12-21T09:00:00.000Z"}},
        })
        status, body = jcall("POST", "/admin/import/firestore", {}, internal=internal)
        check("31a) دفعة تالتة اتستوردت للاختبار",
              status == 200 and body.get("cohorts", 0) >= 3, (status, body))

        jcall("PUT", "/f/batches/cb3/voice/gone.m4a", raw=b"z" * 64,
              token=None, bearer=sup_session)
        jcall("POST", "/batch/cb3/messages", {"text": "رسالة جديدة هتتمسح"},
              token=None, bearer=sup_session)

        status, body = jcall("DELETE", "/batch/cb3", {"confirm": "delete"},
                             token=None, bearer=stu_session)
        check("31b) عضو عادي مايمسحش الدفعة = 403", status == 403, (status, body.get("error")))

        status, body = jcall("DELETE", "/batch/cb3", {}, token=None, bearer=sup_session)
        check("31c) من غير confirm=delete = 400", status == 400, (status, body.get("error")))

        status, body = jcall("GET", "/batch/cb3", token=None, bearer=sup_session)
        check("31d) الدفعة لسه موجودة بعد المحاولتين",
              status == 200 and (body.get("cohort") or {}).get("id") == "cb3", status)

        status, body = jcall("DELETE", "/batch/cb3", {"confirm": "delete"},
                             token=None, bearer=sup_session)
        deleted = body.get("deleted") or {}
        check("31e) صاحب الدفعة يمسحها ويرجّع الأعداد",
              status == 200 and deleted.get("members") == 2 and deleted.get("messages") == 2
              and deleted.get("files", 0) >= 1 and deleted.get("requests", 0) >= 0,
              (status, deleted))

        status, body = jcall("GET", "/batch/cb3", token=None, bearer=sup_session)
        check("31f) بعد المسح الدفعة مش موجودة (403)", status == 403, (status, body.get("error")))

        status, body = jcall("GET", "/batch", token=None, bearer=sup_session)
        ids = [item["id"] for item in body.get("batches") or []]
        check("31g) مش في قايمة الدفعات", "cb3" not in ids, ids)

        check("31h) ملفات batches/cb3 اتشالت من الديسك",
              not os.path.isdir(os.path.join(ROOT, "data", "batches", "cb3")),
              os.path.join(ROOT, "data", "batches", "cb3"))

        status, body = jcall("DELETE", "/batch/cb3", {"confirm": "delete"},
                             token=None, bearer=sup_session)
        check("31i) مسح تاني = 404", status == 404, (status, body.get("error")))

        status, body = jcall("GET", "/batch/cb1", token=None, bearer=sup_session)
        check("31j) دفعة تانية ماتأثرتش", status == 200
              and (body.get("cohort") or {}).get("id") == "cb1", status)

        # ---------- 6ن) الإشعارات من غير Firestore خالص ----------
        status, body = jcall("POST", "/notify/token",
                             {"token": "tok-local-stu", "platform": "android"},
                             token=None, bearer=stu_session)
        check("29a) تسجيل جهاز محليًا من غير Firestore",
              status == 200 and body.get("registered") is True, (status, body))

        status, body = jcall("POST", "/notify/token",
                             {"token": "tok-local-sup", "platform": "android"},
                             token=None, bearer=sup_session)
        check("29b) جهاز تاني لصاحب الدفعة", status == 200, (status, body))

        FS_DOWN[0] = True
        try:
            SENT.clear()
            status, body = jcall("POST", "/call/start",
                                 {"room": "cb1", "to": STUDENT, "sender": SUPERVISOR},
                                 token=None, bearer=sup_session)
            time.sleep(1.0)   # الرنة بتتبعت في ثريد منفصل
            rings = [item for item in SENT if (item["data"] or {}).get("type") == "call_ring"]
            check("29c) رنة المكالمة بتوصل وFirestore بيرجّع 429",
                  status == 200 and rings and rings[0]["token"] == "tok-local-stu"
                  and rings[0]["channel"] == "mutaalim_push_v1",
                  (status, body.get("error"), [item["token"] for item in SENT]))

            jcall("POST", "/batch/cb1/join", {}, token=None, bearer=craft("uid-late", []))
            SENT.clear()
            status, body = jcall("POST", "/notify/watch", {}, internal=internal)
            requests_sent = [item for item in SENT
                             if (item["data"] or {}).get("type") == "join_request"]
            check("29d) إشعار طلب الانضمام من الداتابيز المحلية",
                  status == 200 and requests_sent
                  and requests_sent[0]["token"] == "tok-local-sup",
                  (status, body.get("error"), [item["token"] for item in SENT]))

            jcall("POST", "/batch/cb1/messages", {"text": "رسالة إشعار"},
                  token=None, bearer=stu_session)
            SENT.clear()
            status, body = jcall("POST", "/notify/watch", {}, internal=internal)
            chat_sent = [item for item in SENT if (item["data"] or {}).get("type") == "chat_message"]
            check("29e) إشعار رسالة الشات من غير Firestore",
                  status == 200 and chat_sent
                  and all(item["token"] == "tok-local-sup" for item in chat_sent),
                  (status, [(item["token"], item["data"].get("type")) for item in SENT]))
        finally:
            FS_DOWN[0] = False

        status, body = jcall("GET", "/notify/tokens", token=None, bearer=sup_session)
        check("29f) قايمة الأجهزة لسه بتشتغل", status in (200, 503), status)

        status, body = jcall("GET", "/batch/cb1/bans", token=None, bearer=sup_session)
        fsbans = [item["uid"] for item in body.get("bans") or []]
        check("28f) حظر الدفعة اتنقل من فايربيز", status == 200 and "uid-fsban" in fsbans,
              (status, fsbans))

        status, body = jcall("GET", "/batch/cb1/members", token=None, bearer=sup_session)
        check("28g) المحظور المستورد مش عضو", "uid-fsban" not in [m["uid"] for m in body.get("members") or []],
              [m["uid"] for m in body.get("members") or []])

        status, body = jcall("POST", "/batch/cb1/join", {}, token=None, bearer=craft("uid-fsban", []))
        check("28h) والمحظور المستورد ماينضمش = 403", status == 403, (status, body.get("error")))

        status, body = jcall("POST", "/admin/import/firestore", {}, internal=internal)
        check("28i) تقرير الاستيراد فيه أعداد محلية للمصالحة",
              status == 200 and isinstance(body.get("local"), dict)
              and body["local"].get("cohorts", 0) >= 2
              and body["local"].get("members", 0) >= 2
              and "cohort_bans" in body, (status, body.get("local")))

        # ---------- 7) الحدود ----------
        status, body = jcall("POST", "/notify", {"event": "join_request", "cohort": "c1", "to_uid": STUDENT})
        check("25) التوكن المشترك يقدر يستخدم /notify للاختبار", status == 200, (status, body.get("error")))

        write_config(notify_shared_full=False)
        status, body = jcall("POST", "/notify", {"to_uid": STUDENT, "title": "t", "body": "b"})
        check("26g) التوكن المشترك ممنوع يبعت إشعار حر لما notify_shared_full=false",
              status == 403, (status, body.get("error")))
        write_config()

        codes = []
        for _ in range(35):
            code, _body = jcall("POST", "/notify", {"to_uid": STUDENT, "title": "x", "body": "y"})
            codes.append(code)
        check("26) الحد ٣٠/دقيقة بيرجّع 429", 429 in codes, sorted(set(codes)))

        status, body = jcall("GET", "/notify/tokens")
        tails = [item.get("token_tail") for item in (body.get("devices") or [])]
        check("26b) /notify/tokens بيعرض الأجهزة بالتوكن مقصوص",
              status == 200 and body.get("count", 0) >= 2
              and all(t.startswith("…") for t in tails), (status, tails))

        status, body = jcall("GET", "/notify/tokens")
        check("26c) /notify/tokens بيرجّع عدد الحسابات الفريدة مش التوكنات بس",
              status == 200 and body.get("unique_uids", 0) >= 2 and body.get("newest"),
              (body.get("count"), body.get("unique_uids")))

        # توكن لحساب محذوف + توكن قديم
        DOCS["push_tokens/tok-gone"] = {"token": {"stringValue": "tok-gone"},
                                        "uid": {"stringValue": "uid-gone"},
                                        "platform": {"stringValue": "android"},
                                        "updatedAt": {"timestampValue": "2026-12-20T08:00:00Z"}}
        DOCS["push_tokens/tok-old"] = {"token": {"stringValue": "tok-old"},
                                       "uid": {"stringValue": OTHER},
                                       "platform": {"stringValue": "android"},
                                       "updatedAt": {"timestampValue": "2026-11-01T08:00:00Z"}}
        status, body = jcall("POST", "/notify/prune", {"days": 7, "dry_run": True})
        check("26d) تنضيف تجريبي بيعد من غير ما يحذف",
              status == 200 and body.get("deleted_dead_account") == 1
              and body.get("deleted_stale") == 1 and "push_tokens/tok-gone" in DOCS
              and "push_tokens/tok-old" in DOCS, body)

        status, body = jcall("POST", "/notify/prune", {"days": 7})
        check("26e) التنضيف الحقيقي: حساب محذوف + توكن أقدم من ٧ أيام اتحذفوا",
              status == 200 and body.get("deleted_dead_account") == 1
              and body.get("deleted_stale") == 1
              and "push_tokens/tok-gone" not in DOCS and "push_tokens/tok-old" not in DOCS
              and "push_tokens/tok-sup" in DOCS, body)

        status, body = jcall("POST", "/notify/prune", {"days": 7})
        check("26f) التنضيف التاني مش بيلاقي حاجة",
              status == 200 and body.get("deleted_dead_account") == 0 and body.get("deleted_stale") == 0,
              body)

        # ---------- 6ج) إدارة الحسابات ----------
        status, body = jcall("GET", "/admin/accounts")
        check("24l) قايمة الحسابات: العدد والنطاقات صح (مع تتبّع الصفحات)",
              status == 200 and body.get("total") == len(ACCOUNTS)
              and body.get("by_domain", {}).get("example.com") == 3, (status, body.get("by_domain")))

        status, body = jcall("GET", "/admin/accounts")
        blob = json.dumps(body)
        check("24m) مفيش أي هاش أو كلمة سر في الرد",
              "passwordHash" not in blob and "salt" not in blob and "password" not in blob.replace("password\"", ""),
              "clean")

        status, body = jcall("GET", "/admin/accounts?suffix=example.com")
        check("24n) الفلتر بالنطاق بيرجّع ٣ بس",
              status == 200 and body.get("returned") == 3
              and all(item["email"].endswith("@example.com") for item in body.get("accounts") or []),
              body.get("returned"))

        status, body = jcall("GET", "/admin/accounts?summary=1")
        check("24o) summary=1 بيرجّع أرقام من غير قايمة",
              status == 200 and "accounts" not in body and body.get("total") == len(ACCOUNTS), body)

        status, body = jcall("POST", "/admin/accounts/purge", {"confirm": "delete", "dry_run": True})
        check("24p) حذف تجريبي: ٣ حسابات اختبار بس، والحقيقيين مالهمش ذكر",
              status == 200 and body.get("would_delete") == 3
              and len(ACCOUNTS) == 5, body)

        status, body = jcall("POST", "/admin/accounts/purge",
                             {"confirm": "delete", "dry_run": True,
                              "uids": ["uid-real-1", "uid-e2e-1"]})
        check("24q) لو اتبعت uid لحساب Gmail صريح: بيترفض ومايتحذفش",
              status == 200 and body.get("would_delete") == 1
              and body.get("refused_other_domain") == ["abdalrahman.safwat@gmail.com"], body)

        status, body = jcall("POST", "/admin/accounts/purge", {"confirm": "delete"})
        check("24r) الحذف الفعلي: ٣ اتحذفوا، والحقيقيين فضلوا",
              status == 200 and body.get("deleted") == 3
              and set(ACCOUNTS) == {"uid-real-1", "uid-real-2"}, (body, list(ACCOUNTS)))

        status, body = jcall("GET", "/admin/accounts")
        check("24s) بعد الحذف: فاضل حسابين",
              status == 200 and body.get("total") == 2, body.get("total"))

        status, body = jcall("POST", "/admin/accounts/purge", {})
        check("24t) من غير confirm = 400", status == 400, (status, body.get("error")))

        # ---------- 6د) الحذف الكامل بموافقة صريحة ----------
        status, body = jcall("POST", "/admin/accounts/purge", {"confirm": "delete", "dry_run": True})
        check("24u) الحاجز لسه شغال: من غير all بيحذف example.com بس (ومفيش ولا واحد)",
              status == 200 and body.get("would_delete") == 0, body)

        status, body = jcall("POST", "/admin/accounts/purge",
                             {"confirm": "delete", "all": True, "dry_run": True})
        check("24v) all=true في dry_run: بيعد كل الحسابات وبيوري الإيميلات",
              status == 200 and body.get("would_delete") == 2 and body.get("wipe_all") is True
              and len(body.get("emails") or []) == 2 and len(ACCOUNTS) == 2, body)

        status, body = jcall("POST", "/admin/accounts/purge", {"confirm": "delete", "all": True})
        check("24w) الحذف الكامل: صفر حساب فاضل",
              status == 200 and body.get("deleted") == 2 and not ACCOUNTS, (body, list(ACCOUNTS)))

        status, body = jcall("GET", "/admin/accounts")
        check("24x) /admin/accounts بعد الحذف الكامل = 0", status == 200 and body.get("total") == 0,
              body.get("total"))

        status, body = jcall("GET", "/notify/status")
        check("27) /notify/status بيسجّل آخر عمليات",
              status == 200 and isinstance(body.get("recent"), list) and body.get("recent"), body.get("recent")[:1])

        # ---------- 6هـ) المسح الشامل ----------
        jcall("PUT", "/f/batches/wipe/voice/a.ogg", raw=b"x" * 128)
        status, body = jcall("POST", "/admin/files/wipe", {"dry_run": True})
        check("24y) مسح الملفات: dry_run بيعد من غير ما يمسح",
              status == 200 and body.get("files", 0) >= 1 and body.get("removed_files") == 0, body)

        status, body = jcall("POST", "/admin/files/wipe", {})
        check("24z) مسح الملفات من غير confirm = 400", status == 400, (status, body.get("error")))

        status, body = jcall("POST", "/admin/files/wipe", {"confirm": "wipe"})
        check("24aa) مسح الملفات الفعلي: ملف واحد على الأقل اتمسح",
              status == 200 and body.get("removed_files", 0) >= 1, body)
        status, listing = jcall("GET", "/list")
        check("24ab) /list فاضي بعد المسح", not listing, listing)

        status, body = jcall("POST", "/admin/chatdb/wipe", {"dry_run": True})
        check("24ac) تفريغ قاعدة الشات: dry_run بيعد الصفوف",
              status == 200 and body.get("total_rows", 0) >= 1, body.get("total_rows"))

        status, body = jcall("POST", "/admin/chatdb/wipe", {"confirm": "wipe"})
        check("24ad) تفريغ قاعدة الشات الفعلي: صفوف اتمسحت",
              status == 200 and body.get("removed", 0) >= 1, body.get("removed"))
        status, body = jcall("POST", "/admin/chatdb/wipe", {"dry_run": True})
        check("24ae) بعد التفريغ: صفر صف", body.get("total_rows") == 0, body.get("total_rows"))

        status, body = jcall("POST", "/admin/firestore/wipe", {"dry_run": True})
        check("24af) مسح Firestore: dry_run بيعد المستندات والكوليكشنز الفرعية",
              status == 200 and body.get("documents", 0) >= 4 and body.get("subcollections", 0) >= 1
              and bool(DOCS), (body.get("documents"), body.get("subcollections")))

        status, body = jcall("POST", "/admin/firestore/wipe", {})
        check("24ag) مسح Firestore من غير confirm = 400", status == 400, (status, body.get("error")))

        status, body = jcall("POST", "/admin/firestore/wipe", {"confirm": "wipe"})
        check("24ah) المسح الفعلي: صفر مستند فاضل وصفر فشل",
              status == 200 and body.get("failed") == 0 and not body.get("leftovers")
              and not DOCS, (body.get("deleted"), body.get("failed"), body.get("leftovers"), list(DOCS)[:5]))

    finally:
        stop(proc)
        stub.shutdown()

    # ---------- 8) من غير مفتاح ----------
    os.remove(os.path.join(ROOT, "fcm-service-account.json"))
    proc = start_server(env_extra)
    try:
        status, body = jcall("GET", "/notify/status")
        check("28) من غير مفتاح: configured=false", status == 200 and body.get("configured") is False, body)
        status, body = jcall("POST", "/notify", {"to_uid": STUDENT, "title": "t", "body": "b"})
        check("29) ومن غير مفتاح /notify = 503 برسالة واضحة",
              status == 503 and "fcm-service-account" in (body.get("error") or ""), (status, body.get("error")))
        status, body = jcall("POST", "/notify/watch", {})
        check("30) والمراقب كمان 503", status == 503, (status, body.get("error")))
    finally:
        stop(proc)

    passed = sum(1 for _n, ok, _d in results if ok)
    total = len(results)
    print("\n%d/%d" % (passed, total))
    return 0 if passed == total else 1


if __name__ == "__main__":
    sys.exit(main())
