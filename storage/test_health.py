#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""اختبار /health: لازم يعرض تقدير المكالمات على الافتراضين، بالافتراض مكتوب."""
import json
import os
import shutil
import subprocess
import sys
import time
import urllib.error
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = "/tmp/rafiq-health"
PORT = 18091
BASE = "http://127.0.0.1:%d" % PORT
TOKEN = "healthtoken"
results = []


def check(name, ok, detail=""):
    results.append((name, ok, detail))
    print(("PASS " if ok else "FAIL ") + name + (("  |  " + str(detail)) if detail else ""))


def get(path):
    request = urllib.request.Request(BASE + path)
    try:
        with urllib.request.urlopen(request, timeout=15) as response:
            return response.status, json.loads(response.read().decode())
    except urllib.error.HTTPError as error:
        return error.code, {}
    except Exception as error:  # noqa: BLE001
        return 0, {"error": str(error)}


def main():
    shutil.rmtree(ROOT, ignore_errors=True)
    os.makedirs(os.path.join(ROOT, "data"))
    with open(os.path.join(ROOT, "token"), "w") as handle:
        handle.write(TOKEN + "\n")
    with open(os.path.join(ROOT, "config.json"), "w", encoding="utf-8") as handle:
        json.dump({"auth_mode": "shared"}, handle)
    # نتيجة قياس محفوظة بقيم معروفة: رفع ٥ ميجا
    with open(os.path.join(ROOT, "speedtest.json"), "w", encoding="utf-8") as handle:
        json.dump({"at": 1798000000, "line_down_mbps": 24.0, "line_up_mbps": 5.0,
                   "relayed_calls_estimate": 37, "relayed_calls_comfort": 20}, handle)

    env = dict(os.environ, RAFIQ_HOME=ROOT, PORT=str(PORT), PYTHONUNBUFFERED="1")
    proc = subprocess.Popen([sys.executable, os.path.join(HERE, "server.py")], env=env,
                            stdout=open(os.path.join(ROOT, "out.log"), "wb"),
                            stderr=subprocess.STDOUT)
    try:
        payload = None
        for _ in range(60):
            time.sleep(0.25)
            status, body = get("/health")
            if status == 200:
                payload = body
                break
        check("1) /health بيرد 200", payload is not None, status)
        if not payload:
            print(open(os.path.join(ROOT, "out.log"), encoding="utf-8", errors="replace").read()[-1500:])
            return 1
        speed = payload.get("speedtest") or {}
        check("2) بلوك speedtest موجود", bool(speed), list(payload.keys()))
        check("3) الرقم الاقتصادي موجود", speed.get("relayed_calls_estimate") == 37,
              speed.get("relayed_calls_estimate"))
        check("4) الرقم المريح موجود", speed.get("relayed_calls_comfort") == 20,
              speed.get("relayed_calls_comfort"))
        check("5) الافتراض مكتوب صريح (٨٠ كيلوبت)",
              speed.get("relayed_calls_estimate_kbps") == 80, speed.get("relayed_calls_estimate_kbps"))
        check("6) الافتراض مكتوب صريح (١٥٠ كيلوبت)",
              speed.get("relayed_calls_comfort_kbps") == 150, speed.get("relayed_calls_comfort_kbps"))
        check("7) فيه شرح الافتراض",
              "٦٠" in str(speed.get("relayed_calls_assumption", "")), speed.get("relayed_calls_assumption"))
        check("8) /health لسه من غير توكن", get("/health")[0] == 200)
        check("9) باقي المسارات لسه مقفولة", get("/list")[0] == 401)
        check("9b) /health بيعلن الإشعارات والعزل من غير أي سر",
              "notify" in (payload.get("features") or [])
              and isinstance(payload.get("notify"), dict)
              and "private_key" not in json.dumps(payload), payload.get("features"))

        # ١٠) STUN افتراضي حتى لو config.json مفيهوش ice_stun
        request = urllib.request.Request(BASE + "/call/ice", headers={"X-Token": TOKEN})
        try:
            with urllib.request.urlopen(request, timeout=10) as response:
                ice = json.loads(response.read().decode())
        except Exception as error:  # noqa: BLE001
            ice = {"error": str(error)}
        servers = ice.get("ice_servers") or []
        check("10) /call/ice بيرجّع STUN افتراضي من غير إعدادات",
              bool(servers) and any("stun" in str(item.get("urls")) for item in servers), servers)
        check("11) /call/ice من غير توكن = 401", get("/call/ice")[0] == 401)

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
