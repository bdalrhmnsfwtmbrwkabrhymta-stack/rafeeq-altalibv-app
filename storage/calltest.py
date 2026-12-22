#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""فحص مكالمة ١:١ كاملة على سيرفر متعلم — سطر واحد على اللابتوب.

    python3 calltest.py                 # بيقرا التوكن من ~/rafiq-server/token
    python3 calltest.py --url http://127.0.0.1:8088 --token XXX

بيشغّل التسلسل الحقيقي: start → incoming → accept → offer → poll → answer → ice → hangup،
وبعدها بيختبر إن المكالمة التانية بترجع 409 والمكالمة المنتهية بتتسجل في الشات.
"""
import argparse
import json
import os
import sys
import time
import urllib.error
import urllib.request

ROOM = "calltest-room"
results = []


def check(name, ok, detail=""):
    results.append((name, ok, detail))
    print(("PASS " if ok else "FAIL ") + name + (("  |  " + str(detail)) if detail else ""))


def call(base, method, path, body=None, token=None):
    data = json.dumps(body).encode() if body is not None else None
    headers = {}
    if token:
        headers["X-Token"] = token
    if data:
        headers["Content-Type"] = "application/json"
    request = urllib.request.Request(base + path, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(request, timeout=40) as response:
            return response.status, json.loads(response.read().decode())
    except urllib.error.HTTPError as error:
        try:
            return error.code, json.loads(error.read().decode())
        except Exception:  # noqa: BLE001
            return error.code, {}
    except Exception as error:  # noqa: BLE001
        return 0, {"error": str(error)}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--url", default="http://127.0.0.1:8088")
    parser.add_argument("--token", default="")
    args = parser.parse_args()
    base = args.url.rstrip("/")
    token = args.token
    if not token:
        path = os.path.join(os.path.expanduser("~"), "rafiq-server", "token")
        try:
            with open(path, encoding="utf-8") as handle:
                token = handle.read().strip()
        except OSError:
            print("مش لاقي التوكن في %s — مرّره بـ--token" % path)
            return 2

    stamp = str(int(time.time()))
    u1, u2 = "calltest-a-" + stamp, "calltest-b-" + stamp

    status, health = call(base, "GET", "/health")
    check("1) السيرفر شغال", status == 200 and health.get("ok"), health)
    status, ice = call(base, "GET", "/call/ice", token=token)
    servers = ice.get("ice_servers") or []
    check("2) ICE بيرجّع STUN", status == 200 and bool(servers), servers)
    if not servers:
        print("  تحذير: من غير STUN المكالمة ممكن تفشل من ورا NAT")

    status, started = call(base, "POST", "/call/start",
                           {"room": ROOM, "to": u2, "sender": u1,
                            "client_id": "ct-" + stamp + "-1"}, token=token)
    call_id = started.get("call_id")
    check("3) المتصل بدأ المكالمة", status == 200 and bool(call_id), started)

    began = time.time()
    status, incoming = call(base, "GET", "/call/incoming?callee=%s&wait=3" % u2, token=token)
    elapsed = time.time() - began
    seen = incoming.get("call") or {}
    check("4) الطرف التاني شاف المكالمة الواردة",
          status == 200 and (seen.get("call_id") or seen.get("id")) == call_id, incoming)
    check("5) long-poll بيرد بسرعة لما فيه مكالمة", elapsed < 3.0, "%.2f ثانية" % elapsed)

    status, _body = call(base, "POST", "/call/signal",
                         {"call_id": call_id, "sender": u2, "type": "accept"}, token=token)
    check("6) الطرف التاني قبل", status == 200, status)

    status, _body = call(base, "POST", "/call/signal",
                         {"call_id": call_id, "sender": u1, "type": "offer",
                          "payload": {"sdp": "v=0 test offer"}}, token=token)
    check("7) المتصل بعت offer", status == 200, status)

    status, polled = call(base, "GET", "/call/poll?call_id=%s&sender=%s&since_id=0&wait=2"
                          % (call_id, u2), token=token)
    signals = polled.get("signals") or []
    kinds = [item.get("type") for item in signals]
    check("8) الطرف التاني استلم offer", "offer" in kinds, kinds)

    status, _body = call(base, "POST", "/call/signal",
                         {"call_id": call_id, "sender": u2, "type": "answer",
                          "payload": {"sdp": "v=0 test answer"}}, token=token)
    check("9) الطرف التاني بعت answer", status == 200, status)

    status, polled = call(base, "GET", "/call/poll?call_id=%s&sender=%s&since_id=0&wait=2"
                          % (call_id, u1), token=token)
    kinds = [item.get("type") for item in (polled.get("signals") or [])]
    check("10) المتصل استلم accept و answer", "accept" in kinds and "answer" in kinds, kinds)

    status, _body = call(base, "POST", "/call/signal",
                         {"call_id": call_id, "sender": u1, "type": "ice",
                          "payload": {"candidate": "candidate:1 1 udp 1 1.2.3.4 5000 typ host"}},
                         token=token)
    status2, polled = call(base, "GET", "/call/poll?call_id=%s&sender=%s&since_id=0&wait=2"
                           % (call_id, u2), token=token)
    check("11) تبادل ICE شغال",
          status == 200 and "ice" in [item.get("type") for item in (polled.get("signals") or [])],
          [item.get("type") for item in (polled.get("signals") or [])])

    # مكالمة تانية لنفس الطرف = 409
    status, busy = call(base, "POST", "/call/start",
                        {"room": ROOM, "to": u2, "sender": u1, "client_id": "ct-" + stamp + "-2"},
                        token=token)
    check("12) الطرف المشغول بيرجع 409", status == 409, (status, busy.get("error")))

    status, _body = call(base, "POST", "/call/signal",
                         {"call_id": call_id, "sender": u1, "type": "hangup"}, token=token)
    check("13) إنهاء المكالمة", status == 200, status)
    status, polled = call(base, "GET", "/call/poll?call_id=%s&sender=%s&since_id=0&wait=1"
                          % (call_id, u1), token=token)
    closed = polled.get("call") or {}
    state = str(closed.get("state") or closed.get("status") or "").lower()
    check("14) المكالمة اتقفلت", state in ("ended", "hangup", "hangup_by_user", "missed"),
          state or closed)

    status, msgs = call(base, "GET", "/msgs?room=%s&limit=10" % ROOM, token=token)
    kinds = [item.get("kind") for item in (msgs.get("messages") or [])]
    check("15) المكالمة اتسجلت في الشات كرسالة call", "call" in kinds, kinds[:5])

    passed = sum(1 for _n, ok, _d in results if ok)
    print("\n== %d/%d نجحوا ==" % (passed, len(results)))
    return 0 if passed == len(results) else 1


if __name__ == "__main__":
    sys.exit(main())
