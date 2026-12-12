#!/usr/bin/env python3
"""تحميل حقيقي من شاشة التطبيق نفسها عبر محرك زاجِل.

المشي بيدخل «الرسالة» ← «تحميل جديد»، بيلصق رابط ملف mp4 من سيرفر الاختبار
المحلي، بيبدأ التحميل، وبيستنى لحد ما يخلص. الدليل المطلوب: كرت التحميل
بيقول «مكتمل»، والملف موجود على الجهاز بمقاسه.

ده مختلف عن الاختبارات اللي بتشتغل جوّه الـinstrumentation: هنا المسار كله
من الواجهة، وقاعدة البيانات، والحفظ في مجلد Download.
"""

import argparse
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import walk_download as wd  # noqa: E402


def pass_login_if_present(package, log):
    """نسخ التطوير بتعرض زر «تخطي للتجربة» على شاشة الدخول؛ النسخ النهائية لأ."""
    for _ in range(6):
        xml = wd.dump_xml()
        skip = wd.find(xml, "تخطي للتجربة")
        if skip:
            wd.tap(skip["cx"], skip["cy"])
            log("تخطي شاشة الدخول (نسخة تجريبية)")
            time.sleep(4)
            return True
        if wd.find(xml, "الرسالة") or wd.find(xml, "تحميل الفيديوهات"):
            return True
        time.sleep(2)
    return False


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--package", default=wd.DEFAULT_PACKAGE)
    ap.add_argument("--out", default="walk-output")
    ap.add_argument("--url", required=True)
    args = ap.parse_args()

    lines = []

    def log(msg):
        line = "[%s] %s" % (time.strftime("%H:%M:%S"), msg)
        lines.append(line)
        print(line, flush=True)

    def labels():
        return " | ".join(n["label"][:30] for n in wd.nodes(wd.dump_xml()))[:400]

    log("بداية مشي زاجِل — الرابط %s" % args.url)
    wd.launch(args.package)
    log("شاشة الدخول: %s" % pass_login_if_present(args.package, log))
    log("الرئيسية: %s" % wd.reach_home(args.package, log))

    entry = None
    for _ in range(10):
        xml = wd.dump_xml()
        entry = wd.find(xml, "الرسالة") or wd.find(xml, "تحميل الفيديوهات")
        if entry:
            break
        wd.sh("adb shell input swipe 540 1300 540 600 320", timeout=60)
        time.sleep(1.5)
    if not entry:
        log("مفيش مدخل الرسالة: %s" % labels())
        wd.write_log(args.out, lines)
        return 1
    wd.tap(entry["cx"], entry["cy"])
    time.sleep(4)

    newbtn = wd.find(wd.dump_xml(), "تحميل جديد")
    if newbtn:
        wd.tap(newbtn["cx"], newbtn["cy"])
        time.sleep(3)

    field = None
    for n in wd.nodes(wd.dump_xml()):
        if "EditText" in n["cls"] or "الصق" in n["label"] or "رابط" in n["label"]:
            field = n
            break
    if not field:
        log("مفيش خانة رابط: %s" % labels())
        wd.write_log(args.out, lines)
        return 1
    wd.tap(field["cx"], field["cy"])
    time.sleep(1.2)
    wd.sh("adb shell input text '%s'" % args.url, timeout=90)
    time.sleep(1.2)
    wd.close_keyboard()

    go = None
    for label in ("اختر الجودة", "ابدأ التحميل", "تنزيل الآن", "تحميل الآن", "تنزيل", "جلب"):
        go = wd.find(wd.dump_xml(), label)
        if go:
            break
    if not go:
        log("مفيش زرار بدء: %s" % labels())
        wd.write_log(args.out, lines)
        return 1
    wd.tap(go["cx"], go["cy"])
    time.sleep(4)

    pick = None
    for label in ("MP4", "1080", "720", "فيديو"):
        pick = wd.find(wd.dump_xml(), label)
        if pick:
            break
    if pick:
        wd.tap(pick["cx"], pick["cy"])
        time.sleep(2)
    start = None
    for label in ("بدء التحميل", "ابدأ التحميل", "تنزيل"):
        start = wd.find(wd.dump_xml(), label)
        if start:
            break
    if start:
        wd.tap(start["cx"], start["cy"])
        time.sleep(3)

    started = time.time()
    done = False
    for at in (5, 15, 30, 60, 90):
        wait = at - (time.time() - started)
        if wait > 0:
            time.sleep(wait)
        log("صورة بعد %dث: %s" % (at, wd.shot(args.out, "Z%02d_%ds" % (at, at))))
        current = labels()
        log("اللي على الشاشة: %s" % current)
        if "مكتمل" in current or "اكتمل" in current:
            done = True
            break

    log("صورة النهاية: %s" % wd.shot(args.out, "Z99_final"))
    log("ملفات على الجهاز: %s" % wd.media_files())
    final = labels()
    log("مكتمل؟ %s" % ("نعم" if ("مكتمل" in final or "اكتمل" in final) else "لأ"))
    wd.write_log(args.out, lines)
    return 0 if done else 1


if __name__ == "__main__":
    raise SystemExit(main())
