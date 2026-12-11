#!/usr/bin/env python3
"""رحلة مقصودة جوه التطبيق: تروح للحاجات اللي صاحب التطبيق طلبها بالاسم، وتختبرها.

مش ضغط عشوائي: كل خطوة ليها هدف، وصورة، وحكم (نجح / فشل) مبني على اللي ظاهر
على الشاشة. أي قسم مش عارفين نوصله بيتكتب "متوصلناش" بالسبب، مش بيتعدى صامت.

الاستخدام:
    python3 tools/ui_journey.py --package com.aistudio.rafiqaltalib.app.tlzqbp --out walk-output
"""
import argparse
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

ALLOW_LABELS = ("أثناء استخدام التطبيق", "While using the app", "السماح", "Allow", "موافق", "OK")
SKIP_LABELS = ("google", "جوجل", "sign in with")


def sh(cmd, timeout=120):
    p = subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=timeout)
    return p.returncode, (p.stdout or "") + (p.stderr or "")


def adb(*args, timeout=120):
    return sh("adb " + " ".join(args), timeout=timeout)


def dump_xml():
    for _ in range(3):
        adb("shell uiautomator dump /sdcard/ui.xml", timeout=90)
        _c, xml_text = sh("adb shell cat /sdcard/ui.xml", timeout=60)
        if xml_text.strip().startswith("<?xml"):
            return xml_text
        time.sleep(1)
    return ""


def _bounds(node):
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds") or "")
    if not m:
        return None
    x1, y1, x2, y2 = map(int, m.groups())
    if x2 <= x1 or y2 <= y1:
        return None
    return x1, y1, x2, y2


def parse(xml_text):
    if not xml_text:
        return "", []
    try:
        root = ET.fromstring(xml_text)
    except Exception:
        return "", []
    controls, texts = [], []

    def walk(node, clickable_ancestor):
        b = _bounds(node)
        if node.get("clickable") == "true" and b:
            clickable_ancestor = b
        t = (node.get("text") or "").strip()
        d = (node.get("content-desc") or "").strip()
        if t:
            texts.append(t)
        label = t or d
        if label and clickable_ancestor:
            x1, y1, x2, y2 = clickable_ancestor
            controls.append({"label": label, "cx": (x1 + x2) // 2, "cy": (y1 + y2) // 2})
        for child in list(node):
            walk(child, clickable_ancestor)

    walk(root, None)
    return "|".join(sorted(set(texts))), controls


def screen_text():
    return parse(dump_xml())[0]


def tap(x, y):
    adb("shell input tap %d %d" % (x, y), timeout=60)


def back():
    adb("shell input keyevent KEYCODE_BACK", timeout=60)
    time.sleep(1.5)


def screen_size():
    _c, out = adb("shell wm size", timeout=60)
    m = re.search(r"(\d+)x(\d+)", out)
    return (int(m.group(1)), int(m.group(2))) if m else (1080, 1920)


def swipe_up():
    w, h = screen_size()
    adb("shell input swipe %d %d %d %d 300" % (w // 2, int(h * 0.75), w // 2, int(h * 0.30)), timeout=60)
    time.sleep(1.2)


def dismiss_system_dialog():
    xml_text = dump_xml()
    try:
        root = ET.fromstring(xml_text)
    except Exception:
        return False
    package = root.get("package") or ""
    if package and "permissioncontroller" not in package and package != "android":
        return False
    for node in root.iter("node"):
        if (node.get("text") or "").strip() in ALLOW_LABELS:
            b = _bounds(node)
            if b:
                tap((b[0] + b[2]) // 2, (b[1] + b[3]) // 2)
                time.sleep(1.5)
                return True
    return False


_TASHKEEL = re.compile("[\u0610-\u061A\u064B-\u065F\u0670\u06D6-\u06ED]")


def _norm(text):
    """توحيد النص العربي للمقارنة: نشيل التشكيل ونوحّد الألف والياء والتاء المربوطة.

    من غيره، «فورًا» في التطبيق مش بتساوي «فوراً» في الباحث، والفرق حرف واحد
    بيرجّع «الزرار مش موجود» وهو موجود.
    """
    if not text:
        return ""
    t = _TASHKEEL.sub("", text)
    t = re.sub("[\u0623\u0625\u0622\u0671]", "\u0627", t)
    t = t.replace("\u0649", "\u064A").replace("\u0626", "\u064A").replace("\u0624", "\u0648").replace("\u0629", "\u0647")
    t = re.sub("\\s+", " ", t)
    return t.strip()


def find(label_part, scrolls=5):
    """بيدور على عنصر بالنص، وينزل بالشاشة لو مش ظاهر."""
    for attempt in range(scrolls + 1):
        _text, controls = parse(dump_xml())
        needle = _norm(label_part)
        for c in controls:
            if needle and needle in _norm(c["label"]):
                return c
        if attempt < scrolls:
            swipe_up()
    return None


def press(label_part, scrolls=5):
    dismiss_sheet_now()
    c = find(label_part, scrolls)
    if c is None:
        # الشيت ممكن يظهر في نفس اللحظة اللي بنضغط فيها، فبنشيله ونجرب تاني
        dismiss_sheet_now()
        c = find(label_part, scrolls)
    if c is None:
        return False
    tap(c["cx"], c["cy"])
    time.sleep(1.6)
    return True


_SHEET_MARKERS = ("تحديد الموقع", "تثبيت الموقع")


def _sheet_visible():
    text = screen_text()
    return any(marker in text for marker in _SHEET_MARKERS)


def dismiss_sheet_now():
    """بيقفل شيت تحديد الموقع اللي بيظهر بعد الدخول بشوية.

    الشيت بييجي متأخر، فأي انتظار بيرجع قبل ما يظهر، وبيغطي شاشة الرئيسية
    اللي وراه. الحل إن كل ضغطة تتأكد الأول إن مفيش شيت، ولو فيه يتقفل
    بالرجوع، ولو الرجوع مجابش نتيجة بنختار مدينة زي أي مستخدم.
    """
    for _ in range(3):
        if not _sheet_visible():
            return True
        adb("shell input keyevent KEYCODE_BACK", timeout=60)
        time.sleep(2)
    if _sheet_visible():
        for city in ("القاهرة", "الجيزة", "المنصورة", "الإسكندرية"):
            c = find(city, scrolls=1)
            if c:
                tap(c["cx"], c["cy"])
                time.sleep(3)
                break
    return not _sheet_visible()


def press_last(label_part, scrolls=6):
    """بيدوس على آخر عنصر مطابق بعد ما ينزل لآخر الشاشة.

    «افتح الكل» مكتوبة فوق كل قسم في الرئيسية، وقسم أدوات المذاكرة هو آخر قسم،
    فآخر واحد في الشجرة هو بتاعه. من غير كده بنفتح قسم تاني بالغلط.
    """
    dismiss_sheet_now()
    for _ in range(scrolls):
        swipe_up()
    _text, controls = parse(dump_xml())
    needle = _norm(label_part)
    matches = [c for c in controls if needle and needle in _norm(c["label"])]
    if not matches:
        return False
    c = matches[-1]
    tap(c["cx"], c["cy"])
    time.sleep(1.6)
    return True


def press_outside_bottom_bar(label_part, scrolls=8):
    """بيدوس على عنصر بالنص لكن مش من شريط التابات اللي تحت.

    «دفعات» موجودة مرتين: كارت في الرئيسية وزر في الشريط السفلي. لو دوسنا أول
    واحد في الشجرة ممكن نختبر نفس المدخل مرتين، فبندوس اللي فوق الشريط بس.
    """
    dismiss_sheet_now()
    _w, h = screen_size()
    limit = h - int(h * 0.09)
    for attempt in range(scrolls + 1):
        _text, controls = parse(dump_xml())
        needle = _norm(label_part)
        for c in controls:
            if needle and needle in _norm(c["label"]) and c["cy"] < limit:
                tap(c["cx"], c["cy"])
                time.sleep(1.6)
                return True
        if attempt < scrolls:
            swipe_up()
    return False


def screenshot(out_dir, name):
    path = os.path.join(out_dir, "journey", name + ".png")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    adb("exec-out screencap -p > " + path, timeout=90)
    return path


def launch(package):
    # بنفتح التطبيق بوضع المشي الصريح، عشان شيت تحديد الموقع وشيت الأذونات
    # ميقفوش قدام أول ضغطة. غير كده كل مشي بيتحاكم على شيت مش على التطبيق.
    started = adb("shell am start -n %s/.MainActivity --ez walk_mode true" % package, timeout=120)
    if "Error" in started[1] or "Warning" in started[1]:
        adb("shell monkey -p %s -c android.intent.category.LAUNCHER 1" % package, timeout=180)
    time.sleep(9)


def dismiss_blocking_sheet():
    """شيت تحديد الموقع بيغطي الشاشة أول تشغيل، فأي ضغطة بعده بتضيع.

    بنقفل أي شيت زي ده بالرجوع قبل ما نبدأ نمشي، وبنرجّع True لو الشاشة بقت
    واضحة، عشان المشي يتحاكم على الشاشات اللي بعده مش على الشيت.
    """
    for _ in range(4):
        text = screen_text()
        if ("تحديد الموقع" not in text) and ("تثبيت الموقع" not in text):
            return True
        adb("shell input keyevent KEYCODE_BACK", timeout=60)
        time.sleep(2)
    return False


def ensure_home(timeout=45):
    """يستنى الشاشة الرئيسية، ويقفل شيت تحديد الموقع كل مرة يظهر فيها.

    الشيت بيظهر متأخر شوية بعد الدخول، فمجرد ما نقفله مرة واحدة مش كفاية:
    بنستنى لحد ما نلاقي عناصر الرئيسية فعلًا قبل أي ضغطة.
    """
    deadline = time.time() + timeout
    while time.time() < deadline:
        text = screen_text()
        if ("تحديد الموقع" in text) or ("تثبيت الموقع" in text):
            adb("shell input keyevent KEYCODE_BACK", timeout=60)
            time.sleep(2)
            continue
        if ("أدوات المذاكرة" in text) or ("الألعاب" in text) or ("الإنجليزية" in text):
            return True
        time.sleep(2)
    return False


def enter_guest(package):
    launch(package)
    for _ in range(3):
        c = find("تخطي", scrolls=6)
        if c:
            tap(c["cx"], c["cy"])
            time.sleep(5)
            if "أهلاً بعودتك" not in screen_text():
                ensure_home()
                return True
        launch(package)
    return False


class Journey:
    def __init__(self, out_dir):
        self.out = out_dir
        self.steps = []

    def record(self, name, verdict, detail, shot=None):
        self.steps.append((name, verdict, detail, os.path.basename(shot) if shot else "-"))
        print("%-40s %-6s %s" % (name, verdict, detail))

    def ok(self, name, detail, shot=None):
        self.record(name, "نجح", detail, shot)

    def bad(self, name, detail, shot=None):
        self.record(name, "فشل", detail, shot)

    def write(self):
        path = os.path.join(self.out, "journey-report.md")
        with open(path, "w", encoding="utf-8") as f:
            f.write("# رحلة مقصودة جوه التطبيق\n\n")
            ok = sum(1 for s in self.steps if s[1] == "نجح")
            f.write("- خطوات: %d | نجح: %d | فشل: %d\n\n" % (len(self.steps), ok, len(self.steps) - ok))
            f.write("| الخطوة | الحكم | التفاصيل | صورة |\n|---|---|---|---|\n")
            for name, verdict, detail, shot in self.steps:
                f.write("| %s | %s | %s | %s |\n" % (
                    name.replace("|", "/"), verdict, detail.replace("|", "/"), shot))
        return path



# ---------- ملفات اختبار حقيقية للرحلة ----------
def _make_test_pdf(pages=2):
    objs = [b"<< /Type /Catalog /Pages 2 0 R >>"]
    kids = " ".join("%d 0 R" % (3 + i * 2) for i in range(pages))
    objs.append(("<< /Type /Pages /Count %d /Kids [%s] >>" % (pages, kids)).encode())
    for i in range(pages):
        content = ("BT /F1 24 Tf 72 700 Td (Rafeeq Test Page %d) Tj ET" % (i + 1)).encode()
        objs.append(("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] "
                     "/Resources << /Font << /F1 %d 0 R >> >> /Contents %d 0 R >>"
                     % (3 + pages * 2, 4 + i * 2)).encode())
        objs.append(b"<< /Length %d >>\nstream\n" % len(content) + content + b"\nendstream")
    objs.append(b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>")
    out = b"%PDF-1.4\n"
    offsets = []
    for idx, body in enumerate(objs, start=1):
        offsets.append(len(out))
        out += b"%d 0 obj\n" % idx + body + b"\nendobj\n"
    xref = len(out)
    out += b"xref\n0 %d\n" % (len(objs) + 1) + b"0000000000 65535 f \n"
    for off in offsets:
        out += b"%010d 00000 n \n" % off
    out += b"trailer\n<< /Size %d /Root 1 0 R >>\nstartxref\n%d\n%%%%EOF\n" % (len(objs) + 1, xref)
    return out


TEST_PNG = bytes.fromhex(
    "89504e470d0a1a0a0000000d494844520000000100000001080600000"
    "01f15c4890000000d49444154789c63f8cfc0f01f00050001ffabce3689"
    "0000000049454e44ae426082")


def push_test_files(out_dir):
    """بينزّل ملف PDF حقيقي وصورة على جهاز المحاكي عشان الأدوات تفتح حاجة حقيقية."""
    d = os.path.join(out_dir, "journey-fixtures")
    os.makedirs(d, exist_ok=True)
    pdf_path = os.path.join(d, "journey_test.pdf")
    png_path = os.path.join(d, "journey_test.png")
    with open(pdf_path, "wb") as f:
        f.write(_make_test_pdf(2))
    with open(png_path, "wb") as f:
        f.write(TEST_PNG)
    adb("shell mkdir -p /sdcard/Download", timeout=60)
    adb("push %s /sdcard/Download/journey_test.pdf" % pdf_path, timeout=90)
    adb("push %s /sdcard/Download/journey_test.png" % png_path, timeout=90)
    adb("shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE "
        "-d file:///sdcard/Download/journey_test.pdf", timeout=60)
    return pdf_path, png_path


PICKER_ROOTS = ("Show roots", "إظهار الجذور", "الجذور")
PICKER_DOWNLOADS = ("Downloads", "التنزيلات", "تنزيلات")


def pick_file(target_name, tries=8):
    """بيتعامل مع منتقي ملفات أندرويد: يوصل لمجلد التنزيلات ويختار الملف."""
    for _ in range(tries):
        _text, controls = parse(dump_xml())
        for c in controls:
            if target_name in c["label"]:
                tap(c["cx"], c["cy"])
                time.sleep(2.5)
                return True
        for label in PICKER_DOWNLOADS:
            hit = next((c for c in controls if label == c["label"] or label in c["label"]), None)
            if hit:
                tap(hit["cx"], hit["cy"])
                time.sleep(2)
                break
        else:
            for label in PICKER_ROOTS:
                hit = next((c for c in controls if label in c["label"]), None)
                if hit:
                    tap(hit["cx"], hit["cy"])
                    time.sleep(2)
                    break
            else:
                time.sleep(1.5)
    return False


FILE_TOOLS = (
    "دمج عدة ملفات PDF", "تقسيم PDF", "استخراج صفحات معينة", "ضغط PDF",
    "إضافة علامة مائية", "تحويل الصور إلى PDF", "تحويل PDF إلى صور",
    "دمج صور وPDF في ملف واحد", "تحويل صورة السبورة لملف واضح",
    "إزالة الخلفية", "قارئ الباركود", "مولد الباركود",
)


def file_tools(j, package, out_dir):
    """كل أداة من الـ12: تتفتح، تاخد صورة، وتستورد ملف حقيقي."""
    ensure_home()
    launch(package)
    ensure_home()
    if not press("ملفات وPDF"):
        j.bad("فتح أدوات المذاكرة (ملفات)", "مش لاقيين كارت «ملفات وPDF» في الرئيسية")
        return
    time.sleep(2.5)
    j.ok("فتح أدوات الملفات", "اتفتحت", screenshot(out_dir, "20_files_hub"))
    opened = 0
    imported = 0
    for idx, title in enumerate(FILE_TOOLS, start=1):
        if not press(title):
            j.bad("أداة: %s" % title, "مش لاقيين الأداة في القائمة")
            continue
        time.sleep(2.5)
        shot = screenshot(out_dir, "21_tool_%02d" % idx)
        text = screen_text()
        opened += 1
        if "قيد الإنشاء" in text:
            j.bad("أداة: %s" % title, "مكتوب عليها قيد الإنشاء", shot)
        else:
            j.ok("أداة: %s" % title, "اتفتحت شاشة حقيقية", shot)
        pick = find("اختيار", scrolls=2) or find("التقاط", scrolls=2) or find("مسح", scrolls=2)
        if pick is None:
            j.bad("استيراد: %s" % title, "مفيش زرار اختيار/التقاط", shot)
        else:
            tap(pick["cx"], pick["cy"])
            time.sleep(3)
            target = "journey_test.pdf"
            _t, ctrls = parse(dump_xml())
            if not any(target in c["label"] for c in ctrls) and not any(
                    "journey_test.png" in c["label"] for c in ctrls):
                pick_file("journey_test")
            time.sleep(2.5)
            after = screen_text()
            shot2 = screenshot(out_dir, "22_tool_%02d_imported" % idx)
            if "journey_test" in after:
                imported += 1
                j.ok("استيراد: %s" % title, "الملف ظهر جوه الأداة", shot2)
            else:
                j.bad("استيراد: %s" % title, "الملف مش ظاهر بعد الاستيراد", shot2)
        back()
        time.sleep(2)
    j.record("حصيلة الملفات", "نجح" if imported >= 12 else "فشل",
             "اتفتح %d/12 | اتستورد ملف في %d/12" % (opened, imported))

def calculator(j: Journey, package):
    """الآلة الحاسبة: SHIFT، الأقواس، ومعادلة كاملة تتقرأ من الشاشة."""
    ensure_home()
    # «أدوات المذاكرة» في الرئيسية عنوان قسم مش زرار؛ اللي بيفتح المركز هو «افتح الكل» بتاعه.
    if not press_last("افتح الكل"):
        j.bad("فتح أدوات المذاكرة", "مفيش زرار «افتح الكل» لقسم أدوات المذاكرة في الرئيسية")
        return
    time.sleep(2)
    j.ok("فتح أدوات المذاكرة", "اتفتحت", screenshot(j.out, "01_tools"))

    if not press("الآلة الحاسبة"):
        j.bad("فتح الآلة الحاسبة", "مفيش عنصر فيه «الآلة الحاسبة» جوه أدوات المذاكرة",
              screenshot(j.out, "02_tools_no_calc"))
        return
    time.sleep(2.5)
    shot = screenshot(j.out, "03_calculator")
    text = screen_text()
    j.ok("فتح الآلة الحاسبة", "اتفتحت", shot)

    if "SHIFT" not in text:
        j.bad("زرار SHIFT موجود", "مفيش زرار SHIFT في الشاشة", shot)
    else:
        j.ok("زرار SHIFT موجود", "الزرار ظاهر على الشاشة")

    before = screen_text()
    if press("SHIFT"):
        after = screen_text()
        shot = screenshot(j.out, "04_after_shift")
        changed = before != after
        j.ok("ضغط SHIFT", "طبقة التانية اتغيّرت" if changed else "اتضغط، والشاشة زي ما هي",
              shot)
    else:
        j.bad("ضغط SHIFT", "الزرار مش موجود في الشاشة")

    # معادلة بأقواس: (2+3)×4 = 20
    for label in ["(", "2", "+", "3", ")", "×", "4", "="]:
        if not press(label, scrolls=1):
            j.bad("كتابة المعادلة", "مقدرناش نضغط «%s»" % label, screenshot(j.out, "05_equation_stuck"))
            return
    shot = screenshot(j.out, "06_equation_result")
    text = screen_text()
    if "20" in text:
        j.ok("حساب (2+3)×4", "النتيجة 20 ظاهرة على الشاشة", shot)
    else:
        j.bad("حساب (2+3)×4", "النتيجة 20 مش ظاهرة. اللي على الشاشة: %s" % text[:160], shot)



def _clickable_texts():
    """كل النصوص القابلة للضغط على الشاشة دلوقتي (نص، حدود)."""
    xml_text = dump_xml()
    try:
        root = ET.fromstring(xml_text)
    except Exception:
        return []
    out = []
    for node in root.iter("node"):
        text = (node.get("text") or "").strip()
        if not text:
            continue
        clickable = node.get("clickable") == "true" or (node.get("class") or "").endswith("Button")
        if clickable:
            out.append((text, _bounds(node)))
    return out


def raw_text():
    """النص زي ما هو من الجهاز، من غير أي توحيد. ده اللي بنحكم بيه على المحتوى."""
    return screen_text()


def content_verdict(exact):
    """حكم على نص محتوى: حرفي / موجود بس بعد التوحيد (=غلطة إملائية) / مش موجود.

    البحث عن زرار بيستخدم التوحيد عشان ما نفوّتش زرار موجود، لكن الحكم على
    محتوى لازم يكون حرفي، وإلا غلطة زي «صح تماما» بدل «صح تمامًا» بتعدي صامتة.
    """
    raw = raw_text()
    if exact in raw:
        return "exact"
    if _norm(exact) in _norm(raw):
        return "normalised_only"
    return "missing"


def text_anywhere(part):
    """أول نص على الشاشة فيه الجزء المطلوب (بعد التوحيد)، وبيرجّع النص الأصلي."""
    xml_text = dump_xml()
    try:
        root = ET.fromstring(xml_text)
    except Exception:
        return ""
    needle = _norm(part)
    for node in root.iter("node"):
        text = (node.get("text") or "").strip()
        if text and needle in _norm(text):
            return text
    return ""


def wait_for_gate_question(timeout=30):
    """مستني سؤال البوابة يظهر على الشاشة: نص فيه «؟» ومعه اختيارات قابلة للضغط."""
    deadline = time.time() + timeout
    while time.time() < deadline:
        texts = _clickable_texts()
        options = [t for t, _b in texts if len(t) <= 60 and t not in ("اقفز", "انزلق", "إيقاف مؤقت")]
        question = ""
        xml_text = dump_xml()
        try:
            root = ET.fromstring(xml_text)
            for node in root.iter("node"):
                text = (node.get("text") or "").strip()
                if "؟" in text and len(text) > 12:
                    question = text
                    break
        except Exception:
            pass
        if question and len(options) >= 2:
            return question, options
        time.sleep(1.5)
    return "", []


def games(j: Journey, out_dir="walk-output"):
    ensure_home()
    """الألعاب: نفتح، نختار مرحلة، نبدأ من بنك المنهج، ونتأكد من مؤشرات اللعب."""
    back()
    if not press("الألعاب"):
        j.bad("فتح الألعاب", "مفيش عنصر فيه «الألعاب»", screenshot(out_dir, "07_no_games"))
        return
    time.sleep(3)
    j.ok("فتح الألعاب", "اتفتحت", screenshot(out_dir, "08_games_hub"))

    started = press("المرحلة 1", scrolls=3) or press("ابدأ", scrolls=3)
    if not started:
        j.bad("اختيار مرحلة", "مفيش زرار «المرحلة 1» ولا «ابدأ»", screenshot(out_dir, "09_no_stage"))
        return
    time.sleep(3)
    dialog = screen_text()
    shot = screenshot(out_dir, "09a_pregame_dialog")
    grade_ok = "الصف" in dialog or "الشعبة" in dialog
    j.record("شاشة إعداد السباق", "نجح" if grade_ok else "فشل",
             "فيها اختيار الصف/الشعبة: %s" % grade_ok, shot)

    scope_label = text_anywhere("ابدأ اللعب") or "مش مقروء من الزرار"
    if press("ابدأ اللعب فوراً", scrolls=3):
        time.sleep(6)
        hud = screen_text()
        shot = screenshot(out_dir, "09b_game_running")
        has_hud = ("موجة" in hud) or ("البوابات" in hud) or ("🪙" in hud)
        if has_hud:
            j.ok("اللعبة بدأت", "مؤشرات اللعب ظاهرة (موجة/بوابات/عملات)", shot)
        else:
            j.bad("اللعبة بدأت", "مفيش مؤشرات لعب على الشاشة: %s" % hud[:140], shot)
        # هل السؤال نفسه ظهر؟ ده اللي صاحب التطبيق قال إنه «مش شغال خالص».
        question, options = wait_for_gate_question()
        q_shot = screenshot(out_dir, "09e_gate_question")
        if question:
            j.ok("سؤال البوابة ظهر",
                 "السؤال: %s | الاختيارات: %s | الصف والمادة من الزرار: %s" % (
                     question[:110], " / ".join(options[:4]), scope_label), q_shot)
        else:
            j.bad("سؤال البوابة ظهر",
                  "مفيش سؤال ظهر على الشاشة في 30 ثانية | الصف والمادة من الزرار: %s" % scope_label, q_shot)

        jumped = press("اقفز", scrolls=0)
        time.sleep(1)
        slid = press("انزلق", scrolls=0)
        time.sleep(4)
        later = screen_text()
        shot2 = screenshot(out_dir, "09c_game_later")
        j.record("اللعبة بتتحرك", "نجح" if later != hud else "فشل",
                 "الشاشة اتغيّرت بعد 5 ثواني: %s" % (later != hud), shot2)
        j.record("أزرار القفز والانزلاق", "نجح" if (jumped and slid) else "فشل",
                 "قفز: %s | انزلاق: %s" % (jumped, slid), shot2)
        if press("إيقاف مؤقت", scrolls=0):
            time.sleep(1.5)
            j.ok("الإيقاف المؤقت", "اشتغل", screenshot(out_dir, "09d_paused"))
    else:
        j.bad("بدء السباق", "زرار «ابدأ اللعب فوراً» مش موجود في شاشة الإعداد",
              screenshot(out_dir, "09d_no_start"))


def chess(j: Journey, package, out_dir="walk-output"):
    """الشطرنج جوه ألعاب الذكاء: نفتح اللوحة، نشوف البوتات، ونلعب نقلة ونصوّر."""
    ensure_home()
    if not press("ألعاب الذكاء"):
        j.bad("فتح ألعاب الذكاء", "مفيش كارت «ألعاب الذكاء» في الرئيسية")
        return
    time.sleep(3)
    j.ok("فتح ألعاب الذكاء", "اتفتحت", screenshot(out_dir, "40_brain_games"))
    if not press("شطرنج"):
        j.bad("فتح الشطرنج", "مفيش «شطرنج» جوه ألعاب الذكاء")
        return
    time.sleep(4)
    shot = screenshot(out_dir, "41_chess_board")
    text = screen_text()
    has_board = ("VS" in text) or ("ELO" in text) or ("دور" in text) or ("البوت" in text)
    j.record("لوحة الشطرنج", "نجح" if has_board else "فشل",
             "اللوحة ظاهرة" if has_board else "الشاشة مش لوحة شطرنج: %s" % text[:120], shot)
    # نفتح قائمة البوتات عشان الصورة توري المستويات
    if press("تغيير", scrolls=2) or press("البوت", scrolls=2):
        time.sleep(2)
        j.ok("قائمة المستويات", "اتفتحت", screenshot(out_dir, "42_chess_levels"))
        back()
        time.sleep(2)
    else:
        j.bad("قائمة المستويات", "مفيش زرار يفتح اختيار البوت")


def cohorts(j: Journey, package, out_dir="walk-output"):
    """الدفعات: كارت الرئيسية وزر التاب لازم يوصلوا لنفس النظام الجديد (دفعاتي).

    المدخلين بيحملوا نفس الكلمة، فبنميّزهم بالموضع: التاب آخر الشجرة، والكارت
    أول واحد. وبنحكم على الشاشة اللي وصلنا لها، مش على الكود.
    """
    markers = ("دفعاتي", "اعمل دفعة", "ادخل بكود")
    reached = {}

    ensure_home()
    if not press_last("دفعات"):
        j.bad("الدفعات من زر التاب", "مفيش «دفعات» في شريط التابات")
    else:
        time.sleep(4)
        text = screen_text()
        shot = screenshot(out_dir, "30_cohorts_bottom_tab")
        hit = any(m in text for m in markers)
        reached["tab"] = hit
        j.record("الدفعات من زر التاب", "نجح" if hit else "فشل",
                 "وصلنا لنظام دفعاتي" if hit else "الشاشة مش نظام دفعاتي: %s" % text[:120], shot)

    launch(package)
    ensure_home()
    if not press_outside_bottom_bar("دفعات"):
        j.bad("الدفعات من كارت الرئيسية", "مفيش كارت «دفعات» في الرئيسية")
    else:
        time.sleep(4)
        text = screen_text()
        shot = screenshot(out_dir, "31_cohorts_home_card")
        hit = any(m in text for m in markers)
        reached["card"] = hit
        j.record("الدفعات من كارت الرئيسية", "نجح" if hit else "فشل",
                 "وصلنا لنظام دفعاتي" if hit else "الشاشة مش نظام دفعاتي: %s" % text[:120], shot)

    both = reached.get("tab") and reached.get("card")
    j.record("الدفعات: مدخلين لنظام واحد", "نجح" if both else "فشل",
             "تاب: %s | كارت: %s" % (reached.get("tab"), reached.get("card")))


def pronunciation(j: Journey):
    """الإنجليزية بتتفتح من كارت «دورات»؛ مفيش كارت اسمها «الإنجليزية» في الرئيسية."""
    ensure_home()
    if not press("دورات"):
        j.bad("فتح قسم الإنجليزية", "مفيش كارت «دورات» في الرئيسية", screenshot(j.out, "10_no_english"))
        return
    time.sleep(2.5)
    if not press("الإنجليزي"):
        j.bad("فتح قسم الإنجليزية", "مفيش «الإنجليزي» جوه دورات", screenshot(j.out, "10_no_english"))
        return
    time.sleep(2.5)
    if press("النطق"):
        time.sleep(2)
        j.ok("فتح شاشة النطق", "اتفتحت", screenshot(j.out, "11_pronunciation"))
    else:
        j.bad("فتح شاشة النطق", "مفيش عنصر فيه «النطق»", screenshot(j.out, "11_no_pronunciation"))



def tap_top_address_bar():
    """بيدوس على خانة العنوان في المتصفح الداخلي (أعلى الشاشة)."""
    w, h = screen_size()
    xml_text = dump_xml()
    try:
        root = ET.fromstring(xml_text)
    except Exception:
        return False
    for node in root.iter("node"):
        b = _bounds(node)
        if not b:
            continue
        if b[3] < int(h * 0.28) and node.get("class", "").endswith("EditText"):
            tap((b[0] + b[2]) // 2, (b[1] + b[3]) // 2)
            return True
    tap(w // 2, int(h * 0.12))
    return True


def downloader(j, package, out_dir):
    ensure_home()
    """مركز التحميل: المربع اتشال، والمتصفح الداخلي بيفتح رابط حقيقي."""
    launch(package)
    ensure_home()
    if not press("تحميل الفيديوهات"):
        j.bad("فتح مركز التحميل", "مش لاقيين «تحميل الفيديوهات»")
        return
    time.sleep(3)
    text = screen_text()
    shot = screenshot(out_dir, "30_download_center")
    j.ok("فتح مركز التحميل", "اتفتح", shot)
    if "استخراج الجودات" in text or "ألصق رابط" in text:
        j.bad("شاشة رسالة بس من غير مربع التحميل", "المربع لسه ظاهر على الشاشة", shot)
    elif "تحميل" not in text:
        j.bad("شاشة رسالة بس من غير مربع التحميل", "الشاشة مفيهاش كلمة تحميل: %s" % text[:140], shot)
    else:
        j.ok("شاشة رسالة بس من غير مربع التحميل", "شاشة التحميل الوحيدة مفتوحة، ومفيش مربع لصق", shot)

    if not press("المتصفح الداخلي"):
        j.bad("فتح المتصفح الداخلي", "مش لاقيين زرار المتصفح", shot)
        return
    time.sleep(5)
    tap_top_address_bar()
    time.sleep(1.5)
    adb("shell input text 'example.com'", timeout=60)
    adb("shell input keyevent KEYCODE_ENTER", timeout=60)
    time.sleep(9)
    shot = screenshot(out_dir, "31_browser_page")
    page = screen_text()
    if "Example Domain" in page or "example" in page.lower():
        j.ok("رابط حقيقي في المتصفح", "الصفحة فتحت وظهر عنوانها", shot)
    else:
        j.bad("رابط حقيقي في المتصفح", "الصفحة مش ظاهرة. اللي على الشاشة: %s" % page[:140], shot)

    # 3) تحميل ملف حقيقي من المتصفح ولازم يتحفظ في مجلد «رسالة» (MediaStore row)
    pdf_url = "https://www.w3.org/WAI/ER/tests/xhtml/testfiles/resources/pdf/dummy.pdf"
    tap_top_address_bar()
    time.sleep(1.5)
    adb("shell input text '%s'" % pdf_url, timeout=60)
    adb("shell input keyevent KEYCODE_ENTER", timeout=60)
    time.sleep(16)
    shot = screenshot(out_dir, "32_pdf_download")
    _rc, rows = sh("adb shell content query --uri content://media/external/downloads "
                   "--projection _display_name:relative_path", timeout=90)
    rafid_rows = [ln for ln in rows.splitlines() if "رسالة" in ln]
    if rafid_rows:
        j.ok("ملف حقيقي اتحفظ في مجلد رسالة",
             "صفوف MediaStore: %s" % " || ".join(r.strip()[:120] for r in rafid_rows[:3]), shot)
    else:
        j.bad("ملف حقيقي اتحفظ في مجلد رسالة",
              "مفيش أي صف في MediaStore فيه «رسالة». آخر صفوف: %s" % rows.strip()[-200:], shot)


COURSE_UNIT = "الذكاء الاصطناعي في حياتك"
COURSE_LESSON = "الذكاء الاصطناعي إيه هو وإيه اللي مش هو"
TYPO_OPTION = "صح تمامًا ومفيش خلاف"


def courses(j, package, out_dir):
    ensure_home()
    """دورات: قائمة الكورسات، كورس بيفتح من جواها، وسؤال بيتقرأ نصه من الشاشة."""
    launch(package)
    ensure_home()
    if not press("دورات"):
        j.bad("فتح دورات", "مش لاقيين كارت «دورات»")
        return
    time.sleep(2.5)
    shot = screenshot(out_dir, "40_courses_hub")
    text = screen_text()
    has_en = "الإنجليزي" in text
    has_pc = "الكمبيوتر" in text
    j.record("قائمة دورات", "نجح" if (has_en and has_pc) else "فشل",
             "الإنجليزي ظاهر: %s | الكمبيوتر ظاهر: %s" % (has_en, has_pc), shot)

    if not press("الإنجليزي"):
        j.bad("فتح كورس الإنجليزي من دورات", "مش لاقيين كارت الإنجليزي", shot)
    else:
        time.sleep(3)
        inside = screen_text()
        shot = screenshot(out_dir, "41_english_from_courses")
        j.record("فتح كورس الإنجليزي من دورات", "نجح" if len(inside) > 40 else "فشل",
                 "الشاشة اتفتحت وفيها %d حرف نص" % len(inside), shot)
        back()
        time.sleep(2)

    if not press("الكمبيوتر"):
        j.bad("فتح كورس الكمبيوتر من دورات", "مش لاقيين كارت الكمبيوتر", screenshot(out_dir, "42_no_computer"))
        return
    time.sleep(3)
    j.ok("فتح كورس الكمبيوتر من دورات", "اتفتح", screenshot(out_dir, "42_computer_course"))

    if not press(COURSE_UNIT, scrolls=8):
        j.bad("فتح وحدة الذكاء الاصطناعي", "مش لاقيين «%s»" % COURSE_UNIT, screenshot(out_dir, "43_no_unit"))
        return
    time.sleep(2.5)
    if not press(COURSE_LESSON, scrolls=6):
        j.bad("فتح درس الذكاء الاصطناعي", "مش لاقيين الدرس", screenshot(out_dir, "44_no_lesson"))
        return
    time.sleep(2.5)
    j.ok("فتح الدرس", "الدرس اتفتح", screenshot(out_dir, "44_lesson_open"))

    if not press("اختبر نفسك", scrolls=8):
        j.bad("الوصول لاختبر نفسك", "مفيش زرار «اختبر نفسك»", screenshot(out_dir, "45_no_quiz"))
        return
    time.sleep(2)
    press("إجابة", scrolls=2)
    time.sleep(1)
    press("تأكيد", scrolls=2)
    time.sleep(1)
    for _ in range(6):
        if TYPO_OPTION in screen_text():
            break
        if not press("التالي", scrolls=2) and not press("السؤال التالي", scrolls=2):
            swipe_up()
        time.sleep(1.5)
    shot = screenshot(out_dir, "46_quiz_options")
    text = screen_text()
    verdict = content_verdict(TYPO_OPTION)
    if verdict == "exact":
        j.ok("نص السؤال اللي فيه الغلطة", "الاختيار مكتوب حرفيًا «%s» على الجهاز" % TYPO_OPTION, shot)
    elif verdict == "normalised_only":
        j.bad("نص السؤال اللي فيه الغلطة",
              "النص موجود بس مش حرفيًا — التشكيل أو شكل الألف اتغيّر في «%s». ده بالظبط نوع الغلطة اللي بنصلحها" % TYPO_OPTION,
              shot)
    elif "صخ" in text:
        j.bad("نص السؤال اللي فيه الغلطة", "الجهاز بيعرض «صخ» — الشجرة اللي بنقراها مش اللي بتتبني", shot)
    else:
        j.bad("نص السؤال اللي فيه الغلطة", "مقدرناش نوصل لخيارات السؤال ده. اللي على الشاشة: %s" % text[:160], shot)

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--package", required=True)
    ap.add_argument("--out", default="walk-output")
    ap.add_argument("--only", default="all",
                    help="all | calculator | games | chess | pronunciation | cohorts | files | downloader | courses")
    args = ap.parse_args()
    os.makedirs(args.out, exist_ok=True)
    j = Journey(args.out)

    try:
        if not enter_guest(args.package):
            j.bad("الدخول للتطبيق", "مقدرناش ندخل وضع الضيف")
            return 1
        j.ok("الدخول للتطبيق", "وضع الضيف", screenshot(args.out, "00_home"))

        try:
            push_test_files(args.out)
        except Exception as exc:  # noqa: BLE001
            # مهم: لو نقل الملفات وقع، الرحلة تكمل والتقرير يتكتب بالسبب.
            j.bad("تجهيز ملفات الاختبار", "%s: %s" % (type(exc).__name__, exc))

        steps = {
            "calculator": lambda: calculator(j, args.package),
            "games": lambda: games(j, args.out),
            "pronunciation": lambda: pronunciation(j),
            "cohorts": lambda: cohorts(j, args.package, args.out),
            "chess": lambda: chess(j, args.package, args.out),
            "files": lambda: file_tools(j, args.package, args.out),
            "downloader": lambda: downloader(j, args.package, args.out),
            "courses": lambda: courses(j, args.package, args.out),
        }
        chosen = list(steps.values()) if args.only == "all" else [steps[args.only]]
        for step in chosen:
            try:
                step()
            except Exception as exc:  # noqa: BLE001
                j.bad("خطوة اتكسرت", "%s: %s" % (type(exc).__name__, exc))
    except Exception as exc:  # noqa: BLE001
        import traceback
        j.bad("الرحلة اتكسرت قبل ما تخلص", "%s: %s" % (type(exc).__name__, exc))
        print(traceback.format_exc())
    finally:
        # التقرير بيتكتب مهما حصل. تقرير فاضي أهون من مفيش تقرير خالص.
        path = j.write()
        print("wrote", path)
    return 0


if __name__ == "__main__":
    sys.exit(main())
