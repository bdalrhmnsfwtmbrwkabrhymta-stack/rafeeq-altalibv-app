#!/usr/bin/env python3
"""دخان على نسخة الـrelease: بيفتح التطبيق من الأيقونة، يدخل الألعاب من كارت الرئيسية،
وبيدوّر في الـlogcat على أي FATAL. ده اللي بيقيس اللي المستخدم بيشوفه فعلًا
(نسخة الـdebug مش بتمر على R8، فمش بتكشف مشاكل زي «Cannot create an instance»).
"""

import argparse
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from walk_dofaati import DEFAULT_PACKAGE, dump_xml, find, sh, shot, tap  # noqa: E402

SHEET_BUTTONS = ("تخطي للتجربة", "متابعة كضيف", "تخطي", "السماح", "While using the app", "ليس الآن")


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

    sh("adb logcat -c", timeout=60)
    sh("adb shell am force-stop %s" % args.package, timeout=90)
    time.sleep(1.5)
    sh("adb shell monkey -p %s -c android.intent.category.LAUNCHER 1" % args.package, timeout=90)
    time.sleep(12.0)

    for _ in range(10):
        xml = dump_xml()
        if "تخطي للتجربة" in xml:
            node = find(xml, "تخطي للتجربة")
            if node:
                log("بنقفل شاشة الدخول")
                tap(node["cx"], node["cy"])
                time.sleep(3.0)
                continue
        if "مركز الألعاب التعليمية" in xml or "فهيم" in xml:
            break
        pressed = False
        for label in SHEET_BUTTONS:
            node = find(xml, label)
            if node:
                tap(node["cx"], node["cy"])
                time.sleep(1.5)
                pressed = True
                break
        if not pressed:
            time.sleep(2.0)

    log("الرئيسية: " + shot(args.out, "R0_home"))
    card = find(dump_xml(), "مركز الألعاب التعليمية")
    if card:
        log("بندوس كارت «مركز الألعاب التعليمية» من الرئيسية (مسار المستخدم)")
        tap(card["cx"], card["cy"])
        time.sleep(6.0)
    else:
        log("مالقيتش الكارت في الرئيسية — بندخل بالمسار المباشر")
        sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO educational_games_hub"
           % args.package, timeout=60)
        time.sleep(6.0)

    log("الألعاب بعد الدخول: " + shot(args.out, "R1_games_from_home"))
    xml_now = dump_xml()
    hub_ok = ("كل الألعاب" in xml_now) or ("ركض المتفوقين" in xml_now) or ("مسار الوحدة" in xml_now)
    log("مركز الألعاب فتح: " + ("أيوه" if hub_ok else "لأ"))

    fatal = sh("adb logcat -d | grep -a -A 25 'FATAL EXCEPTION'", timeout=90)
    with open(os.path.join(args.out, "smoke_crash.log"), "w", encoding="utf-8") as handle:
        handle.write(fatal or "")
    crashed = bool(fatal and fatal.strip())
    log("FATAL في الـlogcat: " + ("أيوه" if crashed else "لأ"))
    if crashed:
        for line in fatal.strip().splitlines()[:25]:
            log("CRASH " + line.strip())
    log("نتيجة الدخان: " + ("FAIL" if (crashed or not hub_ok) else "PASS"))
    log("خلص دخان الـrelease")


if __name__ == "__main__":
    main()
