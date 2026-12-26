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
        for route in ROUTES:
            Q.sh("adb logcat -c")
            open_route(route)
            shot_name = re.sub(r"[^A-Za-z0-9_.-]+", "_", route)
            Q.shot("screen_" + shot_name)
            alive = Q.app_in_foreground()
            rc, crash, _ = Q.sh("adb logcat -d | grep -a 'FATAL EXCEPTION' -A4 | head -12")
            t = texts()
            empty = len([x for x in t if len(x) > 2]) <= 2
            status = "OK"
            if (crash or "").strip():
                status = "CRASH"
            elif not alive:
                status = "NOT_OPEN"
            elif empty:
                status = "EMPTY"
            note = " | ".join(t[:4])[:120]
            rows.append((route, status, note))
            Q.note("شاشة %s → %s %s" % (route, status, note))
    finally:
        Q.fs_delete_doc(api_key, token, args.project, args.database, "users/" + uid)
        Q.delete_account(api_key, token)
        lines = ["| الشاشة | الحالة | ملاحظة |", "|---|---|---|"]
        for r, s, n in rows:
            lines.append("| %s | %s | %s |" % (r, s, n.replace("|", "/")))
        bad = [r for r in rows if r[1] != "OK"]
        lines.append("")
        lines.append("الشاشات: %d · سليمة: %d · فيها مشكلة: %d"
                     % (len(rows), len(rows) - len(bad), len(bad)))
        p = os.path.join(Q.OUT, "screens_report.txt")
        with open(p, "w", encoding="utf-8") as f:
            f.write("\n".join(lines) + "\n")
        Q.note("التقرير: %s" % p)
        for line in lines:
            Q.note(line)
    return 0


if __name__ == "__main__":
    sys.exit(main())
