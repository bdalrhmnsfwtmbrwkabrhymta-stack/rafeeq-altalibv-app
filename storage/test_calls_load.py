#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""حمل حقيقي على مسارات المكالمات: مكالمات متزامنة + long-poll كتير + فتح وقفل سريع."""
import json
import os
import shutil
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = "/tmp/rafiq-callload"
PORT = 18097
BASE = "http://127.0.0.1:%d" % PORT
TOKEN = "loadtoken"
results = []


def check(name, ok, detail=""):
    results.append((name, ok, detail))
    print(("PASS " if ok else "FAIL ") + name + (("  |  " + str(detail)) if detail else ""))


def call(method, path, body=None, timeout=40):
    data = json.dumps(body).encode() if body is not None else None
    headers = {"X-Token": TOKEN}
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


def one_call(index, out):
    room = "load-room-%d" % index
    u1, u2 = "load-a-%d" % index, "load-b-%d" % index
    started = time.time()
    try:
        status, body = call("POST", "/call/start",
                            {"room": room, "to": u2, "sender": u1,
                             "client_id": "load-%d-1" % index})
        call_id = body.get("call_id")
        if not call_id:
            out[index] = ("start", status, body)
            return
        status, body = call("GET", "/call/incoming?callee=%s&wait=3" % u2)
        if not (body.get("call") or {}):
            out[index] = ("incoming", status, body)
            return
        call("POST", "/call/signal", {"call_id": call_id, "sender": u2, "type": "accept"})
        call("POST", "/call/signal", {"call_id": call_id, "sender": u1, "type": "offer",
                                      "payload": {"sdp": "v=0 load"}})
        status, polled = call("GET", "/call/poll?call_id=%s&sender=%s&since_id=0&wait=2"
                              % (call_id, u2))
        if "offer" not in [item.get("type") for item in (polled.get("signals") or [])]:
            out[index] = ("poll", status, polled)
            return
        call("POST", "/call/signal", {"call_id": call_id, "sender": u2, "type": "answer",
                                      "payload": {"sdp": "v=0 answer"}})
        call("POST", "/call/signal", {"call_id": call_id, "sender": u1, "type": "hangup"})
        out[index] = ("ok", 200, round(time.time() - started, 2))
    except Exception as error:  # noqa: BLE001
        out[index] = ("error", 0, str(error))


def main():
    shutil.rmtree(ROOT, ignore_errors=True)
    os.makedirs(os.path.join(ROOT, "data"))
    with open(os.path.join(ROOT, "token"), "w") as handle:
        handle.write(TOKEN + "\n")
    with open(os.path.join(ROOT, "config.json"), "w", encoding="utf-8") as handle:
        json.dump({"auth_mode": "shared", "membership_check": False}, handle)
    env = dict(os.environ, RAFIQ_HOME=ROOT, PORT=str(PORT), PYTHONUNBUFFERED="1")
    proc = subprocess.Popen([sys.executable, os.path.join(HERE, "server.py")], env=env,
                            stdout=open(os.path.join(ROOT, "out.log"), "wb"),
                            stderr=subprocess.STDOUT)
    try:
        for _ in range(80):
            time.sleep(0.25)
            if call("GET", "/health", timeout=5)[0] == 200:
                break

        # أ) ١٥ مكالمة متزامنة
        outcomes = {}
        threads = [threading.Thread(target=one_call, args=(index, outcomes)) for index in range(15)]
        began = time.time()
        for thread in threads:
            thread.start()
        for thread in threads:
            thread.join()
        elapsed = time.time() - began
        good = [value for value in outcomes.values() if value[0] == "ok"]
        check("1) ١٥ مكالمة متزامنة نجحت كلها", len(good) == 15,
              [value for value in outcomes.values() if value[0] != "ok"][:3])
        check("2) الوقت معقول", elapsed < 25, "%.1f ثانية لـ١٥ مكالمة" % elapsed)

        # ب) ٦٠ long-poll في نفس الوقت على مكالمة حقيقية
        status, body = call("POST", "/call/start",
                            {"room": "load-wait", "to": "waiter-b", "sender": "waiter-a",
                             "client_id": "load-wait-1"})
        wait_call = body.get("call_id")
        status, _body = call("POST", "/call/signal",
                             {"call_id": wait_call, "sender": "waiter-b", "type": "accept"})
        waiting = []

        def wait_poll(index):
            status, body = call("GET", "/call/poll?call_id=%s&sender=waiter-b&since_id=0&wait=6"
                                % wait_call, timeout=30)
            waiting.append((status, bool(body.get("ok"))))

        threads = [threading.Thread(target=wait_poll, args=(index,)) for index in range(60)]
        for thread in threads:
            thread.start()
        time.sleep(1.0)
        began = time.time()
        status, health = call("GET", "/health", timeout=5)
        health_time = time.time() - began
        check("3) /health بيرد والسيرفر مشغول بـ٦٠ long-poll",
              status == 200 and health.get("ok"), status)
        check("4) الرد سريع (<٢ ثانية)", health_time < 2.0, "%.2f ثانية" % health_time)
        for thread in threads:
            thread.join()
        check("5) كل الـlong-poll ردّوا 200", all(item[0] == 200 for item in waiting),
              sorted({item[0] for item in waiting}))

        # ج) مكالمة جديدة بعد الزحمة
        outcomes = {}
        one_call(99, outcomes)
        check("6) مكالمة جديدة بعد الزحمة شغالة", outcomes.get(99, ("",))[0] == "ok", outcomes.get(99))

        # د) ٥٠ فتح وقفل سريع
        failed, limited = 0, 0
        for index in range(50):
            caller = "rapid-a-%d" % index          # متصل مختلف كل مرة (حد المعدل ٢٠/دقيقة لكل متصل)
            status, body = call("POST", "/call/start",
                                {"room": "rapid", "to": "rapid-b-%d" % index, "sender": caller,
                                 "client_id": "rapid-%d" % index})
            if status == 429:
                limited += 1
                continue
            call_id = body.get("call_id")
            if status != 200 or not call_id:
                failed += 1
                continue
            status, _body = call("POST", "/call/signal",
                                 {"call_id": call_id, "sender": caller, "type": "hangup"})
            if status != 200:
                failed += 1
        check("7) ٥٠ فتح/قفل ورا بعض من غير فشل", failed == 0, "فشل %d، محدود %d" % (failed, limited))

        status, health = call("GET", "/health", timeout=5)
        check("8) السيرفر لسه صاحي بعد كل ده", status == 200 and health.get("ok"), health)

        passed = sum(1 for _n, ok, _d in results if ok)
        print("\n== %d/%d نجحوا ==" % (passed, len(results)))
        return 0 if passed == len(results) else 1
    finally:
        proc.terminate()
        try:
            proc.wait(timeout=10)
        except subprocess.TimeoutExpired:
            proc.kill()


if __name__ == "__main__":
    sys.exit(main())
