#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""اختبار /study: الواجبات والامتحانات والساعات (السيرفر مصدر الحقيقة)."""
import json
import os
import shutil
import subprocess
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime, timedelta

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = "/tmp/rafiq-study"
PORT = 18093
BASE = "http://127.0.0.1:%d" % PORT
TOKEN = "studytoken"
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


def cairo_now():
    try:
        from zoneinfo import ZoneInfo
        return datetime.now(ZoneInfo("Africa/Cairo"))
    except Exception:  # noqa: BLE001
        return datetime.now()


def main():
    shutil.rmtree(ROOT, ignore_errors=True)
    os.makedirs(os.path.join(ROOT, "data"))
    with open(os.path.join(ROOT, "token"), "w") as handle:
        handle.write(TOKEN + "\n")
    with open(os.path.join(ROOT, "config.json"), "w", encoding="utf-8") as handle:
        json.dump({"auth_mode": "shared"}, handle)

    env = dict(os.environ, RAFIQ_HOME=ROOT, PORT=str(PORT), PYTHONUNBUFFERED="1")
    proc = subprocess.Popen([sys.executable, os.path.join(HERE, "server.py")], env=env,
                            stdout=open(os.path.join(ROOT, "out.log"), "wb"),
                            stderr=subprocess.STDOUT)
    try:
        healthy = False
        for _ in range(60):
            time.sleep(0.25)
            if call("GET", "/health", token=None)[0] == 200:
                healthy = True
                break
        check("1) السيرفر قام", healthy)
        if not healthy:
            print(open(os.path.join(ROOT, "out.log"), encoding="utf-8", errors="replace").read()[-2000:])
            return 1
        secret = open(os.path.join(ROOT, "internal.secret"), encoding="utf-8").read().strip()

        now = cairo_now()
        # جلسة النهاردة في وقت عدّى فعلاً (مهما كانت الساعة دلوقتي)
        stamp = now - timedelta(minutes=30)
        if stamp.date() != now.date():
            stamp = now - timedelta(minutes=1)
        today_ms = int(stamp.timestamp() * 1000)
        old_ms = int((now - timedelta(days=12)).timestamp() * 1000)

        payload = {
            "sender": "u-study",
            "subjects": [{"id": "ar", "name": "عربي", "target_weekly_hours": 6},
                         {"id": "ma", "name": "رياضة", "target_weekly_hours": 8}],
            "tasks": [{"id": "t1", "subject_id": "ar", "title": "واجب النحو", "due_at": today_ms,
                       "priority": "HIGH", "done": False},
                      {"id": "t2", "subject_id": "ma", "title": "مسألة تفاضل", "due_at": today_ms,
                       "priority": "MEDIUM", "done": True}],
            "exams": [{"id": "e1", "subject_id": "ma", "title": "امتحان الشهر",
                       "at": today_ms + 5 * 86400000, "total_topics": 10, "studied_topics": 4}],
            "sessions": [{"subject_id": "ar", "minutes": 25, "started_at": today_ms},
                         {"subject_id": "ar", "minutes": 25, "started_at": today_ms + 1000},
                         {"subject_id": "ma", "minutes": 50, "started_at": today_ms + 2000},
                         {"subject_id": "ma", "minutes": 60, "started_at": old_ms}],
        }
        status, body = call("PUT", "/study", payload)
        check("2) PUT /study نجح", status == 200 and body.get("ok"), body)
        check("3) الأعداد اتخزنت صح",
              (body.get("subjects"), body.get("tasks"), body.get("exams"), body.get("sessions"))
              == (2, 2, 1, 4), body)

        status, body = call("GET", "/study?uid=u-study", token=None, internal=secret)
        check("4) GET /study بالسر الداخلي لوحده", status == 200 and body.get("ok"), status)
        tasks = body.get("tasks") or []
        check("5) الواجب المخلص مش بيرجع", len(tasks) == 1 and tasks[0]["task_id"] == "t1", tasks)
        check("6) الواجب فيه عنوان وتاريخ",
              tasks and tasks[0]["title"] == "واجب النحو" and tasks[0]["due_at"] == today_ms, tasks[:1])
        exams = body.get("exams") or []
        check("7) الامتحان راجع بعدّاد مواضيعه",
              len(exams) == 1 and exams[0]["studied_topics"] == 4 and exams[0]["total_topics"] == 10,
              exams)
        check("8) ساعات النهاردة = ١٠٠ دقيقة (٢٥+٢٥+٥٠)",
              (body.get("today") or {}).get("minutes") == 100, body.get("today"))
        check("9) توزيع المواد صح",
              (body.get("today") or {}).get("by_subject") == {"ar": 50, "ma": 50},
              (body.get("today") or {}).get("by_subject"))
        week = body.get("week") or {}
        check("10) جلسة من ١٢ يوم مش محسوبة في الأسبوع",
              week.get("minutes") == 100, week)
        start_ms = body.get("week_start")
        start_local = datetime.fromtimestamp(start_ms / 1000, now.tzinfo)
        check("11) بداية الأسبوع = السبت ٠٠:٠٠",
              start_local.weekday() == 5 and (start_local.hour, start_local.minute) == (0, 0),
              start_local.strftime("%A %H:%M"))

        status, body = call("GET", "/study?uid=u-study", token=None)
        check("12) GET /study من غير سر = 401", status == 401, status)
        status, _body = call("PUT", "/study", payload, token=None)
        check("13) PUT /study من غير توكن = 401", status == 401, status)

        status, body = call("POST", "/study/session",
                            {"uid": "u-study", "subject_id": "ar", "minutes": 25,
                             "started_at": today_ms + 5000}, token=None, internal=secret)
        check("14) البوت سجّل جلسة", status == 200 and body.get("inserted") is True, body)
        status, body = call("POST", "/study/session",
                            {"uid": "u-study", "subject_id": "ar", "minutes": 25,
                             "started_at": today_ms + 5000}, token=None, internal=secret)
        check("15) نفس الجلسة تاني مش بتتكرر", status == 200 and body.get("inserted") is False, body)

        status, body = call("POST", "/study/session",
                            {"sender": "u-study", "subject_id": "ma", "minutes": 30,
                             "started_at": today_ms + 7000})
        check("16) التطبيق كمان يقدر يسجل (بالتوكن)", status == 200 and body.get("inserted"), body)

        status, _body = call("POST", "/study/session",
                             {"uid": "u-study", "minutes": 0}, token=None, internal=secret)
        check("17) مدة صفر مرفوضة", status == 400, status)

        status, body = call("GET", "/study?uid=u-study", token=None, internal=secret)
        check("18) الساعات اتحدّثت بعد الجلسات (١٠٠+٢٥+٣٠=١٥٥)",
              (body.get("today") or {}).get("minutes") == 155, body.get("today"))

        # استبدال كامل: واجب واحد بس
        payload["tasks"] = [payload["tasks"][0]]
        status, body = call("PUT", "/study", payload)
        status, body = call("GET", "/study?uid=u-study", token=None, internal=secret)
        check("19) الرفع بيستبدل مش بيضيف", len(body.get("tasks") or []) == 1, body.get("tasks"))
        check("20) الجلسات ما اتكررتش بعد الرفع التاني",
              (body.get("today") or {}).get("minutes") == 155, body.get("today"))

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
