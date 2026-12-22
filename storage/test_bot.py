#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""اختبار بوت متعلم — من غير تليجرام ومن غير نت (كل النداءات متعمولة)."""
import importlib.util
import json
import os
import shutil
import sys
import urllib.parse

ROOT = "/tmp/rafiq-bot-test"
shutil.rmtree(ROOT, ignore_errors=True)
os.makedirs(os.path.join(ROOT, "rafiq-server"), exist_ok=True)
with open(os.path.join(ROOT, "rafiq-server", "telegram.token"), "w") as handle:
    handle.write("testtoken\n")
with open(os.path.join(ROOT, "rafiq-server", "internal.secret"), "w") as handle:
    handle.write("testsecret\n")

os.environ.update({
    "RAFIQ_HOME": os.path.join(ROOT, "rafiq-server"),
    "RAFIQ_BOT_DB": os.path.join(ROOT, "bot.db"),
    "RAFIQ_BOT_LOG": os.path.join(ROOT, "bot.log"),
    "RAFIQ_BOT_CONTENT": "/workspace/storage/content",
})

spec = importlib.util.spec_from_file_location("mutaalim_bot", "/workspace/storage/bot.py")
bot = importlib.util.module_from_spec(spec)
spec.loader.exec_module(bot)

results = []
sent = []


class Clock:
    def __init__(self, stamp):
        self.stamp = stamp

    def time(self):
        return self.stamp

    def sleep(self, _seconds):
        return None


def check(name, ok, detail=""):
    results.append((name, ok, detail))
    print(("PASS " if ok else "FAIL ") + name + (("  |  " + str(detail)) if detail else ""))


DIACRITICS = "\u064b\u064c\u064d\u064e\u064f\u0650\u0651\u0652\u0653\u0654\u0655\u0656\u0657\u0658\u0670\u0640\u06e1\u06e2\u06e5\u06e6\u06ed"


def bare(text):
    """شيل التشكيل ووحّد الألف المقصورة/الوصلة عشان المقارنة."""
    return "".join(ch for ch in (text or "") if ch not in DIACRITICS).replace("\u0671", "\u0627")


def texts(chat=None):
    out = []
    for _m, params in sent:
        if chat is not None and (params.get("chat_id") != chat):
            continue
        out.append(params.get("text") or params.get("caption") or "")
    return out


def last():
    return texts()[-1] if sent else ""


SCHEDULE = {"u1": [{"day": 5, "subject": "عربي", "start": "17:00", "end": "18:00",
                    "note": "", "room": ""}]}


def fake_server(method, path, body=None):
    if path.startswith("/link/claim"):
        if (body or {}).get("code") == "GOODCODE":
            return {"ok": True, "uid": "u1"}
        return {"ok": False, "error": "الكود غلط"}
    if path.startswith("/schedule"):
        query = urllib.parse.urlsplit(path).query
        uid = urllib.parse.parse_qs(query).get("uid", [""])[0]
        return {"ok": True, "sessions": SCHEDULE.get(uid, [])}
    return {"ok": False, "error": "مسار مش معروف"}


def fake_tg(method, **params):
    sent.append((method, params))
    return {"message_id": len(sent)}


def fake_upload(method, chat_id, file_path, field="document", caption=""):
    sent.append((method, {"chat_id": chat_id, field: file_path, "caption": caption}))
    return {"message_id": len(sent), field: {"file_id": "FILEID-" + os.path.basename(file_path).upper()}}


bot.tg = fake_tg
bot.tg_upload = fake_upload
bot.server_call = fake_server
bot.TOKEN = "testtoken"
bot.SECRET = "testsecret"


def set_clock(text):
    moment = bot.datetime.strptime(text, "%Y-%m-%d %H:%M")
    if bot.TZINFO:
        moment = moment.replace(tzinfo=bot.TZINFO)
    bot.BOT_NOW = int(moment.timestamp())
    bot.time = Clock(bot.BOT_NOW)
    return moment


def message(chat_id, text, first_name="طالب"):
    return {"update_id": 1, "message": {"chat": {"id": chat_id, "type": "private",
                                                 "first_name": first_name}, "text": text}}


def callback(chat_id, data):
    return {"update_id": 2, "callback_query": {"id": "cb1", "data": data,
                                               "message": {"chat": {"id": chat_id, "type": "private"}}}}


def clear():
    sent.clear()


def main():
    set_clock("2026-12-23 10:00")   # الأربعاء (يوم ٥ في ترتيب التطبيق)

    # ١) ترحيب من غير كود
    clear()
    bot.handle_update(message(500, "/start"))
    check("1) /start من غير كود بيطلب الربط", any("تربط حسابك" in t for t in texts()), last()[:40])
    check("2) مفيش ربط اتسجل", bot.get_chat(500) is None or not bot.get_chat(500)["uid"])

    # ٢) كود غلط
    clear()
    bot.handle_update(message(500, "/start BADCODE1"))
    check("3) كود غلط بيرفض", any("مش قادر أربط" in t for t in texts()), last()[:50])

    # ٣) كود صح
    clear()
    bot.handle_update(message(500, "/start GOODCODE"))
    row = bot.get_chat(500)
    check("4) الربط نجح", row is not None and row["uid"] == "u1", row["uid"] if row else None)
    check("5) رسالة تأكيد الربط", any("تم ربط حسابك" in t for t in texts()))

    # ٤) كود كرسالة عادية (٨ حروف)
    clear()
    bot.handle_update(message(501, "GOODCODE"))
    row2 = bot.get_chat(501)
    check("6) كود كرسالة عادية بيربط كمان", row2 is not None and row2["uid"] == "u1")

    # ٥) /today و /schedule
    clear()
    bot.handle_update(message(500, "/today"))
    check("7) /today بيعرض جلسة النهاردة", any("عربي" in t and "17:00" in t for t in texts()), last()[:60])
    clear()
    bot.handle_update(message(500, "/schedule"))
    check("8) /schedule بيعرض الأسبوع", any("الأربعاء" in t and "عربي" in t for t in texts()), last()[:60])

    # ٦) أذكار الصباح مرة واحدة في اليوم
    clear()
    set_clock("2026-12-23 07:00")
    bot.tick()
    morning = [t for t in texts() if "أذكار الصباح" in t]
    check("9) أذكار الصباح اتبعتت", len(morning) >= 1, len(morning))
    check("10) آية الكرسي اتبعتت معاها",
          any("القيوم" in bare(t) for t in texts()))
    clear()
    set_clock("2026-12-23 07:05")
    bot.tick()
    check("11) مش بتتبعت تاني نفس اليوم", not any("أذكار الصباح" in t for t in texts()))

    # ٧) المساء + الصلاة على النبي
    clear()
    set_clock("2026-12-23 17:00")
    bot.tick()
    check("12) أذكار المساء اتبعتت", any("أذكار المساء" in t for t in texts()))
    check("13) الصلاة على النبي اتبعتت", any("صلي على النبي" in t for t in texts()))
    check("14) تذكير الجلسة اتبعت في معادها",
          any("معاد المذاكرة" in t and "عربي" in t for t in texts()))

    # ٨) النق بعد ٢٠ دقيقة
    clear()
    set_clock("2026-12-23 17:21")
    bot.tick()
    check("15) النق اشتغل بعد ٢٠ دقيقة", any("لسه ما ذاكرتش" in t for t in texts()), last()[:50])

    # ٩) زرار «ذاكرت» بيوقف النق
    clear()
    bot.handle_update(callback(500, "done:17:00|عربي"))
    check("16) تأكيد المذاكرة بيرد", any("الله ينور" in t for t in texts()))
    clear()
    set_clock("2026-12-23 18:30")
    bot.tick()
    check("17) مفيش نق بعد التأكيد (للشات اللي أكّد)",
          not any("لسه ما ذاكرتش" in t for t in texts(chat=500)))

    # ١٠) زرار «بعد شوية» بيأجل
    clear()
    bot.handle_update(callback(501, "later:17:00|عربي"))
    check("18) «بعد شوية» بيرد", any("هفكّرك تاني" in t for t in texts()))
    clear()
    set_clock("2026-12-23 18:31")
    bot.tick()
    check("19) مفيش نق فوري بعد التأجيل", not any("لسه ما ذاكرتش" in t for t in texts()))

    # ١١) سقف النق ٦ مرات
    clear()
    day = "2026-12-23"
    bot.nag_create(501, day, "17:00|عربي")
    for step in range(8):
        set_clock("2026-12-23 %02d:%02d" % (19 + (step // 2), (step % 2) * 30))
        bot.tick()
    nag = bot.nag_row(501, day, "17:00|عربي")
    check("20) النق وقف عند ٦", nag["count"] == 6, nag["count"])
    check("21) رسالة الختام اتبعتت مرة للشات",
          sum(1 for t in texts(chat=501) if "بنتكلم بجد" in t) == 1,
          sum(1 for t in texts(chat=501) if "بنتكلم بجد" in t))

    # ١٢) /stop و /resume
    clear()
    bot.handle_update(message(500, "/stop"))
    set_clock("2026-12-24 07:00")
    bot.tick()
    check("22) /stop بيوقف كل حاجة للشات", not any("أذكار الصباح" in t for t in texts(chat=500)))
    bot.handle_update(message(500, "/resume"))
    clear()
    bot.tick()
    check("23) /resume بيرجّع التذكيرات", any("أذكار الصباح" in t for t in texts(chat=500)))

    # ١٣) الجمعة
    clear()
    set_clock("2026-12-25 08:00")   # الجمعة
    bot.tick()
    check("24) رسالة الجمعة اتبعتت", any("جمعة مباركة" in t for t in texts()))
    docs = [p.get("document") for m, p in sent if m == "sendDocument" and p.get("chat_id") == 500]
    check("25) الكهف اتبعت PDF", len(docs) == 1 and str(docs[0]).endswith("sura18.pdf"), docs)
    check("25b) الـfile_id اتخزن بعد أول إرسال",
          bot.kv_get("file_id:sura18_pdf") == "FILEID-SURA18.PDF", bot.kv_get("file_id:sura18_pdf"))
    clear()
    set_clock("2026-12-25 08:30")
    bot.tick()
    check("26) الجمعة مش بتتكرر نفس اليوم", not any("جمعة مباركة" in t for t in texts()))

    # الجمعة اللي بعدها: لازم يبعت بالـfile_id المحفوظ من غير رفع تاني
    clear()
    set_clock("2027-01-01 08:00")   # الجمعة الجاية
    bot.tick()
    docs = [p.get("document") for m, p in sent if m == "sendDocument" and p.get("chat_id") == 500]
    check("26b) الجمعة الجاية بالـfile_id من غير رفع",
          docs == ["FILEID-SURA18.PDF"], docs)

    # لو الـPDF مش موجود: يرجع للنص
    clear()
    bot.ASSETS_DIR = os.path.join(ROOT, "مفيش-أصول")
    set_clock("2027-01-08 08:00")
    bot.tick()
    check("26c) لو الـPDF مش موجود بيرجع لنص الكهف",
          any("﴿" in t for t in texts()) and not any(m == "sendDocument" for m, _p in sent))
    bot.ASSETS_DIR = "/workspace/storage/assets"

    # ١٤) شات مش متكلم في جروب
    clear()
    bot.handle_update({"update_id": 9, "message": {"chat": {"id": 777, "type": "group"}, "text": "/start"}})
    check("27) الجروبات بتتجاهل", not sent)

    # ١٥) المحتوى موجود وسليم
    kahf = bot.content("alkahf.txt")
    check("28) نص الكهف كامل ١١٠ آية", kahf.count("﴿") == 110, kahf.count("﴿"))
    check("29) آية الكرسي موجودة", "القيوم" in bare(bot.content("ayat_alkursi.txt")))
    check("30) المعوذات موجودة", bot.content("muawwidhat.txt").count("سورة") == 3)

    # ١٦) المنطقة الزمنية: البوت بيحسب القاهرة بنفسه
    check("31) المنطقة الزمنية Africa/Cairo", bot.TZINFO is not None and str(bot.TZINFO) == "Africa/Cairo",
          str(bot.TZINFO))
    from datetime import datetime as _dt, timezone as _tz
    bot.BOT_NOW = int(_dt(2026, 12, 23, 5, 0, tzinfo=_tz.utc).timestamp())   # ٧ ص بتوقيت القاهرة
    moment = bot.now()
    check("32) ٠٥:٠٠ UTC = ٠٧:٠٠ القاهرة", (moment.hour, moment.minute) == (7, 0),
          moment.strftime("%H:%M %Z"))
    bot.BOT_NOW = int(_dt(2026, 12, 22, 22, 0, tzinfo=_tz.utc).timestamp())  # منتصف ليل القاهرة
    check("33) اليوم بيتقلب على منتصف ليل القاهرة", bot.today_key() == "2026-12-23", bot.today_key())
    check("34) الأربعاء = يوم ٥ في التطبيق", bot.app_day(bot.now()) == 5, bot.app_day(bot.now()))

    passed = sum(1 for _, ok, _ in results if ok)
    print("\n== %d/%d نجحوا ==" % (passed, len(results)))
    failed = [name for name, ok, _ in results if not ok]
    if failed:
        print("فشلوا: " + " | ".join(failed))
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
