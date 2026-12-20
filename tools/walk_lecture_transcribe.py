#!/usr/bin/env python3
"""يمشي على شاشة التفريغ الحقيقية: يفتح مودال بيئة التفريغ، يسجل ٧ ثواني،
يدوس ستوب، ويصوّر شاشة «فرع المحاضرة» وهي بتفرّغ — عشان الإثبات يبقى بالبكسل مش بالكود.
"""

import argparse
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from walk_dofaati import DEFAULT_PACKAGE, dump_xml, find, launch, reach_home, sh, shot, tap  # noqa: E402

RECORD_AUDIO = "android.permission.RECORD_AUDIO"


def back():
    sh("adb shell input keyevent 4", timeout=30)
    time.sleep(1.2)


def scroll_down():
    sh("adb shell input swipe 540 1650 540 850 300", timeout=60)
    time.sleep(1.0)


def find_scrolling(label, tries=5):
    for _ in range(tries):
        node = find(dump_xml(), label)
        if node:
            return node
        scroll_down()
    return None


def open_branch(package, out, log):
    card = find_scrolling("محاضراتي")
    if not card:
        log("مالقيتش كارت «محاضراتي»")
        log("صورة: %s" % shot(out, "T01_no_lectures_card"))
        return False
    tap(card["cx"], card["cy"])
    time.sleep(2.2)
    hero = find(dump_xml(), "تفريغ المحاضرة")
    if not hero:
        log("مالقيتش كارت «تفريغ المحاضرة»")
        log("صورة: %s" % shot(out, "T02_no_hero"))
        return False
    tap(hero["cx"], hero["cy"])
    time.sleep(2.0)
    return True


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--package", default=DEFAULT_PACKAGE)
    ap.add_argument("--out", default="walk-scan-output")
    args = ap.parse_args()

    lines = []

    def log(msg):
        line = "[%s] %s" % (time.strftime("%H:%M:%S"), msg)
        lines.append(line)
        print(line, flush=True)
        try:
            with open(os.path.join(args.out, "walk_transcribe.log"), "w", encoding="utf-8") as f:
                f.write("\n".join(lines) + "\n")
        except Exception:
            pass

    os.makedirs(args.out, exist_ok=True)
    sh("adb shell pm grant %s %s" % (args.package, RECORD_AUDIO), timeout=60)
    launch(args.package)
    if not reach_home(args.package, log):
        log("ماوصلتش للرئيسية")

    # منبه الصلاة بيغطي التطبيق وقت الأذان — نقفله الأول
    for _ in range(2):
        alarm = find(dump_xml(), "إيقاف الأذان")
        if alarm:
            tap(alarm["cx"], alarm["cy"])
            log("قفلت تنبيه الأذان")
            time.sleep(1.5)
        else:
            break

    log("بداية المشي: %s" % shot(args.out, "T00_start"))
    if not open_branch(args.package, args.out, log):
        return 1

    # ١) مودال «قم بإعداد بيئة التفريغ»
    env_card = find_scrolling("بيئة تفريغ الإنجليزي")
    if env_card:
        tap(env_card["cx"], env_card["cy"])
        time.sleep(2.0)
        xml = dump_xml()
        log("مودال بيئة التفريغ: %s" % shot(args.out, "T10_env_sheet"))
        if "جاري إعداد بيئة التفريغ" in xml:
            log("المودال فيه شريط تقدّم حقيقي")
        else:
            log("المودال اتفتح بس نص التقدّم مش ظاهر في الـXML")
        close = find(dump_xml(), "تمام")
        if close:
            tap(close["cx"], close["cy"])
        else:
            back()
        time.sleep(1.2)
    else:
        log("كارت «قم بإعداد بيئة التفريغ» مش ظاهر")
        log("صورة: %s" % shot(args.out, "T11_no_env_card"))

    # ٢) شاشة التسجيل ثم شاشة التفريغ
    start_card = find_scrolling("سجل المحاضرة دلوقتي")
    if not start_card:
        log("مالقيتش «سجل المحاضرة دلوقتي»")
        log("صورة: %s" % shot(args.out, "T12_no_start_card"))
        return 1
    tap(start_card["cx"], start_card["cy"])
    time.sleep(2.2)

    begin = find_scrolling("ابدأ التسجيل")
    if not begin:
        log("مالقيتش زرار «ابدأ التسجيل»")
        log("صورة: %s" % shot(args.out, "T13_no_record_button"))
        return 1
    tap(begin["cx"], begin["cy"])
    time.sleep(2.5)
    # لو ظهر حوار إذن المايك، نوافق عليه
    allow = (find(dump_xml(), "While using the app") or find(dump_xml(), "أثناء استخدام التطبيق")
             or find(dump_xml(), "أثناء الاستخدام") or find(dump_xml(), "Allow"))
    if allow:
        tap(allow["cx"], allow["cy"])
        log("وافقت على إذن المايك")
        time.sleep(1.5)
        begin = find_scrolling("ابدأ التسجيل")
        if begin:
            tap(begin["cx"], begin["cy"])
            time.sleep(2.5)
    time.sleep(5.0)
    log("تسجيل شغال: %s" % shot(args.out, "T14_recording"))

    alarm2 = find(dump_xml(), "إيقاف الأذان")
    if alarm2:
        tap(alarm2["cx"], alarm2["cy"])
        time.sleep(1.0)

    stop = find(dump_xml(), "ستوب")
    if not stop:
        log("مالقيتش «ستوب» — التسجيل مش شغال")
        log("صورة: %s" % shot(args.out, "T15_no_stop"))
        return 1
    tap(stop["cx"], stop["cy"])
    time.sleep(3.0)
    log("شاشة التفريغ: %s" % shot(args.out, "T20_transcribing"))

    seen_transcribing = False
    final_state = "unknown"
    for _ in range(20):
        xml = dump_xml()
        if "الجزء ١ من ١" in xml and ("بيتفّرغ" in xml or "إيقاف" in xml):
            seen_transcribing = True
        if "التفريغ اتوقف" in xml or "ماحصلش" in xml or "فشل" in xml:
            final_state = "error"
            break
        if "الجزء ١ من ١" not in xml:
            final_state = "left_transcribing"
            break
        time.sleep(6.0)

    log("حالة التفريغ النهائية: %s" % final_state)
    log("بعد التفريغ: %s" % shot(args.out, "T21_after_transcribe"))
    if seen_transcribing:
        log("شاشة التفريغ ظهرت بالفعل")
    return 0


if __name__ == "__main__":
    import traceback
    try:
        raise SystemExit(main())
    except SystemExit:
        raise
    except Exception:
        err = traceback.format_exc()
        try:
            shot("walk-scan-output", "T99_crash")
        except Exception:
            pass
        print(err, flush=True)
        try:
            out_dir = "walk-scan-output"
            os.makedirs(out_dir, exist_ok=True)
            with open(os.path.join(out_dir, "walk_transcribe.log"), "a", encoding="utf-8") as f:
                f.write("CRASH\n" + err + "\n")
        except Exception:
            pass
        raise SystemExit(1)
