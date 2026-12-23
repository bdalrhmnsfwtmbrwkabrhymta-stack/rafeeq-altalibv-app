#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""اختبار تكامل حقيقي: بوت متعلم ضد سيرفر متعلم (server.py) شغال فعلاً."""
import importlib.util
import json
import os
import shutil
import subprocess
import sys
import time
import urllib.error
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = "/tmp/rafiq-bot-e2e"
PORT = 18088
BASE = "http://127.0.0.1:%d" % PORT
TOKEN = "e2etoken"
results = []
sent = []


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
        healthy = False
        for _ in range(60):
            time.sleep(0.25)
            status, _body = call("GET", "/health", token=None)
            if status == 200:
                healthy = True
                break
        check("1) السيرفر قام", healthy, status)
        if not healthy:
            print(open(os.path.join(ROOT, "out.log"), encoding="utf-8", errors="replace").read()[-2000:])
            return 1

        # البوت بيقرا نفس السر اللي السيرفر عمله
        secret = open(os.path.join(ROOT, "internal.secret"), encoding="utf-8").read().strip()
        check("2) السر الداخلي موجود", len(secret) >= 16, len(secret))

        os.environ.update({
            "RAFIQ_HOME": ROOT,
            "RAFIQ_BOT_DB": os.path.join(ROOT, "bot.db"),
            "RAFIQ_BOT_LOG": os.path.join(ROOT, "bot.log"),
            "RAFIQ_BOT_CONTENT": os.path.join(HERE, "content"),
            "RAFIQ_SERVER": BASE,
        })
        spec = importlib.util.spec_from_file_location("mutaalim_bot_e2e", os.path.join(HERE, "bot.py"))
        bot = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(bot)
        bot.TOKEN = "e2etoken"
        bot.tg = lambda method, **params: (sent.append((method, params)) or {"message_id": 1})
        check("3) البوت قرا السر من نفس الملف", bot.SECRET == secret)

        # التطبيق بيطلب كود
        status, body = call("POST", "/link/code", {"sender": "firebase-uid-e2e"})
        code = (body or {}).get("code") or ""
        check("4) /link/code رجّع كود", status == 200 and len(code) == 8, "%s %s" % (status, code))
        check("5) فيه deep_link للبوت",
              "motaaalim_helper_bot" in ((body or {}).get("deep_link") or ""),
              (body or {}).get("deep_link"))

        # الطالب بيدوس الرابط → البوت بياخد الكود
        moment = bot.datetime.strptime("2026-12-23 10:00", "%Y-%m-%d %H:%M")
        if bot.TZINFO:
            moment = moment.replace(tzinfo=bot.TZINFO)
        bot.BOT_NOW = int(moment.timestamp())

        class Clock:
            def time(self):
                return bot.BOT_NOW

            def sleep(self, _seconds):
                return None

        bot.time = Clock()
        bot.handle_update({"update_id": 1, "message": {
            "chat": {"id": 9001, "type": "private", "first_name": "طالب"}, "text": "/start " + code}})
        row = bot.get_chat(9001)
        check("6) البوت ربط الشات بالـuid الحقيقي",
              bool(row) and row["uid"] == "firebase-uid-e2e", row["uid"] if row else None)

        # ---- الشات اللي رقمه 10 خانات (زي تليجرام الحقيقي) ----
        BIG_CHAT = 7812345678
        status, body = call("POST", "/link/code", {"sender": "firebase-uid-big"})
        big_code = (body or {}).get("code") or ""
        check("6ب) كود تاني لحساب تاني", status == 200 and len(big_code) == 8, (status, big_code))

        sent.clear()
        bot.handle_update({"update_id": 2, "message": {
            "chat": {"id": BIG_CHAT, "type": "private", "first_name": "طالب٢"},
            "text": "/start " + big_code}})
        big_row = bot.get_chat(BIG_CHAT)
        check("6ج) شات رقمه 10 خانات يتربط عادي (كان بيرجع chat_id لازم رقم)",
              bool(big_row) and big_row["uid"] == "firebase-uid-big",
              (big_row["uid"] if big_row else None,
               [p.get("text", "")[:60] for _m, p in sent]))

        sent.clear()
        bot.handle_update({"update_id": 3, "message": {
            "chat": {"id": BIG_CHAT, "type": "private", "first_name": "طالب٢"},
            "text": "/start"}})
        texts = [p.get("text") or "" for _m, p in sent]
        check("6د) /start لوحده بيرحّب ومابيحاولش ربط بكود مش كود",
              texts and "أهلاً بيك" in texts[0] and not any("مش قادر أربط" in t for t in texts),
              texts[:1])

        # التطبيق بيرفع الجدول
        status, body = call("PUT", "/schedule", {"sender": "firebase-uid-e2e", "sessions": [
            {"day": 5, "subject": "رياضة", "start": "17:00", "end": "18:00", "note": "", "room": ""},
        ]})
        check("7) التطبيق رفع الجدول", status == 200, "%s %s" % (status, body))

        # البوت بيقرا الجدول من السيرفر
        sessions = bot.schedule_for("firebase-uid-e2e")
        check("8) البوت شاف الجدول", len(sessions) == 1 and sessions[0].get("subject") == "رياضة",
              sessions)

        sent.clear()
        bot.handle_update({"update_id": 2, "message": {
            "chat": {"id": 9001, "type": "private", "first_name": "طالب"}, "text": "/today"}})
        check("9) /today جاب جلسة النهاردة من السيرفر",
              any("رياضة" in (p.get("text") or "") for _m, p in sent),
              [p.get("text", "")[:30] for _m, p in sent])

        # تذكير الجلسة في معادها
        sent.clear()
        late = bot.datetime.strptime("2026-12-23 17:00", "%Y-%m-%d %H:%M")
        if bot.TZINFO:
            late = late.replace(tzinfo=bot.TZINFO)
        bot.BOT_NOW = int(late.timestamp())
        bot.tick()
        check("10) تذكير الجلسة اتبعت في معادها",
              any("معاد المذاكرة" in (p.get("text") or "") and "رياضة" in (p.get("text") or "")
                  for _m, p in sent))

        # التطبيق بيرفع الواجبات والساعات
        now_ms = int(time.time() * 1000)
        status, body = call("PUT", "/study", {"sender": "firebase-uid-e2e",
            "subjects": [{"id": "ar", "name": "عربي", "target_weekly_hours": 6}],
            "tasks": [{"id": "t1", "subject_id": "ar", "title": "واجب النحو",
                       "due_at": now_ms, "priority": "HIGH", "done": False}],
            "exams": [{"id": "e1", "subject_id": "ar", "title": "امتحان الشهر",
                       "at": now_ms + 3 * 86400000, "total_topics": 10, "studied_topics": 4}],
            "sessions": [{"subject_id": "ar", "minutes": 25, "started_at": now_ms - 3600000}]})
        check("12) التطبيق رفع الواجبات والساعات", status == 200 and body.get("tasks") == 1, body)

        bot._STUDY_CACHE.clear()
        sent.clear()
        bot.handle_update({"update_id": 3, "message": {
            "chat": {"id": 9001, "type": "private", "first_name": "طالب"}, "text": "/homework"}})
        check("13) /homework جاب الواجب من السيرفر",
              any("واجب النحو" in (p.get("text") or "") for _m, p in sent),
              [p.get("text", "")[:40] for _m, p in sent])

        sent.clear()
        bot.handle_update({"update_id": 4, "message": {
            "chat": {"id": 9001, "type": "private", "first_name": "طالب"}, "text": "/report"}})
        check("14) /report فيه الساعات من السيرفر",
              any("ساعة" in (p.get("text") or "") and "جلسة" in (p.get("text") or "")
                  for _m, p in sent), [p.get("text", "")[:60] for _m, p in sent])

        # مؤقت ٢٥ دقيقة → تسجيل في السيرفر
        sent.clear()
        bot.handle_update({"update_id": 5, "message": {
            "chat": {"id": 9001, "type": "private", "first_name": "طالب"}, "text": "/timer عربي"}})
        check("15) المؤقت بدأ", any("بدأنا 25 دقيقة" in (p.get("text") or "") for _m, p in sent))
        bot.BOT_NOW = bot.BOT_NOW + 26 * 60
        bot.tick()
        sent.clear()
        bot.handle_update({"update_id": 6, "callback_query": {
            "id": "cb9", "data": "timer_done",
            "message": {"chat": {"id": 9001, "type": "private"}}}})
        check("16) الجلسة اتسجلت في السيرفر",
              any("سجّلت 25 دقيقة" in (p.get("text") or "") for _m, p in sent),
              [p.get("text", "")[:60] for _m, p in sent])
        status, body = call("GET", "/study?uid=firebase-uid-e2e", token=None, internal=secret)
        check("17) الساعات زادت في السيرفر",
              (body.get("today") or {}).get("minutes") == 50,
              body.get("today"))

        # /link/lookup بيرجّع نفس الـuid
        status, body = call("GET", "/link/lookup?chat_id=9001", token=None, internal=secret)
        check("11) /link/lookup بيرجّع نفس الربط",
              status == 200 and (body or {}).get("uid") == "firebase-uid-e2e", body)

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
