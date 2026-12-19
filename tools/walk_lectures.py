#!/usr/bin/env python3
"""مشي على قسم المحاضرات: الشكل الجديد + كل أداة + عزل الضوضاء على ملف صوت حقيقي.

الهدف إثبات بالصورة مش بالكود إن القسم بيتفتح من كارت «محاضراتي» في الرئيسية،
وإن كل أداة بتوصل لشاشة حقيقية، وإن «عزل الضوضاء» بيشتغل على ملف صوت مرفوع للجهاز
وبيطلع ملف نضيف بنتيجة على الشاشة.
"""

import argparse
import json as _json
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from walk_dofaati import DEFAULT_PACKAGE, dump_xml, find, launch, nodes, reach_home, sh, shot, tap  # noqa: E402

TOOLS = (
    "المحاضرة PDF",
    "أسئلة من المحاضرة",
    "المهم في المحاضرة",
    "أجزاء المحاضرة",
    "لخص المحاضرة",
    "كروت من المحاضرة",
    "امتحان من المحاضرة",
    "اسأل المحاضرة",
    "قارن بين محاضرتين",
    "ضغط المحاضرات",
    "حول لـ Opus",
)

AUDIO_ASSET = "app/src/androidTest/assets/mux_sound.m4a"
LECTURE_ID = "walk-demo"
LECTURE_TITLE = "محاضرة الاختبار"


def back():
    sh("adb shell input keyevent 4", timeout=30)
    time.sleep(1.3)


def scroll_down():
    sh("adb shell input swipe 540 1650 540 850 300", timeout=60)
    time.sleep(1.1)


def scroll_top():
    for _ in range(3):
        sh("adb shell input swipe 540 700 540 1750 250", timeout=60)
        time.sleep(0.5)


def find_scrolling(label, tries=4):
    for _ in range(tries):
        node = find(dump_xml(), label)
        if node:
            return node
        scroll_down()
    return None


def seed_lecture_with_audio(package, log):
    """يحط محاضرة على الجهاز ومعاها ملف صوت حقيقي، عشان أدوات الملفات تشتغل على بايتات فعلية."""
    if not os.path.exists(AUDIO_ASSET):
        log("ملف الصوت التجريبي مش موجود: %s" % AUDIO_ASSET)
        return False
    sh("adb push %s /data/local/tmp/walk_audio.m4a" % AUDIO_ASSET, timeout=90)
    sh("adb shell run-as %s mkdir -p files/lectures" % package, timeout=60)
    sh("adb shell run-as %s cp /data/local/tmp/walk_audio.m4a files/lectures/%s.m4a" % (package, LECTURE_ID), timeout=60)
    audio_path = "/data/data/%s/files/lectures/%s.m4a" % (package, LECTURE_ID)
    lecture = {
        "id": LECTURE_ID,
        "title": LECTURE_TITLE,
        "subject": "عام",
        "mode": "أدق",
        "transcript": "المحاضرة دي تجريبية للاختبار على الجهاز. الدكتور اتكلم عن الخلية وأجزائها، "
                      "وبعدين عن الانقسام المتساوي والانقسام المنصف، وقال إن الوراثة المندلية مهمة.",
        "createdAtMillis": 1735000000000,
        "audioPath": audio_path,
    }
    with open("/tmp/walk_lecture_seed.json", "w", encoding="utf-8") as f:
        _json.dump(lecture, f, ensure_ascii=False)
    sh("adb push /tmp/walk_lecture_seed.json /data/local/tmp/walk_lecture_seed.json", timeout=90)
    sh("adb shell run-as %s cp /data/local/tmp/walk_lecture_seed.json files/lectures/%s.json" % (package, LECTURE_ID), timeout=60)
    listing = sh("adb shell run-as %s ls -l files/lectures" % package, timeout=60).strip()
    log("محاضرات/seed: " + listing[:200])
    return "walk-demo.m4a" in listing


def open_lectures(package, out, log):
    card = None
    for _ in range(4):
        card = find(dump_xml(), "محاضراتي")
        if card:
            break
        scroll_down()
    if not card:
        log("مالقيتش كارت «محاضراتي» في الرئيسية")
        log("صورة: %s" % shot(out, "L01_no_lectures_card"))
        return False
    tap(card["cx"], card["cy"])
    time.sleep(2.0)
    return True


def walk_noise(package, out, log):
    """عزل الضوضاء من الأول للآخر على ملف صوت حقيقي."""
    scroll_top()
    node = find_scrolling("عزل الضوضاء")
    if not node:
        log("أداة «عزل الضوضاء» مش ظاهرة")
        log("صورة: %s" % shot(out, "L40_no_noise_tool"))
        return False
    tap(node["cx"], node["cy"])
    time.sleep(1.8)
    log("عزل الضوضاء/الشاشة: %s" % shot(out, "L40_noise_screen"))

    pick = find(dump_xml(), LECTURE_TITLE)
    if not pick:
        log("التسجيل التجريبي مش ظاهر في قايمة الاختيار")
        log("صورة: %s" % shot(out, "L41_no_seeded_recording"))
        back()
        return False
    tap(pick["cx"], pick["cy"])
    time.sleep(1.0)
    log("عزل الضوضاء/التسجيل مختار: %s" % shot(out, "L42_noise_selected"))

    strength = find(dump_xml(), "قوي")
    if strength:
        tap(strength["cx"], strength["cy"])
        time.sleep(0.6)

    start = find_scrolling("نظّف الملف")
    if not start:
        log("زرار «نظّف الملف» مش ظاهر")
        log("صورة: %s" % shot(out, "L43_no_clean_button"))
        back()
        return False
    tap(start["cx"], start["cy"])
    time.sleep(0.8)
    log("عزل الضوضاء/شغال: %s" % shot(out, "L44_noise_running"))

    ok = False
    for attempt in range(12):
        time.sleep(2.0)
        xml = dump_xml()
        if "الصوت النظيف" in xml:
            ok = True
            break
    log("عزل الضوضاء/النتيجة: %s" % shot(out, "L45_noise_result"))
    if ok:
        log("عزل الضوضاء: ظهرت شاشة «الصوت النظيف» — التنقية اشتغلت على الجهاز")
    else:
        log("عزل الضوضاء: مفيش نتيجة على الشاشة بعد ٢٤ ثانية")
    back()
    return ok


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
            with open(os.path.join(args.out, "walk_lectures.log"), "w", encoding="utf-8") as f:
                f.write("\n".join(lines) + "\n")
        except Exception:
            pass

    os.makedirs(args.out, exist_ok=True)
    seeded = seed_lecture_with_audio(args.package, log)

    # المشي اللي قبله بيسيب التطبيق على شاشة داخلية، فبنقفله ونفتحه من الأول.
    sh("adb shell am force-stop %s" % args.package, timeout=60)
    time.sleep(1.5)
    sh("adb shell monkey -p %s -c android.intent.category.LAUNCHER 1" % args.package, timeout=90)
    time.sleep(8)
    # أحيانًا dumpsys بترجع شجرة فاضية أول ثانية بعد الإقلاع — بنستنى لحد ما الشجرة تبقى فيها نصوص
    for attempt in range(6):
        tree = nodes(dump_xml())
        texts = [n.get("text", "") for n in tree if n.get("text")]
        log("محاولة قراءة الشاشة %d: عناصر=%d نصوص=%d" % (attempt + 1, len(tree), len(texts)))
        if len(texts) >= 3:
            break
        time.sleep(3)
    if not reach_home(args.package, log):
        log("مش قادر أوصل للرئيسية")
        log("صورة: %s" % shot(args.out, "L00_no_home"))
        focus = sh("adb shell dumpsys window 2>/dev/null | grep -m1 mCurrentFocus", timeout=90).strip()
        log("النافذة الحالية: " + focus[:160])
        log("آخر عناصر الشاشة: " + " | ".join(n.get("text", "") for n in nodes(dump_xml())[:12]))
        return 1
    log("صورة الرئيسية: %s" % shot(args.out, "L00_home"))

    if not open_lectures(args.package, args.out, log):
        return 1
    log("صورة قسم المحاضرات: %s" % shot(args.out, "L02_lectures_home"))
    sh("adb shell input swipe 540 1650 540 900 300", timeout=60)
    time.sleep(1.0)
    log("صورة تحت القايمة: %s" % shot(args.out, "L02b_lectures_bottom"))
    scroll_top()

    hero = find(dump_xml(), "تفريغ المحاضرة")
    if hero:
        tap(hero["cx"], hero["cy"])
        time.sleep(1.8)
        log("صورة فرع المحاضرة: %s" % shot(args.out, "L10_branch_top"))
        sh("adb shell input swipe 540 1600 540 800 300", timeout=60)
        time.sleep(1.0)
        log("صورة فرع المحاضرة (تحت): %s" % shot(args.out, "L11_branch_bottom"))

        rec = find(dump_xml(), "سجل المحاضرة دلوقتي")
        if rec:
            tap(rec["cx"], rec["cy"])
            time.sleep(1.8)
            log("صورة شاشة التسجيل: %s" % shot(args.out, "L12_record_screen"))
            back()
        back()
    else:
        log("كارت «تفريغ المحاضرة» مش ظاهر")
        log("صورة: %s" % shot(args.out, "L10_no_hero"))

    opened = 0
    for index, tool in enumerate(TOOLS, start=1):
        scroll_top()
        node = find_scrolling(tool)
        if not node:
            log("الأداة مش ظاهرة في القايمة: %s" % tool)
            log("صورة: %s" % shot(args.out, "L%02d_missing_%d" % (20 + index, index)))
            continue
        tap(node["cx"], node["cy"])
        time.sleep(1.8)
        opened += 1
        log("أداة %s: %s" % (tool, shot(args.out, "L%02d_tool_%d" % (20 + index, index))))
        back()

    noise_ok = walk_noise(args.package, args.out, log) if seeded else False

    log("الأدوات اللي اتفتحت: %d من %d" % (opened, len(TOOLS)))
    log("عزل الضوضاء: %s" % ("نجح" if noise_ok else "ماوصلش لنتيجة"))
    log("آخر صورة: %s" % shot(args.out, "L99_last"))
    return 0


if __name__ == "__main__":
    import traceback
    try:
        raise SystemExit(main())
    except SystemExit:
        raise
    except Exception:
        err = traceback.format_exc()
        print(err, flush=True)
        try:
            import os as _os
            out_dir = "walk-scan-output"
            _os.makedirs(out_dir, exist_ok=True)
            with open(_os.path.join(out_dir, "walk_lectures.log"), "a", encoding="utf-8") as f:
                f.write("CRASH\n" + err + "\n")
        except Exception:
            pass
        raise SystemExit(1)
