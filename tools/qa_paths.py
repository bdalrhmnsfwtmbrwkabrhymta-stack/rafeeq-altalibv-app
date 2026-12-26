#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
qa_paths.py — مسارات المستخدم الحقيقية على المحاكي، على نفس الـAPK اللي
المستخدم نزّله (مش على نسخة مبنية في الـjob).

بيغطي: تسجيل الدخول، دفعاتي (قراءة من السيرفر)، الوضع الداكن، المؤقت،
صوت فهيم من السيرفر (/tts)، والويدجتس (فحص التسجيل + شاشة الإضافة).

بيطلع qa-paths/paths_report.txt + صورة لكل خطوة.
البنود اللي مش قابلة للتحقق الآلي بتتسجل INFO بدليلها — مش PASS.
"""

import argparse
import os
import re
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import qa_batches as Q  # noqa: E402

INFO = []


def info(n, title, evidence):
    INFO.append((n, title, "INFO", evidence))
    Q.note("بند %s: %s → INFO %s" % (n, title, evidence))


def tap_desc(desc, wait=2.0):
    nodes = Q.dump_ui()
    n = next((x for x in nodes if x.get("desc") == desc), None)
    if not n:
        return False
    Q.sh("adb shell input tap %d %d" % (n["cx"], n["cy"]))
    time.sleep(wait)
    return True


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="qa-paths")
    ap.add_argument("--repo", default=".")
    ap.add_argument("--project", default="gen-lang-client-0819404609")
    ap.add_argument("--database", default="ai-studio-android-rafeeqal-2a1cdf27-b344-4f10-b858-04c53610ba1d")
    ap.add_argument("--server", default="https://2009.tail8bfb3b.ts.net")
    args = ap.parse_args()

    Q.OUT = args.out
    os.makedirs(Q.OUT, exist_ok=True)

    api_key = Q.load_api_key(args.repo)
    if not api_key:
        Q.note("مفيش API key — وقفت")
        return 2

    stamp = time.strftime("%H%M%S")
    email = "qa.paths.%s@example.com" % stamp
    pw = "QaTest!%s" % stamp
    code, body = Q.sign_up(api_key, email, pw)
    Q.note("حساب المسارات: %s %s" % (code, body.get("localId", body)))
    if code != 200:
        return 2
    uid = body["localId"]
    token = body["idToken"]
    Q.seed_user_profile(api_key, token, uid, "مسار اختبار", "01000000009",
                        args.project, args.database)

    try:
        with Q.item(1, "تسجيل الدخول"):
            Q.login(email, pw)
            Q.shot("paths_login")
            ok = bool(Q.find(Q.dump_ui(), "الرئيسية", "دفعات", "مركز الألعاب"))
            Q.record(1, "تسجيل الدخول", ok, "نص الشاشة: %s" % Q.screen_texts()[:160])

        with Q.item(2, "دفعاتي (قراءة من السيرفر)"):
            opened = Q.open_batches()
            Q.shot("paths_batches")
            txt = Q.screen_texts()
            srv_code, srv_body = Q.srv_get("/batch", token)
            Q.record(2, "دفعاتي (قراءة من السيرفر)", opened,
                     "فتح=%s · سيرفر=%s · نص: %s" % (opened, srv_code, txt[:140]))

        with Q.item(3, "الوضع الداكن"):
            Q.tap_text("القائمة", "☰", optional=True, wait=1.5)
            got_settings = Q.tap_text("الإعدادات", wait=2.5, optional=True)
            if not got_settings:
                Q.tap_when("الإعدادات", timeout=10, optional=True)
            dark = Q.tap_text("داكن", wait=2.5, optional=True)
            Q.shot("paths_dark")
            Q.tap_text("فاتح", wait=2.0, optional=True)
            Q.record(3, "الوضع الداكن", dark, "إعدادات=%s · داكن=%s" % (got_settings, dark))

        with Q.item(4, "المؤقت (بدء/إيقاف)"):
            Q.tap_text("الرئيسية", optional=True, wait=2.5)
            opened = Q.tap_text("المؤقت", wait=3, optional=True)
            Q.shot("paths_timer")
            started = Q.tap_text("ابدأ", "بدء", "تشغيل", wait=3, optional=True)
            time.sleep(4)
            Q.shot("paths_timer_running")
            stopped = Q.tap_text("إيقاف", "وقف", "إنهاء", wait=2.5, optional=True)
            Q.record(4, "المؤقت (بدء/إيقاف)", opened and started,
                     "فتح=%s · بدء=%s · إيقاف=%s" % (opened, started, stopped))

        with Q.item(5, "صوت فهيم من السيرفر (/tts)"):
            Q.tap_text("الرئيسية", optional=True, wait=2.5)
            opened = tap_desc("فهيم", wait=3) or Q.tap_text("فهيم", wait=3, optional=True)
            Q.shot("paths_fahim")
            typed = False
            if opened:
                f = Q.find(Q.dump_ui(), "اكتب", "رسالة", "اسأل")
                if f:
                    Q.sh("adb shell input tap %d %d" % (f["cx"], f["cy"]))
                    time.sleep(0.8)
                    Q.type_text("مرحبا")
                    typed = True
                    Q.tap_text("إرسال", wait=2, optional=True)
            time.sleep(12)
            Q.shot("paths_fahim_reply")
            # أي نداء صوت من التطبيق بيسيب أثر في لوج ServerSpeech
            rc, log, _ = Q.sh("adb logcat -d -s ServerSpeech:* | tail -20")
            spoke = "tts ok bytes=" in (log or "")
            if not spoke:
                Q.tap_text("استمع", "سماع", "🔊", wait=2, optional=True)
                time.sleep(8)
                rc, log, _ = Q.sh("adb logcat -d -s ServerSpeech:* | tail -20")
                spoke = "tts ok bytes=" in (log or "")
            Q.record(5, "صوت فهيم من السيرفر (/tts)", opened and spoke,
                     "فتح=%s · كتابة=%s · tts=%s · لوج: %s"
                     % (opened, typed, spoke, (log or "").strip()[-120:]))

        with Q.item(6, "الويدجتس (تسجيل المزوّدين)"):
            rc, dump, _ = Q.sh("adb shell dumpsys appwidget | grep -a -A2 'com.aistudio.rafiqaltalib' | head -40")
            providers = sorted(set(re.findall(r"com\.aistudio\.rafiqaltalib\.app\.tlzqbp/[A-Za-z0-9_.]+",
                                              dump or "")))
            Q.shot("paths_home_after")
            Q.record(6, "الويدجتس (تسجيل المزوّدين)", len(providers) >= 5,
                     "مزوّدين=%d %s" % (len(providers), ", ".join(p.split("/")[-1] for p in providers)[:200]))
            info(6.1, "إضافة ودجت على الهوم بالضغط المطوّل",
                 "مش آلي: محتاج تفاعل مع اللانشر (سحب وإفلات). اللي اتأكد: المزوّدين مسجلين في النظام.")

        with Q.item(8, "فتح شاشة الأذان (مفيش كراش)"):
            # الكراش اللي المستخدم بعته في 960: LazyColumn جوه Column(verticalScroll)
            # بيرمي IllegalStateException لحظة الفتح. البند ده بيفتح الشاشة
            # ويتأكد إن التطبيق لسه في المقدمة وإن مفيش FATAL، وبيقيس زمن الفتح
            # من اللوج اللي الشاشة بتكتبه بنفسها.
            Q.sh("adb logcat -c")
            Q.tap_text("الرئيسية", optional=True, wait=2.5)
            Q.tap_text("صلاة الفجر", "صلاة الظهر", "صلاة العصر", "صلاة المغرب",
                       "صلاة العشاء", "المواقيت", optional=True, wait=3)
            Q.tap_text("مواقيت الصلاة", optional=True, wait=3)
            time.sleep(2)
            found = False
            for _ in range(10):
                if Q.find(Q.dump_ui(), "أصوات الأذان", "صوت ·", "اختيار"):
                    found = True
                    break
                Q.sh("adb shell input swipe 540 1500 540 700 300")
                time.sleep(1.2)
            Q.shot("paths_adhan")
            alive = Q.app_in_foreground()
            rc, crash, _ = Q.sh("adb logcat -d | grep -a 'FATAL EXCEPTION' -A6 | head -20")
            rc, tlog, _ = Q.sh("adb logcat -d -s AdhanCatalog:* | tail -5")
            import re as _re
            m = _re.search(r"screen open: (\d+) voices in (\d+)ms", tlog or "")
            voices = int(m.group(1)) if m else -1
            ms = int(m.group(2)) if m else -1
            Q.record(8, "فتح شاشة الأذان (مفيش كراش)",
                     alive and found and not (crash or "").strip() and voices > 0,
                     "شغال=%s · لقيت القائمة=%s · كراش=%s · أصوات=%s · فتح في=%sms"
                     % (alive, found, bool((crash or "").strip()), voices, ms))

        with Q.item(7, "الشات: أدوات الرفع والتسجيل"):
            Q.shot("paths_chat_tools")
            txt = Q.screen_texts()
            info(7, "رفع ملف / تسجيل صوتي",
                 "الشاشة الحالية: %s" % txt[:200])

    finally:
        rc, out, _ = Q.sh("adb logcat -d -b crash 2>/dev/null | tail -80")
        if out.strip():
            Q.note("CRASHBUFFER:\n%s" % out[-2000:])
        Q.fs_delete_doc(api_key, token, args.project, args.database, "users/" + uid)
        code_del, body_del = Q.delete_account(api_key, token)
        Q.note("تنضيف الحساب: %s %s" % (code_del, body_del))

        rows = ["| # | البند | النتيجة | الدليل |", "|---|---|---|---|"]
        for n, title, status, ev in sorted(Q.RESULTS + INFO, key=lambda r: float(str(r[0]))):
            rows.append("| %s | %s | %s | %s |" % (n, title, status, ev.replace("|", "/")[:140]))
        fails = [r for r in Q.RESULTS if r[2] == "FAIL"]
        rows.append("")
        rows.append("PASS: %d / %d — FAIL: %d"
                    % (len(Q.RESULTS) - len(fails), len(Q.RESULTS), len(fails)))
        path = os.path.join(Q.OUT, "paths_report.txt")
        with open(path, "w", encoding="utf-8") as f:
            f.write("\n".join(rows) + "\n\n" + "\n".join(Q.REPORT))
        Q.note("التقرير: %s" % path)
        for line in rows:
            Q.note(line)
        return 0 if not fails else 1


if __name__ == "__main__":
    sys.exit(main())
