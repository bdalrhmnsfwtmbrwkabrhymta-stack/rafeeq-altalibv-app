#!/usr/bin/env python3
"""مشوار تشخيصي: تحميل فيديو يوتيوب من شاشة التطبيق، مع تسجيل اللوج.

الغرض تشخيصي مش إثبات: بيلصق رابط يوتيوب، بيبدأ، وبيسجّل كل حاجة — نص الكرت
اللي ظاهر، ولوج التطبيق، ولوج النظام — عشان يبان سبب الفشل بالاسم.
"""

import argparse
import os
import subprocess
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import walk_download as wd  # noqa: E402


def logcat(out, tag):
    try:
        dump = subprocess.run(["adb", "logcat", "-d", "-v", "time"], capture_output=True, text=True, timeout=90).stdout
    except Exception as exc:  # noqa: BLE001
        dump = "logcat failed: %s" % exc
    path = os.path.join(out, "logcat_%s.txt" % tag)
    with open(path, "w", encoding="utf-8") as fh:
        fh.write(dump)
    return path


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
    ap.add_argument("--out", default="yt-output")
    ap.add_argument("--url", required=True)
    ap.add_argument("--wait", type=int, default=240)
    args = ap.parse_args()
    os.makedirs(args.out, exist_ok=True)

    lines = []

    def log(msg):
        line = "[%s] %s" % (time.strftime("%H:%M:%S"), msg)
        lines.append(line)
        print(line, flush=True)

    def labels():
        return " | ".join(n["label"][:40] for n in wd.nodes(wd.dump_xml()))[:600]

    log("بداية التشخيص — %s" % args.url)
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
    time.sleep(5)
    log("بعد الضغط: %s" % labels())

    pick = None
    for label in ("1080", "720", "480", "360", "MP4", "فيديو"):
        pick = wd.find(wd.dump_xml(), label)
        if pick:
            break
    if pick:
        log("اختيار الجودة: %s" % pick["label"])
        wd.tap(pick["cx"], pick["cy"])
        time.sleep(2)
    for label in ("بدء التحميل", "ابدأ التحميل", "تنزيل"):
        start = wd.find(wd.dump_xml(), label)
        if start:
            wd.tap(start["cx"], start["cy"])
            time.sleep(3)
            break

    started = time.time()
    last = 0
    while time.time() - started < args.wait:
        time.sleep(15)
        elapsed = int(time.time() - started)
        current = labels()
        log("بعد %dث: %s" % (elapsed, current))
        wd.shot(args.out, "Y%03d_%ds" % (elapsed, elapsed))
        logcat(args.out, "%03d" % elapsed)
        if any(word in current for word in ("مكتمل", "اكتمل", "فشل", "خطأ", "تعذر")):
            log("ظهرت نتيجة نهائية بعد %dث" % elapsed)
            break
        last = elapsed

    log("صورة النهاية: %s" % wd.shot(args.out, "Y999_final"))
    final = labels()
    log("نص الشاشة النهائي: %s" % final)
    log("ملفات على الجهاز: %s" % wd.media_files())
    logcat(args.out, "final")
    verdict = "مكتمل" if ("مكتمل" in final or "اكتمل" in final) else ("فشل" if "فشل" in final else "غير معروف")
    log("نتيجة التشخيص: %s" % verdict)
    wd.write_log(args.out, lines)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
