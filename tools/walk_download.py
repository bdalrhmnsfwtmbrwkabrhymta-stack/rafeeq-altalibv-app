#!/usr/bin/env python3
"""إثبات التحميل من يوتيوب بالصورة: رابط حقيقي، ثم صور عند ٣٠ و٦٠ و٩٠ ثانية،
وبعدها مقاس الملف اللي نزل على الجهاز.

الهدف مش إن السكربت يقول «تمام»، الهدف إن الصور تبان فيها السرعة بتتحرك
والنسبة بتعدّي النقطة اللي كان بيقف عندها. لو وقف، اللوج بيقول وقف فين.
"""

import argparse
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET

DEFAULT_PACKAGE = "com.aistudio.rafiqaltalib.app.tlzqbp"
# فيديو حقيقي معروف (Big Buck Bunny) — رابط اتأكد إنه شغال قبل الاستخدام.
DEFAULT_URL = "https://www.youtube.com/watch?v=aqz-KE-bpKQ"

SHEET_BUTTONS = (
    "تحديد الموقع الآن", "متابعة كضيف", "الدخول كضيف", "تخطي", "التالي",
    "أثناء استخدام التطبيق", "السماح", "ليس الآن", "إغلاق", "متابعة",
)
HOME_MARKERS = ("أدوات المذاكرة", "مركز الألعاب", "دفعات", "الرسالة", "المصحف")
LOGIN_MARKERS = ("تخطي للتجربة", "تسجيل الدخول", "كلمة المرور", "إنشاء حساب جديد")
DOWNLOAD_DIRS = ("/sdcard/Download/رسالة/Video", "/sdcard/Download/رسالة", "/sdcard/Download/Rasala", "/sdcard/Download")


def sh(cmd, timeout=120):
    try:
        p = subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=timeout)
        return (p.stdout or "") + (p.stderr or "")
    except subprocess.TimeoutExpired:
        return "TIMEOUT: " + cmd


def dump_xml():
    sh("adb shell uiautomator dump /sdcard/wl.xml", timeout=90)
    out = sh("adb shell cat /sdcard/wl.xml", timeout=90)
    return out if "<hierarchy" in out else ""


def nodes(xml):
    items = []
    if not xml:
        return items
    try:
        root = ET.fromstring(xml)
    except Exception:
        return items
    for n in root.iter("node"):
        label = (n.get("text") or "").strip() or (n.get("content-desc") or "").strip()
        if not label:
            continue
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds") or "")
        if not m:
            continue
        x1, y1, x2, y2 = map(int, m.groups())
        if x2 <= x1 or y2 <= y1:
            continue
        items.append({"label": label, "cx": (x1 + x2) // 2, "cy": (y1 + y2) // 2,
                      "clickable": n.get("clickable") == "true",
                      "cls": n.get("class") or ""})
    return items


def find(xml, needle):
    items = nodes(xml)
    for n in items:
        if needle in n["label"] and n["clickable"]:
            return n
    for n in items:
        if needle in n["label"]:
            return n
    return None


def tap(x, y):
    sh("adb shell input tap %d %d" % (x, y), timeout=60)
    time.sleep(1.6)


def keyboard_up():
    out = sh("adb shell dumpsys input_method 2>/dev/null | grep -m1 mInputShown", timeout=60)
    return "mInputShown=true" in out


def close_keyboard():
    if keyboard_up():
        sh("adb shell input keyevent KEYCODE_BACK", timeout=60)
        time.sleep(1.2)


def shot(out, name):
    os.makedirs(out, exist_ok=True)
    path = os.path.join(out, name + ".png")
    sh("adb exec-out screencap -p > '%s'" % path, timeout=120)
    return path


def focused():
    out = sh("adb shell dumpsys window 2>/dev/null | grep -m1 mCurrentFocus", timeout=90)
    m = re.search(r"([A-Za-z0-9_.]+)/[A-Za-z0-9_.]+", out)
    return m.group(1) if m else ""


def launch(package):
    sh("adb shell am force-stop %s" % package, timeout=90)
    time.sleep(1)
    started = sh("adb shell am start -n %s/.MainActivity --ez walk_mode true" % package, timeout=120)
    if "Error" in started or "Warning" in started:
        sh("adb shell monkey -p %s -c android.intent.category.LAUNCHER 1" % package, timeout=180)
    time.sleep(8)


def reach_home(package, log, tries=20):
    for _ in range(tries):
        if focused() not in ("", package):
            log("خرجنا من التطبيق (%s) — بنرجّعه" % focused())
            launch(package)
            continue
        xml = dump_xml()
        items = nodes(xml)
        hits = sum(1 for m in HOME_MARKERS if any(m in n["label"] for n in items))
        login = any(any(m in n["label"] for m in LOGIN_MARKERS) for n in items)
        if hits >= 2 and not login:
            return True
        pressed = False
        for label in SHEET_BUTTONS:
            n = find(xml, label)
            if n:
                log("بندوس: %s" % label)
                tap(n["cx"], n["cy"])
                close_keyboard()
                pressed = True
                break
        if not pressed:
            time.sleep(2)
    return False


def media_files():
    out = []
    for d in DOWNLOAD_DIRS:
        listing = sh("adb shell ls -l '%s' 2>/dev/null" % d, timeout=60)
        for line in listing.splitlines():
            if re.search(r"\.(mp4|m4a|webm|mkv|part)$", line, re.I):
                out.append("%s: %s" % (d, line.strip()))
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--package", default=DEFAULT_PACKAGE)
    ap.add_argument("--out", default="walk-output")
    ap.add_argument("--url", default=DEFAULT_URL)
    args = ap.parse_args()

    lines = []

    def log(msg):
        line = "[%s] %s" % (time.strftime("%H:%M:%S"), msg)
        lines.append(line)
        print(line, flush=True)

    log("بداية مشي التحميل — الرابط %s" % args.url)
    launch(args.package)
    ready = reach_home(args.package, log)
    log("الرئيسية جاهزة: %s" % ready)
    log("صورة الرئيسية: %s" % shot(args.out, "D00_home"))

    # ندخل الرسالة
    xml = dump_xml()
    entry = find(xml, "الرسالة") or find(xml, "تحميل الفيديوهات") or find(xml, "زاجل")
    if not entry:
        for _ in range(10):
            sh("adb shell input swipe 540 1300 540 600 320", timeout=60)
            time.sleep(1.2)
            xml = dump_xml()
            entry = find(xml, "الرسالة") or find(xml, "تحميل الفيديوهات") or find(xml, "زاجل")
            if entry:
                break
    if not entry:
        log("مفيش مدخل «الرسالة» على الرئيسية")
        log("صورة: %s" % shot(args.out, "D01_no_rasala"))
        write_log(args.out, lines)
        return 1
    log("بندوس الرسالة: %s" % entry["label"])
    tap(entry["cx"], entry["cy"])
    time.sleep(5)
    log("صورة الرسالة: %s" % shot(args.out, "D02_rasala"))

    # شاشة الرسالة بتبدأ بزر «تحميل جديد»، والخانة اللي فيها النص ده عنوان مش
    # مربع كتابة. لازم ندوس الزرار الأول وبعده نكتب في الـEditText الحقيقي.
    xml = dump_xml()
    newbtn = find(xml, "تحميل جديد") or find(xml, "＋") or find(xml, "الجديد")
    if newbtn:
        log("بندوس تحميل جديد: %s" % newbtn["label"][:40])
        tap(newbtn["cx"], newbtn["cy"])
        time.sleep(3)
        log("صورة شاشة التحميل الجديد: %s" % shot(args.out, "D02b_new_download"))

    # خانة الرابط: أول عنصر إدخال في الشاشة
    xml = dump_xml()
    field = None
    for n in nodes(xml):
        if "EditText" in n["cls"] or "اكتب" in n["label"] or "رابط" in n["label"] or "الصق" in n["label"]:
            field = n
            break
    if not field:
        log("مفيش خانة رابط ظاهرة")
        log("صورة: %s" % shot(args.out, "D03_no_field"))
        write_log(args.out, lines)
        return 1
    log("بندوس خانة الرابط: %s" % field["label"][:40])
    tap(field["cx"], field["cy"])
    time.sleep(1.5)
    sh("adb shell input text '%s'" % args.url, timeout=90)
    time.sleep(1.5)
    close_keyboard()
    log("صورة بعد كتابة الرابط: %s" % shot(args.out, "D04_url_typed"))

    # زرار التحميل
    xml = dump_xml()
    go = None
    for label in ("اختر الجودة", "اختيار الجودة", "ابدأ التحميل", "تنزيل الآن", "تحميل الآن", "تنزيل", "ابدأ", "جلب"):
        cand = find(xml, label)
        if cand and "لا تحميل" not in cand["label"] and "جارٍ" not in cand["label"]:
            go = cand
            break
    if not go:
        log("مفيش زرار تحميل")
        log("صورة: %s" % shot(args.out, "D05_no_go"))
        write_log(args.out, lines)
        return 1
    log("بندوس: %s" % go["label"])
    tap(go["cx"], go["cy"])

    # ممكن يظهر اختيار جودة
    time.sleep(6)
    log("صورة بعد البدء: %s" % shot(args.out, "D06_after_start"))
    # الورقة بتفتح على «جاري تجهيز العنوان وخيارات الجودة» وبتحتاج وقت على
    # الإموليتور (شبكة بطيئة) قبل ما الصفوف تظهر. أول مرة استنينا ٦ ثواني
    # بس فالسكربت شاف الورقة فاضية وعدّى، فالتحميل عمره ما اتبدأ.
    pick = None
    deadline = time.time() + 150
    while time.time() < deadline:
        xml = dump_xml()
        for label in ("1080", "720", "480", "MP4", "فيديو", "صوت", "جودة"):
            cand = find(xml, label)
            if cand:
                pick = cand
                break
        if pick:
            break
        log("لسه مستنيين صفوف الجودة. اللي على الشاشة: %s" % (" | ".join(n["label"][:28] for n in nodes(xml))[:300]))
        time.sleep(15)
    if not pick:
        # من غير السطر ده المشي كان بيعدّي مرحلة اختيار الجودة في صمت،
        # ومحدش يعرف ليه التحميل مابيبدأش: بنكتب كل اللي على الشاشة.
        log("مفيش صف جودة. اللي على الشاشة: %s" % (" | ".join(n["label"][:30] for n in nodes(xml))[:700]))
    if pick:
        log("بندوس اختيار: %s" % pick["label"][:40])
        tap(pick["cx"], pick["cy"])
        time.sleep(2)
        # بعد اختيار الجودة، التحميل نفسه بيبدأ من زرار «بدء التحميل».
        start = None
        start_deadline = time.time() + 60
        while time.time() < start_deadline and start is None:
            for label in ("بدء التحميل", "ابدأ التحميل", "بدء", "تحميل"):
                cand = find(dump_xml(), label)
                if cand and "لا تحميل" not in cand["label"] and "جارٍ" not in cand["label"]:
                    start = cand
                    break
            if start is None:
                time.sleep(10)
        if start:
            log("بندوس بدء التحميل: %s" % start["label"][:40])
            tap(start["cx"], start["cy"])
        else:
            log("مفيش زرار بدء التحميل. اللي على الشاشة: %s" % (" | ".join(n["label"][:30] for n in nodes(dump_xml()))[:700]))

    for secs, name in ((30, "D07_30s"), (30, "D08_60s"), (30, "D09_90s"), (60, "D10_150s")):
        time.sleep(secs)
        log("صورة بعد %s: %s" % (name, shot(args.out, name)))
        log("ملفات على الجهاز: %s" % (" | ".join(media_files()) or "مفيش"))

    log("الملفات النهائية: %s" % (" | ".join(media_files()) or "مفيش"))

    # لوج الجهاز: هنا بيكتب yt-dlp سبب فشله الحقيقي، وإحنا كنا بنرميه.
    os.makedirs(args.out, exist_ok=True)
    pid = sh("adb shell pidof %s" % args.package, timeout=60).strip().split()[0:1]
    pid_arg = ("--pid=%s" % pid[0]) if pid else ""
    logcat = sh("adb logcat -d -v brief %s | grep -iE 'yt-dlp|youtubedl|ytdlp|Extraction|Rafid|Download|EngineDiag|Exception' | tail -400" % pid_arg, timeout=120)
    with open(os.path.join(args.out, "logcat_download.txt"), "w", encoding="utf-8") as f:
        f.write(logcat or "empty")
    log("لوج الجهاز اتحفظ: %s سطر" % len(logcat.splitlines()))
    write_log(args.out, lines)
    return 0


def write_log(out, lines):
    os.makedirs(out, exist_ok=True)
    with open(os.path.join(out, "walk_download.log"), "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")


if __name__ == "__main__":
    raise SystemExit(main())
