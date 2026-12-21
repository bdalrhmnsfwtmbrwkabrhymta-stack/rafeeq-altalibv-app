#!/usr/bin/env python3
"""مشي وظيفي على قسم الألعاب: مركز الألعاب ← مسار الوحدة ← مرحلة أسئلة، وكارت اللعبة في فهيم."""
import argparse
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from walk_dofaati import DEFAULT_PACKAGE, dump_xml, find, nodes, sh, shot, tap  # noqa: E402


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="walk-games-output")
    ap.add_argument("--package", default=DEFAULT_PACKAGE)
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

    sh("adb shell pm grant %s android.permission.POST_NOTIFICATIONS" % args.package, timeout=60)

    # ١) مركز الألعاب
    open_route("educational_games_hub")
    log("مركز الألعاب: " + shot(args.out, "G01_hub"))
    labels()

    # ٢) مسار الوحدة من زرار «مسار الوحدة»
    fab = find(dump_xml(), "مسار الوحدة")
    if fab:
        tap(fab["cx"], fab["cy"])
        time.sleep(3.0)
        log("مسار الوحدة: " + shot(args.out, "G02_unit_path"))
        labels()
        play = find(dump_xml(), "العب المرحلة")
        if play:
            tap(play["cx"], play["cy"])
            time.sleep(9.0)
            log("مرحلة الأسئلة: " + shot(args.out, "G03_stage_question"))
            labels()
        else:
            log("مالقيتش زرار «العب المرحلة»")
    else:
        log("مالقيتش زرار «مسار الوحدة»")

    # ٣) كارت اللعبة في فهيم
    sh("adb shell am force-stop %s" % args.package, timeout=90)
    time.sleep(2.0)
    open_route("ai")
    log("فهيم: " + shot(args.out, "G04_fahim"))
    field = find(dump_xml(), "اسأل فهيم")
    if not field:
        field = find(dump_xml(), "اكتب")
    if field:
        tap(field["cx"], field["cy"])
        time.sleep(1.2)
        sh("adb shell input text play", timeout=60)
        time.sleep(1.0)
        sh("adb shell input keyevent 66", timeout=60)
        time.sleep(6.0)
        log("بعد «play» في فهيم: " + shot(args.out, "G05_fahim_card"))
        labels()
    else:
        log("مالقيتش خانة كتابة فهيم")
    # ٤) دليل مسار الأسئلة: AI ولا احتياطي
    questions_log = sh("adb logcat -d -s GamesQuestions", timeout=90)
    with open(os.path.join(args.out, "games_questions_log.txt"), "w", encoding="utf-8") as handle:
        handle.write(questions_log or "")
    tail = questions_log.strip().splitlines()[-1] if questions_log.strip() else "فاضي"
    log("لوج مسار الأسئلة: " + tail)
    log("خلص مشي الألعاب")


if __name__ == "__main__":
    main()
