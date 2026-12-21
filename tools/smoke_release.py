#!/usr/bin/env python3
"""دخان على نسخة الـrelease: بيفتح التطبيق من الأيقونة، يعدّي شاشة الدخول، يدخل الألعاب
من كارت الرئيسية، وبيدوّر في الـlogcat على أي FATAL.

ده اللي بيقيس اللي المستخدم بيشوفه فعلًا: نسخة الـdebug مش بتمر على R8، فمش بتكشف
مشاكل زي «Cannot create an instance of class …» اللي بتحصل في الـrelease بس.
"""

import argparse
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from walk_dofaati import DEFAULT_PACKAGE, dump_xml, find, sh, shot, tap  # noqa: E402

HUB_MARKERS = ("كل الألعاب", "ركض المتفوقين", "مسار الوحدة", "مركز الألعاب")
HOME_MARKERS = ("فهيم", "شنطة كل مادة", "مهامي", "أدوات المذاكرة")
SHEET_BUTTONS = ("تخطي للتجربة", "متابعة كضيف", "تخطي", "السماح", "While using the app", "ليس الآن")
# مكان «تخطي للتجربة» في شاشة الدخول (نفس المقاس اللي المشي بيشتغل عليه)
SKIP_TAP = (540, 1370)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", default="walk-mahami-output")
    parser.add_argument("--package", default=DEFAULT_PACKAGE)
    args = parser.parse_args()
    os.makedirs(args.out, exist_ok=True)
    log_path = os.path.join(args.out, "smoke_release.log")

    def log(message):
        print(message, flush=True)
        with open(log_path, "a", encoding="utf-8") as handle:
            handle.write(message + "\n")

    def crash_lines():
        return sh("adb logcat -d | grep -a -A 30 'FATAL EXCEPTION'", timeout=90) or ""

    sh("adb logcat -c", timeout=60)
    sh("adb shell am force-stop %s" % args.package, timeout=90)
    time.sleep(2.0)
    sh("adb shell monkey -p %s -c android.intent.category.LAUNCHER 1" % args.package, timeout=90)
    time.sleep(15.0)

    # ١) نعدّي شاشة الدخول / الشيتات لحد ما نوصل للرئيسية
    reached_home = False
    for attempt in range(28):
        xml = dump_xml()
        if any(marker in xml for marker in HOME_MARKERS) and "تسجيل الدخول" not in xml:
            reached_home = True
            break
        if any(marker in xml for marker in HUB_MARKERS):
            reached_home = True
            break
        tapped = False
        for label in SHEET_BUTTONS:
            node = find(xml, label)
            if node:
                log("بنقفل شاشة: " + label)
                tap(node["cx"], node["cy"])
                time.sleep(2.0)
                tapped = True
                break
        if not tapped:
            if "أهلًا بعودتك" in xml or "سجل الدخول للمتابعة" in xml or "تسجيل الدخول" in xml:
                log("شاشة الدخول ظاهرة — بندوس «تخطي للتجربة» بمكانه")
                sh("adb shell input tap %d %d" % SKIP_TAP, timeout=30)
                time.sleep(2.5)
            else:
                time.sleep(2.0)
    log("وصلنا الرئيسية: " + ("أيوه" if reached_home else "لأ"))
    log("الرئيسية: " + shot(args.out, "R0_home"))
    early_crash = crash_lines()
    if early_crash.strip():
        log("FATAL بعد فتح التطبيق: أيوه")

    # ٢) ندخل الألعاب من كارت الرئيسية (بنلف لتحت لو مش ظاهر)
    card = find(dump_xml(), "مركز الألعاب")
    for _ in range(5):
        if card:
            break
        sh("adb shell input swipe 540 1500 540 800 320", timeout=60)
        time.sleep(1.6)
        card = find(dump_xml(), "مركز الألعاب")

    if card:
        log("بندوس كارت الألعاب من الرئيسية (مسار المستخدم)")
        tap(card["cx"], card["cy"])
        time.sleep(7.0)
    else:
        log("مالقيتش كارت الألعاب — بندخل بالمسار المباشر")
        sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO educational_games_hub"
           % args.package, timeout=60)
        time.sleep(7.0)

    log("الألعاب بعد الدخول: " + shot(args.out, "R1_games_from_home"))
    xml_now = dump_xml()
    hub_ok = any(marker in xml_now for marker in HUB_MARKERS)
    log("مركز الألعاب فتح: " + ("أيوه" if hub_ok else "لأ"))

    fatal = crash_lines()
    with open(os.path.join(args.out, "smoke_crash.log"), "w", encoding="utf-8") as handle:
        handle.write(fatal)
    crashed = bool(fatal.strip())
    log("FATAL في الـlogcat: " + ("أيوه" if crashed else "لأ"))
    if crashed:
        for line in fatal.strip().splitlines()[:30]:
            log("CRASH " + line.strip())
    log("نتيجة الدخان: " + ("FAIL" if (crashed or not hub_ok) else "PASS"))
    log("خلص دخان الـrelease")


if __name__ == "__main__":
    main()
