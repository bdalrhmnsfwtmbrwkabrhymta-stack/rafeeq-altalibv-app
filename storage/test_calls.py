#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""اختبار المكالمات (signaling) — بيشغّل السيرفر محليًا ويجرب كل الحالات."""
import base64
import hashlib
import hmac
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
ROOT = "/tmp/rafiq-calls"
PORT = 8089
BASE = "http://127.0.0.1:%d" % PORT
TOKEN = "calltoken"
results = []


def check(name, ok, detail=""):
    results.append((name, ok, detail))
    print(("PASS " if ok else "FAIL ") + name + (("  |  " + str(detail)) if detail else ""))


def call(method, path, body=None, token=TOKEN, timeout=30):
    data = json.dumps(body).encode() if body is not None else None
    headers = {"X-Token": token} if token else {}
    if data:
        headers["Content-Type"] = "application/json"
    request = urllib.request.Request(BASE + path, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:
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
        json.dump({
            "auth_mode": "shared",
            "membership_check": False,
            "ice_stun": ["stun:stun.l.google.com:19302"],
            "turn_url": "turn:relay.example.test:80,turns:relay.example.test:443",
            "turn_secret": "test-secret",
            "turn_ttl": 600,
        }, handle)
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

        # ١) ICE
        status, payload = call("GET", "/call/ice")
        servers = payload.get("ice_servers") or []
        turn = [s for s in servers if s.get("username")]   # TURN هو اللي ليه username/credential
        check("1) /call/ice بيرجّع STUN وTURN", status == 200 and len(servers) >= 2
              and len(turn) == 1 and turn[0]["urls"] == ["turn:relay.example.test:80",
                                                         "turns:relay.example.test:443"], servers)
        stun = [s for s in servers if not s.get("username")]
        check("1b) STUN موجود كقايمة عناوين", bool(stun) and isinstance(stun[0].get("urls"), list), stun)
        check("2) TURN credentials مؤقتة (REST)", bool(turn) and ":" in (turn[0].get("username") or "")
              and len(turn[0].get("credential") or "") > 10, turn[0].get("username") if turn else None)

        # ٣) بدء مكالمة
        status, started = call("POST", "/call/start", {"room": "t1", "sender": "u1", "to": "u2",
                                                       "client_id": "call-1"})
        call_id = started.get("call_id")
        check("3) بدء مكالمة", status == 200 and started.get("call", {}).get("state") == "RINGING", started)
        status, dup = call("POST", "/call/start", {"room": "t1", "sender": "u1", "to": "u2",
                                                   "client_id": "call-1"})
        check("4) نفس client_id ميعملش مكالمة تانية", status == 200 and dup.get("duplicate") is True
              and dup.get("call_id") == call_id, dup.get("call_id"))

        # ٥) incoming long-poll
        status, incoming = call("GET", "/call/incoming?callee=u2&wait=1")
        check("5) /call/incoming بيوصل للطرف التاني", status == 200
              and (incoming.get("call") or {}).get("id") == call_id, incoming.get("call"))

        # ٦) قبول
        status, accepted = call("POST", "/call/signal", {"call_id": call_id, "sender": "u2", "type": "accept"})
        check("6) قبول المكالمة", status == 200 and accepted.get("call", {}).get("state") == "ACTIVE"
              and accepted["call"].get("answered_at"), accepted.get("call"))

        # ٧) offer / answer / ice
        status, offer = call("POST", "/call/signal", {"call_id": call_id, "sender": "u1", "type": "offer",
                                                      "payload": {"sdp": "v=0 offer"}})
        status2, polled = call("GET", "/call/poll?call_id=%d&sender=u2&since_id=0&wait=1" % call_id)
        types = [item["type"] for item in polled.get("signals", [])]
        check("7) الـoffer وصل للطرف التاني", status == 200 and "offer" in types, types)
        check("8) الـinvite كمان وصل", "invite" in types, types)
        call("POST", "/call/signal", {"call_id": call_id, "sender": "u2", "type": "answer",
                                      "payload": {"sdp": "v=0 answer"}})
        status, polled_u1 = call("GET", "/call/poll?call_id=%d&sender=u1&since_id=0&wait=1" % call_id)
        types_u1 = [item["type"] for item in polled_u1.get("signals", [])]
        call("POST", "/call/signal", {"call_id": call_id, "sender": "u1", "type": "ice",
                                      "payload": {"candidate": "candidate:1 1 UDP ..."}})
        status, polled2 = call("GET", "/call/poll?call_id=%d&sender=u2&since_id=%d&wait=1"
                               % (call_id, polled.get("last_id") or 0))
        types2 = [item["type"] for item in polled2.get("signals", [])]
        check("9) الـanswer وصل للمتصل والـice وصل للمتصل بيه",
              types_u1 == ["accept", "answer"] and types2 == ["ice"], (types_u1, types2))

        # ١٠) طرف تالت ممنوع
        status, payload = call("GET", "/call/poll?call_id=%d&sender=u3&since_id=0&wait=0" % call_id)
        check("10) طرف مش في المكالمة ممنوع يقرا", status == 403, payload.get("error"))
        status, payload = call("POST", "/call/signal", {"call_id": call_id, "sender": "u3", "type": "hangup"})
        check("11) طرف مش في المكالمة ممنوع يبعت", status == 403, payload.get("error"))

        # ١٢) مشغول
        status, payload = call("POST", "/call/start", {"room": "t1", "sender": "u3", "to": "u2"})
        check("12) الطرف مشغول → 409", status == 409 and payload.get("busy") is True, payload)

        # ١٣) long-poll بيتمسك فعلاً
        started_at = time.time()
        call("GET", "/call/poll?call_id=%d&sender=u1&since_id=999&wait=2" % call_id)
        elapsed = time.time() - started_at
        check("13) long-poll بيستنى لما مفيش جديد", 1.7 <= elapsed <= 4.0, "%.2f ثانية" % elapsed)

        # ١٤) إنهاء المكالمة
        status, ended = call("POST", "/call/signal", {"call_id": call_id, "sender": "u1", "type": "hangup"})
        check("14) إنهاء المكالمة", status == 200 and ended.get("call", {}).get("state") == "ENDED", ended.get("call"))
        status, msgs = call("GET", "/msgs?room=t1&limit=100")
        calls = [m for m in msgs.get("messages", []) if m.get("kind") == "call"]
        body = json.loads(calls[0]["body"]) if calls else {}
        check("15) المكالمة اتسجلت في الشات", len(calls) == 1 and body.get("call_id") == call_id
              and body.get("status") == "hangup", body)

        # ١٦) رفض
        status, started2 = call("POST", "/call/start", {"room": "t1", "sender": "u1", "to": "u3"})
        call_id2 = started2.get("call_id")
        status, rejected = call("POST", "/call/signal", {"call_id": call_id2, "sender": "u3", "type": "reject"})
        check("16) رفض المكالمة", status == 200 and rejected["call"]["state"] == "ENDED"
              and rejected["call"]["ended_reason"] == "reject", rejected.get("call"))

        # ١٧) مكالمة فايتة بعد ٤٥ ثانية
        status, started3 = call("POST", "/call/start", {"room": "t1", "sender": "u1", "to": "u2"})
        call_id3 = started3.get("call_id")
        conn = sqlite3.connect(os.path.join(ROOT, "data", "chat.db"))
        conn.execute("UPDATE calls SET created_at = ? WHERE id = ?",
                     (int(time.time() * 1000) - 60_000, call_id3))
        conn.commit()
        conn.close()
        status, payload = call("GET", "/call/poll?call_id=%d&sender=u1&since_id=0&wait=1" % call_id3)
        check("17) مكالمة عدّى عليها ٤٥ ثانية بتبقى missed", status == 200
              and payload["call"]["state"] == "ENDED"
              and payload["call"]["ended_reason"] == "missed", payload.get("call"))

        # ١٨) القبول من اللي بيتصل مرفوض
        status, started4 = call("POST", "/call/start", {"room": "t1", "sender": "u1", "to": "u2"})
        status, payload = call("POST", "/call/signal", {"call_id": started4.get("call_id"),
                                                        "sender": "u1", "type": "accept"})
        check("18) اللي بيتصل مينفعش يقبل بنفسه", status == 403, payload.get("error"))

        # ١٩) التحقق من المدخلات
        status, payload = call("POST", "/call/start", {"room": "t1", "sender": "u1", "to": "u1"})
        check("19) مكالمة لنفسك مرفوضة", status == 400, payload.get("error"))
        status, payload = call("POST", "/call/signal", {"call_id": started4.get("call_id"),
                                                        "sender": "u1", "type": "nonsense"})
        check("20) نوع إشارة غير معروف مرفوض", status == 400, payload.get("error"))
        status, payload = call("GET", "/call/poll?call_id=99999&sender=u1&wait=0")
        check("21) مكالمة مش موجودة = 404", status == 404, payload.get("error"))

        # ٢٢) توكن غرفة LiveKit — قبل ما المفاتيح تتظبط
        status, payload = call("POST", "/call/room/token", {"room": "t1", "uid": "u1"})
        check("22) من غير مفاتيح LiveKit = 503", status == 503, payload.get("error"))

        keys_file = os.path.join(ROOT, "livekit-keys")
        with open(keys_file, "w", encoding="utf-8") as handle:
            handle.write("API_KEY=APIabcdef123456\nAPI_SECRET=secret-xyz-123\n"
                         "PUBLIC_IP=203.0.113.9\n")

        status, payload = call("POST", "/call/room/token", {"room": "t1", "uid": "u1"})
        token = payload.get("token") or ""
        parts = token.split(".")
        check("23) توكن الغرفة = 200 وفيه url وتوكن",
              status == 200 and payload.get("url") == "ws://203.0.113.9:7880"
              and len(parts) == 3 and payload.get("identity") == "u1",
              (status, payload.get("url"), len(parts)))

        def claim(part):
            raw = part + "=" * (-len(part) % 4)
            return json.loads(base64.urlsafe_b64decode(raw))

        ok_sig = False
        if len(parts) == 3:
            signing = parts[0] + "." + parts[1]
            expected = base64.urlsafe_b64encode(hmac.new(b"secret-xyz-123", signing.encode(),
                                                        hashlib.sha256).digest()).decode().rstrip("=")
            ok_sig = hmac.compare_digest(expected, parts[2])
        check("24) توقيع التوكن HS256 صح بالسر", ok_sig, parts[2][:16] if len(parts) == 3 else None)

        claims = claim(parts[1]) if len(parts) == 3 else {}
        video = claims.get("video") or {}
        check("25) التوكن جواه الغرفة والهوية والصلاحيات",
              claims.get("iss") == "APIabcdef123456" and claims.get("sub") == "u1"
              and video.get("room") == "t1" and video.get("roomJoin") is True
              and video.get("canPublish") is True and claims.get("exp", 0) > time.time() + 600,
              (claims.get("iss"), claims.get("sub"), video))

        status, payload = call("POST", "/call/room/token", {"uid": "u1"})
        check("26) من غير room = 400", status == 400, payload.get("error"))

        # ================= المكالمة الجماعية (ميش) =================
        status, started5 = call("POST", "/call/room/start",
                                {"room": "t1", "sender": "r1", "members": ["r2", "r3"],
                                 "client_id": "room-1"})
        room_id = started5.get("call_id")
        states = {m["uid"]: m["state"] for m in started5.get("members") or []}
        check("27) بدء مكالمة جماعية: المايسترو JOINED والباقي INVITED",
              status == 200 and started5.get("call", {}).get("group") is True
              and states == {"r1": "JOINED", "r2": "INVITED", "r3": "INVITED"}
              and sorted(started5.get("ringing") or []) == ["r2", "r3"], (status, states))

        status, dup2 = call("POST", "/call/room/start",
                            {"room": "t1", "sender": "r1", "members": ["r2"], "client_id": "room-1"})
        check("28) نفس client_id ميعملش مكالمة تانية", status == 200
              and dup2.get("duplicate") is True and dup2.get("call_id") == room_id, dup2.get("call_id"))

        status, payload = call("POST", "/call/room/start",
                               {"room": "t1", "sender": "r2", "members": ["r3"]})
        check("29) مكالمة تانية في نفس الدفعة = 409", status == 409
              and payload.get("call_id") == room_id, payload.get("error"))

        status, joined = call("POST", "/call/room/join", {"call_id": room_id, "sender": "r2"})
        states = {m["uid"]: m["state"] for m in joined.get("members") or []}
        check("30) الانضمام بيخلي المكالمة ACTIVE", status == 200
              and joined.get("call", {}).get("state") == "ACTIVE"
              and states.get("r2") == "JOINED", (status, joined.get("call", {}).get("state"), states))

        status, payload = call("POST", "/call/room/join", {"call_id": room_id, "sender": "r9"})
        check("31) حد مش مدعو ماينضمش = 403", status == 403, payload.get("error"))

        status, payload = call("POST", "/call/room/signal",
                               {"call_id": room_id, "sender": "r2", "target": "r1",
                                "type": "offer", "payload": {"sdp": "v=0 offer room"}})
        check("32) إشارة موجّهة = 200", status == 200 and payload.get("signal_id"), payload)

        status, polled2 = call("GET", "/call/room/poll?call_id=%d&sender=r1&since_id=0&wait=1" % room_id)
        types = [(item["sender"], item["type"]) for item in polled2.get("signals") or []]
        check("33) الإشارة وصلت لصاحبها بس", status == 200
              and types == [("r2", "offer")], types)

        status, polled3 = call("GET", "/call/room/poll?call_id=%d&sender=r3&since_id=0&wait=1" % room_id)
        check("34) مش بتوصل لحد تاني", status == 200 and not polled3.get("signals"), polled3.get("signals"))

        status, payload = call("POST", "/call/room/signal",
                               {"call_id": room_id, "sender": "r9", "target": "r1", "type": "offer"})
        check("35) إشارة من حد مش في المكالمة = 403", status == 403, payload.get("error"))
        status, payload = call("POST", "/call/room/signal",
                               {"call_id": room_id, "sender": "r2", "target": "r2", "type": "offer"})
        check("36) إشارة لنفسك = 400", status == 400, payload.get("error"))

        status, left = call("POST", "/call/room/leave", {"call_id": room_id, "sender": "r3"})
        check("37) خروج مدعو ماانضمش: المكالمة لسه شغالة", status == 200
              and left.get("closed") is False, left.get("call", {}).get("state"))

        status, left2 = call("POST", "/call/room/leave", {"call_id": room_id, "sender": "r1"})
        check("38) خروج المايسترو بيقفل المكالمة للكل", status == 200
              and left2.get("closed") is True
              and left2.get("call", {}).get("ended_reason") == "host_left", left2.get("call"))

        status, polled4 = call("GET", "/call/room/poll?call_id=%d&sender=r2&since_id=0&wait=0" % room_id)
        check("39) الباقي عرف إن المكالمة اتقفلت", status == 200
              and polled4.get("closed") is True, polled4.get("call", {}).get("ended_reason"))

        status, started6 = call("POST", "/call/room/start",
                                {"room": "t1", "sender": "r2", "members": ["r1"]})
        check("40) مكالمة جديدة بعد ما القديمة قفلت = 200", status == 200
              and started6.get("call_id") != room_id, (status, started6.get("error")))

        status, payload = call("GET", "/call/room/poll?call_id=999999&sender=r1&wait=0")
        check("41) مكالمة جماعية مش موجودة = 404", status == 404, payload.get("error"))

        # المكالمة الفردية لسه زي ما هي بعد كل ده
        status, one = call("POST", "/call/start", {"room": "t2", "sender": "u5", "to": "u6"})
        check("42) المكالمة الفردية لسه شغالة عادي", status == 200
              and one.get("call", {}).get("state") == "RINGING", one)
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
