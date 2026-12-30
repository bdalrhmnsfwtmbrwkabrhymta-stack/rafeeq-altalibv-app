#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
qa_screens.py — يفتح كل وجهة في التطبيق على المحاكي، يصوّرها، ويسجّل حالتها.

بيروح لكل route عن طريق `am start --es NAVIGATE_TO <route>`
(MainActivity بتقرا الـextra ده وبتوجّه الشاشة)، وبعدها بيصوّر ويقرا شجرة
الـUI وبيدوّر على FATAL في اللوج.

بيطلع:
    screens/<route>.png        صورة لكل شاشة
    screens/screens_report.txt جدول: الشاشة / الحالة / ملاحظة
"""

import argparse
import os
import re
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import qa_batches as Q  # noqa: E402

ROUTES = [
    "home", "library", "shantaty", "lectures_section", "book_trainer", "games",
    "educational_games_hub", "plans", "tools", "account", "telegram_link", "irab",
    "calculator", "tasks", "home_challenges", "quests", "schedule",
    "study_schedule_ai", "pomodoro", "chemistry", "english_learning",
    "computer_learning", "courses", "flashcards", "notes", "whiteboard",
    "pdf_studio", "grade_selection", "prayer", "qibla", "afkar_mutallim",
    "dofaati", "study_tools", "study_timer", "study_inheritance", "study_irab",
    "study_dictionary", "study_scanner", "study_files", "study_translator",
    "study_gpa", "zakat", "god_names", "azkar", "quran", "quran_audio", "ai",
    "fahim_whiteboard", "copy", "dictionary", "numbers", "documents",
    "brain_games", "chess", "habits", "memory_book", "idea_vault",
    "image_ocr_summary", "addons", "notification_reliability_check",
    "app_diagnostics", "settings", "app_theme", "app_look", "app_sound",
    "app_widgets", "onboarding", "exam_simulator", "login", "register",
    "feedback", "subscription", "privacy",
]


def open_route(route, wait=2.6):
    Q.sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO %s"
         % (Q.PKG, route))
    time.sleep(wait)


def texts():
    return [n["text"] for n in Q.dump_ui() if n["text"]]


def _tap_node(nodes, n, wait=1.5):
    pt = Q.tap_point_of(nodes, n)
    if not pt:
        return False
    Q.sh("adb shell input tap %d %d" % (pt[0], pt[1]))
    time.sleep(wait)
    return True


def walk_rooms(rows):
    """القاعة: الهَب + الأربع خطوات + جوّه القاعة.

    المسار `challenge_rooms` بيفتح الهَب بس. المعالج والقاعة حالة داخلية في
    ChallengeRoomsHost مش routes، فبندخل بالدوس زي المستخدم — عشان الصورة
    تكون للشاشة الحقيقية مش لشاشة مقطوعة.
    """
    def snap(name):
        clean = dismiss_dialogs()
        Q.shot("screen_" + name + ("" if clean else "_DIALOG"))
        if not clean:
            rows.append((name, "DIALOG", "Dialog فوق الشاشة"))
        t = texts()
        rows.append((name, "OK", " | ".join(t[:5])[:140]))
        Q.note("شاشة %s → %s" % (name, " | ".join(t[:5])[:140]))

    open_route("challenge_rooms", wait=4.0)
    snap("rooms_hub")

    if not Q.tap_text("اعمل قعدة", wait=3.0):
        rows.append(("rooms_wizard", "NOT_OPEN", "مالقيتش زر «اعمل قعدة»"))
        return
    snap("rooms_wizard_1_name")

    nodes = Q.dump_ui()
    node = Q.find_tag(nodes, "input_room_name")
    if node is not None:
        _tap_node(nodes, node, 1.0)
        Q.type_text("QA Screens Room")
        time.sleep(1.0)
        snap("rooms_wizard_1_typed")
    Q.tap_text("التالي", wait=2.5)
    snap("rooms_wizard_2_seats")

    seat = Q.find_tag(Q.dump_ui(), "seat_2")
    if seat is not None:
        _tap_node(Q.dump_ui(), seat, 1.5)
    snap("rooms_wizard_2_selected")
    Q.tap_text("التالي", wait=2.5)
    snap("rooms_wizard_3_character")

    Q.tap_text("احفظ شخصيتي", wait=10.0)
    snap("rooms_wizard_4_code")
    Q.tap_text("ادخل القعدة", wait=8.0)
    time.sleep(6.0)
    snap("rooms_inside")

    # لوحة الشات: الشريط الرفيع بيفتح اللوحة
    Q.tap_text("الشات", wait=2.5, optional=True)
    snap("rooms_inside_chat")
    # رفع الإيد + التفاعلات — عشان تبان في الصورة مش في الكود
    Q.tap_text("ارفع إيدك", wait=2.0, optional=True)
    Q.tap_text("✋", "👏", "❤️", wait=1.5, optional=True)
    snap("rooms_inside_hand")


# ---- شيت أول تشغيل: «نظام إنذار ذكي وتثبيت الإشعارات» ----
# MainActivity بيظهره مرة واحدة أول تشغيل، وبيكتب البريف
# smart_notification_dialog_seen_or_skipped = true **قبل** ما يعرضه. يعني
# إعادة تشغيل التطبيق كفاية تقفله للأبد — مش محتاجين دوسة.
# المشكلة في رن ٥: الشيت فضل مفتوح فوق كل الـroutes (am start مابيعيدش
# تركيب الـactivity)، فكل الـ٨٣ صورة طلعت بنفس الشيت فوقها.
DIALOG_TITLE = ("نظام إنذار ذكي", "تثبيت الإشعارات")
DIALOG_BUTTONS = ("تخطي الآن والمتابعة", "تخطي الآن", "إغلاق", "متابعة",
                  "لاحقًا", "لاحقا", "تخطي", "ليس الآن", "مش دلوقتي")


def dialog_present():
    nodes = Q.dump_ui()
    for t in DIALOG_TITLE:
        if Q.find(nodes, t) is not None:
            return True
    return Q.find(nodes, "تخطي الآن والمتابعة") is not None


def dismiss_dialogs(tries=3):
    """يقفل أي Dialog فوق الشاشة. True = الشاشة نضيفة."""
    for _ in range(tries):
        if not dialog_present():
            return True
        if not Q.tap_text(*DIALOG_BUTTONS, optional=True, wait=2.0):
            break
        time.sleep(1.0)
    return not dialog_present()


def clear_first_run_dialog():
    """بيفتح الرئيسية مرة، يقفل الشيت، ولو لسه ظاهر بيعيد تشغيل التطبيق."""
    open_route("home", wait=4.5)
    if dismiss_dialogs():
        return True
    Q.note("الشيت لسه ظاهر — إعادة تشغيل التطبيق (البريف بيتحفظ أول ما يظهر)")
    Q.sh("adb shell am force-stop %s" % Q.PKG)
    time.sleep(2.0)
    open_route("home", wait=5.0)
    return dismiss_dialogs()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="screens")
    ap.add_argument("--repo", default=".")
    ap.add_argument("--project", default="gen-lang-client-0819404609")
    ap.add_argument("--database", default="ai-studio-android-rafeeqal-2a1cdf27-b344-4f10-b858-04c53610ba1d")
    args = ap.parse_args()

    Q.OUT = args.out
    os.makedirs(Q.OUT, exist_ok=True)

    api_key = Q.load_api_key(args.repo)
    if not api_key:
        Q.note("مفيش API key — وقفت")
        return 2
    stamp = time.strftime("%H%M%S")
    email = "qa.screens.%s@example.com" % stamp
    pw = "QaTest!%s" % stamp
    code, body = Q.sign_up(api_key, email, pw)
    Q.note("حساب الشاشات: %s %s" % (code, body.get("localId", body)))
    if code != 200:
        return 2
    uid, token = body["localId"], body["idToken"]
    Q.seed_user_profile(api_key, token, uid, "فحص الشاشات", "01000000010",
                        args.project, args.database)

    rows = []
    try:
        Q.login(email, pw)
        first_clean = clear_first_run_dialog()
        rows.append(("first_run_dialog",
                     "OK" if first_clean else "DIALOG",
                     "شيت أول تشغيل اتقفل" if first_clean else "شيت أول تشغيل لسه فوق الشاشة"))
        Q.note("شيت أول تشغيل: %s" % ("اتقفل" if first_clean else "لسه ظاهر"))
        for route in ROUTES:
            Q.sh("adb logcat -c")
            open_route(route)
            shot_name = re.sub(r"[^A-Za-z0-9_.-]+", "_", route)
            clean = dismiss_dialogs()
            Q.shot("screen_" + shot_name + ("" if clean else "_DIALOG"))
            alive = Q.app_in_foreground()
            rc, crash, _ = Q.sh("adb logcat -d | grep -a 'FATAL EXCEPTION' -A4 | head -12")
            t = texts()
            empty = len([x for x in t if len(x) > 2]) <= 2
            status = "OK"
            if (crash or "").strip():
                status = "CRASH"
            elif not alive:
                status = "NOT_OPEN"
            elif not clean:
                status = "DIALOG"
            elif empty:
                status = "EMPTY"
            note = " | ".join(t[:4])[:120]
            rows.append((route, status, note))
            Q.note("شاشة %s → %s %s" % (route, status, note))
        try:
            walk_rooms(rows)
        except Exception as exc:  # noqa: BLE001
            rows.append(("rooms_walk", "CRASH", str(exc)[:140]))
            Q.note("مسار القاعة وقع: %s" % exc)
    finally:
        Q.fs_delete_doc(api_key, token, args.project, args.database, "users/" + uid)
        Q.delete_account(api_key, token)
        lines = ["| الشاشة | الحالة | ملاحظة |", "|---|---|---|"]
        for r, s, n in rows:
            lines.append("| %s | %s | %s |" % (r, s, n.replace("|", "/")))
        bad = [r for r in rows if r[1] != "OK"]
        dialogs = [r for r in rows if r[1] == "DIALOG"]
        dialog_gate = bool(rows) and len(dialogs) * 10 > len(rows)
        lines.append("")
        lines.append("الشاشات: %d · سليمة: %d · فيها مشكلة: %d"
                     % (len(rows), len(rows) - len(bad), len(bad)))
        p = os.path.join(Q.OUT, "screens_report.txt")
        with open(p, "w", encoding="utf-8") as f:
            f.write("\n".join(lines) + "\n")
        Q.note("التقرير: %s" % p)
        for line in lines:
            Q.note(line)
        if dialog_gate:
            Q.note("فشل: %d من %d صورة فيها Dialog فوقها (أكتر من ١٠٪)"
                   % (len(dialogs), len(rows)))
            return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
