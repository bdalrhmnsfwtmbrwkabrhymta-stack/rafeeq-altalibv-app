#!/usr/bin/env python3
"""مشي الفشل المقصود: تحميل يبدأ ويتقطع في نصه، عشان نصوّر شاشة الفشل الحقيقية.

الفرق بينه وبين walk_download.py إن الرابط هنا بيروح لسيرفر محلي (tools/fail_server.py
عبر adb reverse) بيقطع الاتصال عند ٢ ميجا. المحاكي مايقدرش ينزّل من يوتيوب، فده
الطريق الوحيد اللي بيوصّل التطبيق لحالة «فشل» على كرت تحميل حقيقي.

المطلوب من الصور: الشريط مايفضلش شغّال على صفر، والحالة تبان فاشلة، وكرت
التحميل فيه «انسخ سجل التحميل» و«أرسل السجل».
"""

import argparse
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import walk_download as wd  # noqa: E402  (المساعدات المشتركة مع مشي التحميل)

FAIL_URL = "http://127.0.0.1:8099/slow.mp4"
COPY_LABELS = ("انسخ سجل التحميل", "أرسل السجل", "سجل التحميل")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--package", default=wd.DEFAULT_PACKAGE)
    ap.add_argument("--out", default="walk-output")
    ap.add_argument("--url", default=FAIL_URL)
    args = ap.parse_args()

    lines = []

    def log(msg):
        line = "[%s] %s" % (time.strftime("%H:%M:%S"), msg)
        lines.append(line)
        print(line, flush=True)

    def labels():
        return " | ".join(n["label"][:30] for n in wd.nodes(wd.dump_xml()))[:400]

    log("بداية مشي الفشل المقصود — الرابط %s" % args.url)
    wd.launch(args.package)
    log("الرئيسية جاهزة: %s" % wd.reach_home(args.package, log))

    entry = wd.find(wd.dump_xml(), "الرسالة") or wd.find(wd.dump_xml(), "تحميل الفيديوهات")
    if not entry:
        for _ in range(8):
            wd.sh("adb shell input swipe 540 1300 540 600 320", timeout=60)
            time.sleep(1.2)
            entry = wd.find(wd.dump_xml(), "الرسالة")
            if entry:
                break
    if not entry:
        log("مفيش مدخل الرسالة. اللي على الشاشة: %s" % labels())
        return 1
    log("بندوس الرسالة: %s" % entry["label"][:40])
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
        log("مفيش خانة رابط. اللي على الشاشة: %s" % labels())
        return 1
    wd.tap(field["cx"], field["cy"])
    time.sleep(1.2)
    wd.sh("adb shell input text '%s'" % args.url, timeout=90)
    time.sleep(1.2)
    wd.close_keyboard()
    log("صورة بعد كتابة الرابط: %s" % wd.shot(args.out, "F00_url_typed"))

    go = None
    for label in ("اختر الجودة", "ابدأ التحميل", "تنزيل الآن", "تحميل الآن", "تنزيل", "ابدأ", "جلب"):
        cand = wd.find(wd.dump_xml(), label)
        if cand and "لا تحميل" not in cand["label"]:
            go = cand
            break
    if not go:
        log("مفيش زرار تحميل. اللي على الشاشة: %s" % labels())
        return 1
    log("بندوس: %s" % go["label"][:40])
    wd.tap(go["cx"], go["cy"])
    time.sleep(4)

    # لو ظهر اختيار جودة، بنختار أول صف
    pick = None
    for label in ("1080", "720", "480", "MP4", "فيديو", "جودة"):
        pick = wd.find(wd.dump_xml(), label)
        if pick:
            break
    if pick:
        log("بندوس صف الجودة: %s" % pick["label"][:40])
        wd.tap(pick["cx"], pick["cy"])
        time.sleep(3)

    started = time.time()
    for at, name in ((5, "F01_5s"), (20, "F02_20s"), (45, "F03_45s"), (80, "F04_80s")):
        wait = at - (time.time() - started)
        if wait > 0:
            time.sleep(wait)
        log("صورة بعد %dث: %s" % (at, wd.shot(args.out, name)))
        log("اللي على الشاشة: %s" % labels())

    # بعد كل المحاولات: لازم الكرت يقول فشل، وفيه أزرار السجل
    time.sleep(30)
    log("صورة النهاية: %s" % wd.shot(args.out, "F05_final"))
    final_labels = [n["label"] for n in wd.nodes(wd.dump_xml())]
    log("اللي على الشاشة في النهاية: %s" % (" | ".join(final_labels)[:400]))
    for needle in COPY_LABELS:
        log("هل يوجد «%s»: %s" % (needle, any(needle in l for l in final_labels)))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
