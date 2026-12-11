#!/usr/bin/env python3
"""مشي خطّي بسيط جوه التطبيق: خطوات ثابتة بالترتيب، صورة بعد كل خطوة.

الفرق بينه وبين ui_journey.py إنه مفيهوش أحكام ولا انتظار ذكي ولا تحليل:
بيدوس على العنصر اللي اسمه مكتوب في الخطوة، لو ملقاهوش بيكتب كده ويكمّل،
وبيصوّر بعد كل خطوة. الغرض إنه ميفشلش أبدًا، وإن الصور تتحكم فيها بعينك.

    python3 tools/ui_linear.py --package com.aistudio.rafiqaltalib.app.tlzqbp --out walk-output
"""
import argparse
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PACKAGE = "com.aistudio.rafiqaltalib.app.tlzqbp"

FILE_TOOLS = [
    "دمج عدة ملفات PDF",
    "تقسيم PDF",
    "استخراج صفحات معينة",
    "ضغط PDF",
    "إضافة علامة مائية",
    "تحويل الصور إلى PDF",
    "تحويل PDF إلى صور",
    "دمج صور وPDF في ملف واحد",
    "تحويل صورة السبورة لملف واضح",
    "إزالة الخلفية",
    "قارئ الباركود",
    "مولد الباركود",
]

TASHKEEL = re.compile(r"[\u064B-\u0652\u0670\u0640]")
PDF_URL = "https://www.w3.org/WAI/ER/tests/xhtml/testfiles/resources/pdf/dummy.pdf"


def sh(cmd, timeout=120):
    p = subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=timeout)
    return p.returncode, (p.stdout or "") + (p.stderr or "")


def plain(text):
    """مقارنة بسيطة: من غير تشكيل، والشكل المختلف للألف والياء والتاء متوحّد."""
    t = TASHKEEL.sub("", text or "")
    for a, b in (("أ", "ا"), ("إ", "ا"), ("آ", "ا"), ("ى", "ي"), ("ئ", "ي"), ("ؤ", "و"), ("ة", "ه")):
        t = t.replace(a, b)
    return t.replace(" ", "")


def dump():
    sh("adb shell uiautomator dump /sdcard/ui.xml")
    return sh("adb shell cat /sdcard/ui.xml")[1]


def nodes(xml_text):
    try:
        root = ET.fromstring(xml_text[xml_text.find("<?xml"):])
    except Exception:
        return []
    out = []
    for n in root.iter("node"):
        label = (n.get("text") or "") + " " + (n.get("content-desc") or "")
        b = n.get("bounds") or ""
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", b)
        if not m:
            continue
        x1, y1, x2, y2 = (int(v) for v in m.groups())
        out.append({"label": label.strip(), "cx": (x1 + x2) // 2, "cy": (y1 + y2) // 2})
    return out


def find(label, scrolls=2):
    want = plain(label)
    for attempt in range(scrolls + 1):
        for n in nodes(dump()):
            if want and want in plain(n["label"]):
                return n
        if attempt < scrolls:
            sh("adb shell input swipe 540 1700 540 900 250")
            time.sleep(1.2)
    return None


def tap(x, y):
    sh("adb shell input tap %d %d" % (x, y))


def shot(out_dir, name):
    path = os.path.join(out_dir, name + ".png")
    sh("adb exec-out screencap -p > '%s'" % path)
    return path


def press(out_dir, label, name, wait=2.0, scrolls=2):
    """بيدوس على أول عنصر فيه النص. لو ملقاهوش بيكتب كده ويكمّل — مفيش فشل هنا."""
    n = find(label, scrolls=scrolls)
    if n is None:
        line = "متلاقاش: %s" % label
        tap(540, 2200)  # مسحة تحت عشان أي حوار مفتوح يتقفل، ومفيش حكم
        time.sleep(1.0)
        shot(out_dir, name + "_missing")
        return line
    tap(n["cx"], n["cy"])
    time.sleep(wait)
    shot(out_dir, name)
    return "داس: %s" % label


def back(wait=1.5):
    sh("adb shell input keyevent KEYCODE_BACK")
    time.sleep(wait)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--package", default=PACKAGE)
    ap.add_argument("--out", default="walk-output")
    args = ap.parse_args()
    os.makedirs(args.out, exist_ok=True)
    lines = []

    sh("adb shell am force-stop %s" % args.package)
    sh("adb shell monkey -p %s -c android.intent.category.LAUNCHER 1" % args.package)
    time.sleep(8)
    shot(args.out, "L00_launch")
    lines.append("فتح التطبيق")

    # لو ظهرت شاشة إذن أو دخول، منقبلها ومنكمّل.
    for label in ("متابعة كضيف", "الدخول كضيف", "تخطي", "التالي", "أثناء استخدام التطبيق", "السماح"):
        n = find(label, scrolls=0)
        if n:
            tap(n["cx"], n["cy"])
            time.sleep(2)
    # شيت تحديد الموقع بيفضل فوق الشاشة ويمنع أي ضغطة بعده، فبنقفله بالرجوع.
    for _ in range(4):
        if "تحديد الموقع" not in sh("adb shell uiautomator dump /sdcard/ui.xml && adb shell cat /sdcard/ui.xml")[1]:
            break
        sh("adb shell input keyevent KEYCODE_BACK")
        time.sleep(2)
    shot(args.out, "L01_after_entry")
    lines.append("الدخول")

    steps = [
        ("دورات", "L02_courses", 3),
        ("الإنجليزية", "L03_english", 3),
        ("الوحدة", "L04_english_unit", 3),
        ("الدرس", "L05_english_lesson", 3),
        ("اختبار", "L06_english_quiz", 3),
    ]
    for label, name, wait in steps:
        lines.append(press(args.out, label, name, wait=wait))
        back()
    shot(args.out, "L07_back_home")

    # الدورات تاني، القسم التاني
    lines.append(press(args.out, "دورات", "L08_courses2", wait=3))
    lines.append(press(args.out, "الحاسب", "L09_computer", wait=3))
    lines.append(press(args.out, "الوحدة", "L10_computer_unit", wait=3))
    lines.append(press(args.out, "الدرس", "L11_computer_lesson", wait=3))
    lines.append(press(args.out, "اختبر", "L12_computer_quiz", wait=3))
    back(2)
    back(2)

    # الألعاب: صورة بعد 5 ثواني وبعد 15 ثانية من بدء السباق
    lines.append(press(args.out, "الألعاب", "L13_games_hub", wait=4))
    lines.append(press(args.out, "المرحلة 1", "L14_stage", wait=3, scrolls=3))
    n = find("ابدأ", scrolls=3)
    if n:
        tap(n["cx"], n["cy"])
        time.sleep(5)
        shot(args.out, "L15_race_5s")
        time.sleep(10)
        shot(args.out, "L16_race_15s")
        lines.append("بدأ السباق وصوّرنا بعد 5 و15 ثانية")
    else:
        shot(args.out, "L15_no_start")
        lines.append("متلاقاش زرار البدء")
    back(2)
    back(2)

    # أدوات المذاكرة: الآلة الحاسبة
    lines.append(press(args.out, "أدوات المذاكرة", "L17_study_tools", wait=3))
    lines.append(press(args.out, "الآلة الحاسبة", "L18_calculator", wait=3))
    for d in ("1", "0", "+", "1", "0", "="):
        n = find(d, scrolls=0)
        if n:
            tap(n["cx"], n["cy"])
            time.sleep(0.6)
    shot(args.out, "L19_calculator_result")
    back(2)
    back(2)

    # أدوات الملفات: الاتناشر واحدة واحدة
    lines.append(press(args.out, "أدوات المذاكرة", "L20_study_tools2", wait=3))
    lines.append(press(args.out, "أدوات الملفات", "L21_files_hub", wait=3))
    for i, tool in enumerate(FILE_TOOLS, start=1):
        lines.append(press(args.out, tool, "L22_file_%02d" % i, wait=3))
        back(2)
    back(2)
    back(2)

    # الدفعات: لازم يفتح النظام الكامل — أربع تابات + إنشاء دفعة بكود انضمام
    lines.append(press(args.out, "دفعات", "L24_batches_hub", wait=5, scrolls=3))
    shot(args.out, "L24b_batches_hub")
    lines.append(press(args.out, "إنشاء", "L25_create_batch", wait=3))
    n = find("اسم", scrolls=2)
    if n:
        tap(n["cx"], n["cy"])
        time.sleep(1.2)
        sh("adb shell input text 'BatchWalk'")
        time.sleep(1.2)
        shot(args.out, "L26_batch_name")
        lines.append("كتبنا اسم الدفعة")
    lines.append(press(args.out, "إنشاء", "L27_batch_created", wait=5))
    shot(args.out, "L28_batch_code")
    back(2)

    # رسالة: المتصفح وملف PDF حقيقي
    lines.append(press(args.out, "رسالة", "L30_rasala", wait=3))
    lines.append(press(args.out, "المتصفح", "L31_browser", wait=5))
    n = find("ابحث", scrolls=0) or find("http", scrolls=0) or find("عنوان", scrolls=0)
    if n:
        tap(n["cx"], n["cy"])
        time.sleep(1.5)
        sh("adb shell input text '%s'" % PDF_URL)
        sh("adb shell input keyevent KEYCODE_ENTER")
        time.sleep(14)
        shot(args.out, "L32_pdf")
        lines.append("فتحنا PDF في المتصفح")
    else:
        shot(args.out, "L32_no_address_bar")
        lines.append("متلاقاش شريط العنوان")

    # محاولة تحميل يوتيوب حقيقية من شاشة رسالة (فيديو قصير).
    lines.append(press(args.out, "رسالة", "L33_rasala_home", wait=3, scrolls=3))
    n = find("الصق", scrolls=2) or find("رابط", scrolls=2) or find("يوتيوب", scrolls=2)
    if n:
        tap(n["cx"], n["cy"])
        time.sleep(1.5)
        sh("adb shell input text 'https://www.youtube.com/watch?v=jNQXAC9IVRw'")
        time.sleep(1.5)
        lines.append(press(args.out, "تحميل", "L34_yt_start", wait=7))
        shot(args.out, "L35_yt_sheet")
        sheet = screen_text()
        heights = sorted({int(h) for h in re.findall(r"(\d{3,4})\s*[pP]", sheet)}, reverse=True)
        lines.append("الجودات اللي ظهرت في الشيت: %s" % (heights or "مفيش"))
        # زرار التأكيد جوه الشيت لو ظهر
        press(args.out, "تحميل", "L35b_yt_confirm", wait=4, scrolls=1)
        shot(args.out, "L36_yt_after_confirm")
        speeds = []
        for i in range(6):
            time.sleep(10)
            shot(args.out, "L37_yt_wait_%02d" % i)
            t = screen_text()
            m = re.search(r"([\d.]+)\s*ك\.ب/ث", t)
            pct = re.search(r"(\d{1,3})\s*%", t)
            speeds.append("%s%% @ %s" % (pct.group(1) if pct else "?", (m.group(1) + " KB/s") if m else "no speed"))
        lines.append("السرعة اللي شوفناها كل 10 ثواني: %s" % " | ".join(speeds))
    else:
        shot(args.out, "L33_no_paste_field")
        lines.append("متلاقاش خانة لصق رابط في رسالة")

    rows = sh("adb shell content query --uri content://media/external/downloads "
              "--projection _display_name:relative_path")[1]
    rafid = [ln.strip() for ln in rows.splitlines() if "رسالة" in ln]
    lines.append("صفوف MediaStore في رسالة: %s" % (" || ".join(rafid[:3]) if rafid else "مفيش"))

    path = os.path.join(args.out, "linear-report.md")
    with open(path, "w", encoding="utf-8") as f:
        f.write("# مشي خطّي — تقرير\n\n")
        for ln in lines:
            f.write("- %s\n" % ln.replace("\n", " "))
        f.write("\nالصور في نفس المجلد، كل خطوة ليها صورة.\n")
    print("wrote", path)
    return 0


if __name__ == "__main__":
    sys.exit(main())
