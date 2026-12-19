#!/usr/bin/env python3
"""مشي قصير ومباشر على الألعاب: الرئيسية ← الألعاب ← المرحلة 1 ← ابدأ السباق، وصور للسباق.

المشي الطويل (ui_journey / ui_linear) بيتوه: بيدوس رجوع كتير لدرجة إنه بيخرج من
التطبيق ويلاقي نفسه في تطبيق جوجل، فمفيش ولا صورة للسباق نفسه. السكربت ده بيعمل
حاجة واحدة بس: بيوصل للسباق ويصوّره، وبيكتب كل خطوة عملها في اللوج.

بيشتغل مع أي APK فيه extra اسمه walk_mode (بيتخطى شيت تحديد الموقع وشيت الأذونات).
ولو الـ extra مأثرش، بيدوس على أزرار الشيتات بنفسه وبيرجع للتطبيق لو خرج منه.
"""

import argparse
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET

DEFAULT_PACKAGE = "com.aistudio.rafiqaltalib.app.tlzqbp"

# أزرار الشيتات/الأذونات بترتيب الأولوية. أول واحد موجود بيتداس.
SHEET_BUTTONS = (
    "متابعة كضيف",
    "الدخول كضيف",
    "الدخول كزائر",
    "تخطي",
    "التالي",
    "أثناء استخدام التطبيق",
    "السماح",
    "تحديد الموقع الآن",
    "السماح بالموقع",
    "ليس الآن",
    "لاحقًا",
    "إغلاق",
    "متابعة",
    "ابدأ",
)

# الرئيسية بتتعرف بعناصرها الحقيقية بس. «متعلم» موجود في لوجو شاشة الدخول،
# فلو حسبناها علامة على الرئيسية المشي بيقف على شاشة الدخول ويقول إنه وصل.
HOME_MARKERS = ("أدوات المذاكرة", "مركز الألعاب", "ألعاب المذاكرة", "دفعاتي", "المصحف")
LOGIN_MARKERS = ("تخطي للتجربة", "تسجيل الدخول", "كلمة المرور", "إنشاء حساب جديد", "تسجيل الدخول بجوجل")


def sh(cmd, timeout=120):
    try:
        p = subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=timeout)
        return (p.stdout or "") + (p.stderr or "")
    except subprocess.TimeoutExpired:
        return "TIMEOUT: " + cmd


def dump_xml():
    sh("adb shell uiautomator dump /sdcard/wg.xml", timeout=90)
    out = sh("adb shell cat /sdcard/wg.xml", timeout=90)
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
        text = (n.get("text") or "").strip()
        desc = (n.get("content-desc") or "").strip()
        label = text or desc
        if not label:
            continue
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds") or "")
        if not m:
            continue
        x1, y1, x2, y2 = map(int, m.groups())
        if x2 <= x1 or y2 <= y1:
            continue
        items.append({
            "label": label,
            "cx": (x1 + x2) // 2,
            "cy": (y1 + y2) // 2,
            "clickable": n.get("clickable") == "true",
        })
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


def keyboard_up():
    out = sh("adb shell dumpsys input_method 2>/dev/null | grep -m1 mInputShown", timeout=60)
    return "mInputShown=true" in out


def tap(x, y):
    sh("adb shell input tap %d %d" % (x, y), timeout=60)
    time.sleep(1.6)


def swipe_up():
    sh("adb shell input swipe 540 1300 540 600 320", timeout=60)
    time.sleep(1.2)


def shot(out_dir, name):
    os.makedirs(out_dir, exist_ok=True)
    path = os.path.join(out_dir, name + ".png")
    sh("adb exec-out screencap -p > '%s'" % path, timeout=120)
    return path


def focused_package():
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


def clear_way_in(package, log, tries=22):
    """بيدوس على أزرار الشيتات لحد ما عناصر الرئيسية تبان، وبيرجع للتطبيق لو خرج منه."""
    for i in range(tries):
        if focused_package() not in ("", package):
            log("التركيز خرج من التطبيق (%s) — بنرجّعه" % focused_package())
            launch(package)
            continue
        xml = dump_xml()
        items = nodes(xml)
        log("محاولة %d: %d عنصر ظاهر" % (i + 1, len(items)))
        if not items:
            time.sleep(2)
            continue
        hits = sum(1 for m in HOME_MARKERS if any(m in n["label"] for n in items))
        has_login = any(any(m in n["label"] for m in LOGIN_MARKERS) for n in items)
        has_sheet = any(
            ("تحديد الموقع" in n["label"]) or ("تثبيت الموقع" in n["label"]) or ("الأذونات" in n["label"])
            for n in items
        )
        log("علامات الرئيسية: %d، شاشة دخول: %s، شيت: %s" % (hits, has_login, has_sheet))
        if hits >= 2 and not has_login and not has_sheet:
            return True
        pressed = False
        for label in SHEET_BUTTONS:
            n = find(xml, label)
            if n:
                log("بندوس: %s" % label)
                tap(n["cx"], n["cy"])
                time.sleep(1.4)
                if keyboard_up():
                    log("الكيبورد فتح — بنقفله")
                    sh("adb shell input keyevent KEYCODE_BACK", timeout=60)
                    time.sleep(1.2)
                pressed = True
                break
        if not pressed:
            log("مفيش زرار شيت معروف — بنستنى")
            time.sleep(2)
    return False


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--package", default=DEFAULT_PACKAGE)
    ap.add_argument("--out", default="walk-output")
    args = ap.parse_args()

    log_lines = []

    def log(msg):
        line = "[%s] %s" % (time.strftime("%H:%M:%S"), msg)
        log_lines.append(line)
        print(line, flush=True)

    log("بداية المشي على الألعاب — الباكدج %s" % args.package)
    launch(args.package)
    log("فتحنا التطبيق بوضع walk_mode — التركيز: %s" % focused_package())

    ready = clear_way_in(args.package, log)
    log("الرئيسية واضحة: %s" % ready)
    log("صورة الرئيسية: %s" % shot(args.out, "G00_home"))

    # مدخل السباق على الرئيسية اسمه «مركز الألعاب التعليمية»، وكارت «ألعاب المذاكرة»
    # بيوصل لنفس المكان. «ألعاب الذكاء» حاجة تانية خالص (شطرنج وألغاز).
    ENTRY_NEEDLES = ("مركز الألعاب التعليمية", "ألعاب المذاكرة", "الألعاب")
    xml = dump_xml()
    entry = next((find(xml, n) for n in ENTRY_NEEDLES if find(xml, n)), None)
    if not entry:
        for _ in range(10):
            swipe_up()
            xml = dump_xml()
            entry = next((find(xml, n) for n in ENTRY_NEEDLES if find(xml, n)), None)
            if entry:
                break
    if not entry:
        log("مفيش مدخل للألعاب على الرئيسية — بنقف")
        log("صورة: %s" % shot(args.out, "G01_no_games_entry"))
        write_log(args.out, log_lines)
        return 1

    log("بندوس على مدخل الألعاب: %s" % entry["label"])
    tap(entry["cx"], entry["cy"])
    time.sleep(5)
    log("التركيز بعد الدخول: %s" % focused_package())
    log("صورة مركز الألعاب: %s" % shot(args.out, "G02_games_hub"))

    # ممكن نكون على شاشة الألعاب العامة، والسباق نفسه جوه كارت «ركض المتفوقين».
    for _ in range(3):
        xml = dump_xml()
        if find(xml, "المرحلة 1") or find(xml, "ابدأ المرحلة"):
            break
        deeper = find(xml, "ركض المتفوقين") or find(xml, "مركز الألعاب التعليمية")
        if not deeper:
            break
        log("بننزل خطوة جوه الألعاب: %s" % deeper["label"])
        tap(deeper["cx"], deeper["cy"])
        time.sleep(5)
        log("صورة: %s" % shot(args.out, "G02b_games_deeper"))

    # مركز الألعاب بيبدأ بالشخصيات، وقائمة المراحل في النص بين العنوان والمتجر.
    # بنرجع لأول الشاشة، وبعدين ناخد أول كارت قابل للضغط تحت عنوان «اختر المرحلة»
    # بدل ما ننزل لحد المتجر ونختار حاجة غلط.
    for _ in range(3):
        sh("adb shell input swipe 540 600 540 1300 300", timeout=60)
        time.sleep(0.8)
    xml = dump_xml()
    stage = find(xml, "المرحلة 1")
    if not stage:
        header = find(xml, "اختر المرحلة")
        if header:
            below = [n for n in nodes(xml)
                     if n["clickable"] and header["cy"] < n["cy"] < header["cy"] + 700]
            below.sort(key=lambda n: n["cy"])
            if below:
                stage = below[0]
                log("بنختار أول كارت مرحلة تحت العنوان: %s" % stage["label"][:40])
        if not stage:
            for _ in range(2):
                swipe_up()
                time.sleep(0.8)
                xml = dump_xml()
                header = find(xml, "اختر المرحلة")
                if header:
                    below = [n for n in nodes(xml)
                             if n["clickable"] and header["cy"] < n["cy"] < header["cy"] + 700]
                    below.sort(key=lambda n: n["cy"])
                    if below:
                        stage = below[0]
                        log("بنختار أول كارت مرحلة تحت العنوان: %s" % stage["label"][:40])
                        break
    if not stage:
        log("مفيش «المرحلة 1» في مركز الألعاب")
        log("صورة: %s" % shot(args.out, "G03_no_stage"))
        write_log(args.out, log_lines)
        return 1

    log("بندوس على المرحلة: %s" % stage["label"])
    tap(stage["cx"], stage["cy"])
    time.sleep(4)
    log("صورة المرحلة: %s" % shot(args.out, "G04_stage"))

    xml = dump_xml()
    start = find(xml, "ابدأ المرحلة") or find(xml, "ابدأ اللعب") or find(xml, "ابدأ")
    if not start:
        for _ in range(3):
            swipe_up()
            xml = dump_xml()
            start = find(xml, "ابدأ المرحلة") or find(xml, "ابدأ اللعب") or find(xml, "ابدأ")
            if start:
                break
    if not start:
        log("مفيش زرار بدء للمرحلة")
        log("صورة: %s" % shot(args.out, "G05_no_start"))
        write_log(args.out, log_lines)
        return 1

    log("بندوس على البدء: %s" % start["label"])
    tap(start["cx"], start["cy"])
    for secs, name in ((5, "G06_race_5s"), (10, "G07_race_15s"), (5, "G08_race_20s"), (5, "G09_race_25s")):
        time.sleep(secs)
        log("صورة بعد %s: %s" % (name, shot(args.out, name)))

    write_log(args.out, log_lines)
    return 0


def write_log(out_dir, lines):
    os.makedirs(out_dir, exist_ok=True)
    with open(os.path.join(out_dir, "walk_games.log"), "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")


if __name__ == "__main__":
    raise SystemExit(main())
