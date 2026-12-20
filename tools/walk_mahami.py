#!/usr/bin/env python3
"""مشي على قسم «مهام» الجديد: يومي / مهامي / عاداتي / تقويمي + الشنطة.

بيصوّر كل شاشة من الجهاز نفسه عشان تتقارن بالصور المرجعية قبل التسليم.
"""

import argparse
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from walk_dofaati import (  # noqa: E402
    DEFAULT_PACKAGE,
    dump_xml,
    find,
    launch,
    reach_home,
    sh,
    shot,
    tap,
)


PERMISSIONS = (
    "android.permission.CAMERA",
    "android.permission.POST_NOTIFICATIONS",
    "android.permission.ACCESS_FINE_LOCATION",
    "android.permission.ACCESS_COARSE_LOCATION",
    "android.permission.RECORD_AUDIO",
)

PERMISSION_BUTTONS = (
    "أثناء استخدام التطبيق",
    "السماح",
    "موافق",
    "Allow",
    "While using the app",
)


def grant_permissions(package, log):
    for permission in PERMISSIONS:
        sh("adb shell pm grant %s %s" % (package, permission), timeout=60)
    log("منحت أذونات الجهاز قبل التشغيل")


def ensure_home(package, log, tries=24):
    """يوصل للرئيسية من غير ما يعلّق في حوارات الأذونات أو شيت تحديد الموقع."""
    for _ in range(tries):
        xml_now = dump_xml()
        if "تحديد الموقع" in xml_now:
            city = find(xml_now, "القاهرة") or find(xml_now, "الجيزة")
            if city:
                log("بنختار المدينة عشان نقفل شيت الموقع")
                tap(city["cx"], city["cy"])
                time.sleep(2.0)
                continue
        focused = sh("adb shell dumpsys window | grep -E 'mCurrentFocus'", timeout=60)
        if package not in focused:
            dialog = "permissioncontroller" in focused or "permission" in focused
            if dialog:
                node = None
                for label in PERMISSION_BUTTONS:
                    node = find(dump_xml(), label)
                    if node:
                        break
                if node:
                    log("بنقفل حوار إذن: " + label)
                    tap(node["cx"], node["cy"])
                    time.sleep(1.2)
                    continue
            launch(package)
            continue
        xml = dump_xml()
        node = find(xml, "تخطي")
        if node:
            log("بندوس: تخطي")
            tap(node["cx"], node["cy"])
            continue
        if find(xml, "فهيم") or find(xml, "مهامي") or find(xml, "رتب مهام يومك"):
            return True
        time.sleep(1.5)
    return False


def log_labels(log, limit=30):
    xml = dump_xml()
    seen = []
    for line in xml.split("text=\""):
        label = line.split("\"")[0].strip()
        if label and label not in seen:
            seen.append(label)
        if len(seen) >= limit:
            break
    log("نصوص الشاشة: " + " | ".join(seen))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", default="walk-mahami-output")
    parser.add_argument("--package", default=DEFAULT_PACKAGE)
    args = parser.parse_args()
    os.makedirs(args.out, exist_ok=True)
    log_path = os.path.join(args.out, "walk_mahami.log")

    def log(message):
        print(message, flush=True)
        with open(log_path, "a", encoding="utf-8") as handle:
            handle.write(message + "\n")

    def swipe_up():
        sh("adb shell input swipe 540 1650 540 850 300", timeout=60)
        time.sleep(1.1)

    def find_scrolling(label, tries=6):
        for _ in range(tries):
            node = find(dump_xml(), label)
            if node:
                return node
            swipe_up()
        return None

    def back():
        sh("adb shell input keyevent 4", timeout=30)
        time.sleep(1.4)

    grant_permissions(args.package, log)
    launch(args.package)
    ensure_home(args.package, log)

    # 1) من الرئيسية لكارت «مهامي»
    card = None
    for _ in range(6):
        card = find(dump_xml(), "رتب مهام يومك")
        if card:
            break
        swipe_up()
    if not card:
        log("مالقيتش كارت «مهامي» في الرئيسية")
        log_labels(log)
        log("صورة: " + shot(args.out, "M00_no_tasks_card"))
        return
    tap(card["cx"], card["cy"])
    time.sleep(2.2)
    log("شاشة يومي: " + shot(args.out, "M01_day"))
    log_labels(log)

    # 2) شيت إضافة مهمة من شاشة يومي
    add = find(dump_xml(), "مهمة")
    if add:
        tap(add["cx"], add["cy"])
        time.sleep(1.5)
        log("شيت إضافة مهمة: " + shot(args.out, "M02_add_task_sheet"))
        cancel = find(dump_xml(), "إلغاء")
        if cancel:
            tap(cancel["cx"], cancel["cy"])
            time.sleep(1.2)

    # 3) شاشة مهامي
    all_tasks = find(dump_xml(), "كل المهام")
    if all_tasks:
        tap(all_tasks["cx"], all_tasks["cy"])
        time.sleep(2.0)
        log("شاشة مهامي: " + shot(args.out, "M03_tasks"))
    else:
        log("مالقيتش «كل المهام» في شاشة يومي")
        log_labels(log)
        log("صورة: " + shot(args.out, "M03_no_all_tasks"))

    # 4) اقتراحات سريعة (إضافة مهمة من غير كتابة)
    sparkle = find(dump_xml(), "✨")
    if sparkle:
        tap(sparkle["cx"], sparkle["cy"])
        time.sleep(1.5)
        log("اقتراحات: " + shot(args.out, "M04_suggestions"))
        suggestion = find(dump_xml(), "حل ١٠ تمارين")
        if suggestion:
            tap(suggestion["cx"], suggestion["cy"])
            time.sleep(1.8)
            log("بعد إضافة مهمة: " + shot(args.out, "M05_task_added"))
        else:
            log("مالقيتش اقتراح «حل ١٠ تمارين»")
    else:
        log("مالقيتش زرار الاقتراحات ✨")

    # 5) عاداتي
    habits_entry = find(dump_xml(), "ضيف عادة جاهزة")
    if habits_entry:
        tap(habits_entry["cx"], habits_entry["cy"])
        time.sleep(2.2)
        log("شاشة عاداتي: " + shot(args.out, "M06_habits"))
        preset = find_scrolling("ذاكر ساعة")
        if preset:
            tap(preset["cx"], preset["cy"])
            time.sleep(1.6)
            log("شيت العادة: " + shot(args.out, "M07_habit_sheet"))
            confirm = find(dump_xml(), "تم")
            if confirm:
                tap(confirm["cx"], confirm["cy"])
                time.sleep(2.2)
                log("بعد إضافة العادة: " + shot(args.out, "M08_habit_added"))
        else:
            log("مالقيتش عادة «ذاكر ساعة»")
    else:
        log("مالقيتش مدخل «عاداتي»")
        log_labels(log)

    # 6) تقويمي
    back()
    calendar = find(dump_xml(), "تقويمي")
    if calendar:
        tap(calendar["cx"], calendar["cy"])
        time.sleep(2.0)
        log("شاشة تقويمي: " + shot(args.out, "M09_calendar"))
        back()
    else:
        log("مالقيتش مدخل «تقويمي»")

    # 7) الشنطة: كل حاجة اتعملت في التطبيق بتتحفظ هناك
    sh("adb shell am force-stop %s" % args.package, timeout=90)
    time.sleep(1)
    launch(args.package)
    ensure_home(args.package, log)
    bag = None
    for _ in range(6):
        bag = find(dump_xml(), "شنطة كل مادة")
        if bag:
            break
        swipe_up()
    if bag:
        tap(bag["cx"], bag["cy"])
        time.sleep(2.4)
        log("شنطة: " + shot(args.out, "M10_bag"))
    else:
        log("مالقيتش كارت الشنطة في الرئيسية")

    log("خلص المشي")


if __name__ == "__main__":
    main()
