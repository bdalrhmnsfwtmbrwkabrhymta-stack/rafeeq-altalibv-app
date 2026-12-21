#!/usr/bin/env python3
"""مشي وظيفي على قسم الألعاب: مركز الألعاب ← مسار الوحدة ← مرحلة نلعبها فعليًا لحد النتيجة
← التأكد إن النجوم اتسجلت في UnitProgressStore ← كارت اللعبة في فهيم."""
import argparse
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from walk_dofaati import DEFAULT_PACKAGE, dump_xml, find, sh, shot, tap  # noqa: E402

SUMMARY_MARKERS = ("إعادة المحاولة", "الانتقال للمرحلة")
QUESTION_MARKERS = ("بوابة السؤال", "استعد لتحدي الزعيم")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="walk-games-output")
    ap.add_argument("--package", default=DEFAULT_PACKAGE)
    ap.add_argument("--play-seconds", type=int, default=150)
    args = ap.parse_args()
    os.makedirs(args.out, exist_ok=True)
    log_path = os.path.join(args.out, "walk_games.log")

    def log(message):
        print(message, flush=True)
        with open(log_path, "a", encoding="utf-8") as handle:
            handle.write(message + "\n")

    def open_route(route):
        sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO %s"
           % (args.package, route), timeout=60)
        time.sleep(5.0)

    def labels(limit=18):
        xml = dump_xml()
        seen = []
        for line in xml.split('text="'):
            label = line.split('"')[0].strip()
            if label and label not in seen:
                seen.append(label)
            if len(seen) >= limit:
                break
        log("نصوص الشاشة: " + " | ".join(seen))

    def has_any(xml, markers):
        return any(m in xml for m in markers)

    sh("adb shell pm grant %s android.permission.POST_NOTIFICATIONS" % args.package, timeout=60)

    # ١) مركز الألعاب
    open_route("educational_games_hub")
    log("مركز الألعاب: " + shot(args.out, "G01_hub"))
    labels()

    # ٢) مسار الوحدة
    fab = find(dump_xml(), "مسار الوحدة")
    if not fab:
        log("مالقيتش زرار «مسار الوحدة»")
        log("خلص مشي الألعاب")
        return
    tap(fab["cx"], fab["cy"])
    time.sleep(3.0)
    log("مسار الوحدة: " + shot(args.out, "G02_unit_path"))
    labels()

    # ٣) نبدأ المرحلة
    play = find(dump_xml(), "العب المرحلة")
    if not play:
        log("مالقيتش زرار «العب المرحلة»")
        log("خلص مشي الألعاب")
        return
    tap(play["cx"], play["cy"])
    time.sleep(10.0)
    log("شاشة السؤال/اللعب: " + shot(args.out, "G03_stage_question"))
    labels()

    # ٤) نلعب فعلًا: مناورة + قفز + إجابة البوابات لحد ما النتيجة تظهر
    deadline = time.time() + args.play_seconds
    step = 0
    answered = 0
    result_shown = False
    while time.time() < deadline:
        xml = dump_xml()
        if has_any(xml, SUMMARY_MARKERS):
            result_shown = True
            break
        if has_any(xml, QUESTION_MARKERS):
            # نجاوب على أول اختيار (المسار الشمال) وبعدها نكمل
            sh("adb shell input tap 180 1300", timeout=30)
            answered += 1
        elif step % 3 == 0:
            sh("adb shell input tap 900 1350", timeout=30)
        elif step % 3 == 1:
            sh("adb shell input tap 180 1350", timeout=30)
        else:
            sh("adb shell input swipe 540 1600 540 900 140", timeout=30)
        step += 1
        time.sleep(1.2)

    log("عدد محاولات إجابة البوابات: %d" % answered)
    if result_shown:
        time.sleep(2.0)
        log("شاشة النتيجة: " + shot(args.out, "G04_result"))
        labels()
    else:
        log("المرحلة ما خلصتش في الوقت المحدد — صور الشاشة الحالية: " + shot(args.out, "G04_result_timeout"))

    # ٥) دليل التسجيل في UnitProgressStore
    files = sh("adb shell run-as %s ls files/curriculum_progress" % args.package, timeout=60)
    log("ملفات التقدم: " + files.strip().replace("\n", " , ")[:400])
    first = ""
    for line in files.splitlines():
        if line.strip().endswith(".json"):
            first = line.strip()
            break
    if first:
        content = sh("adb shell run-as %s cat files/curriculum_progress/%s" % (args.package, first), timeout=60)
        log("محتوى %s: %s" % (first, content.strip()[:500]))
        with open(os.path.join(args.out, "unit_progress.json"), "w", encoding="utf-8") as handle:
            handle.write(content or "")
    else:
        log("مفيش ملف تقدم — يعني النجوم ما اتسجلتش")

    # ٦) كارت اللعبة في فهيم
    sh("adb shell am force-stop %s" % args.package, timeout=90)
    time.sleep(2.0)
    open_route("ai")
    log("فهيم: " + shot(args.out, "G05_fahim"))
    field = find(dump_xml(), "اسأل فهيم") or find(dump_xml(), "اكتب")
    if field:
        tap(field["cx"], field["cy"])
        time.sleep(1.2)
        sh("adb shell input text play", timeout=60)
        time.sleep(1.0)
        sh("adb shell input keyevent 66", timeout=60)
        time.sleep(6.0)
        log("كارت اللعبة في فهيم: " + shot(args.out, "G06_fahim_card"))
        labels()
    else:
        log("مالقيتش خانة كتابة فهيم")

    # ٧) دليل مسار الأسئلة: AI ولا احتياطي
    questions_log = sh("adb logcat -d -s GamesQuestions", timeout=90)
    with open(os.path.join(args.out, "games_questions_log.txt"), "w", encoding="utf-8") as handle:
        handle.write(questions_log or "")
    tail = questions_log.strip().splitlines()[-1] if questions_log.strip() else "فاضي"
    log("لوج مسار الأسئلة: " + tail)
    log("خلص مشي الألعاب")


if __name__ == "__main__":
    main()
