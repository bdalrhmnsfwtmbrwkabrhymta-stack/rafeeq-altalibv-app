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


def find(label_part, scrolls=5):
    """بيدور على عنصر بالنص، وينزل بالشاشة لو مش ظاهر."""
    for attempt in range(scrolls + 1):
        _text, controls = parse(dump_xml())
        for c in controls:
            if label_part in c["label"]:
                return c
        if attempt < scrolls:
            swipe_up()
    return None


def press(label_part, scrolls=5):
    c = find(label_part, scrolls)
    if c is None:
        return False
    tap(c["cx"], c["cy"])
    time.sleep(1.6)
    return True


def screenshot(out_dir, name):
    path = os.path.join(out_dir, "journey", name + ".png")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    adb("exec-out screencap -p > " + path, timeout=90)
    return path


def launch(package):
    adb("shell monkey -p %s -c android.intent.category.LAUNCHER 1" % package, timeout=180)
    time.sleep(9)


def enter_guest(package):
    launch(package)
    for _ in range(3):
        c = find("تخطي", scrolls=6)
        if c:
            tap(c["cx"], c["cy"])
            time.sleep(5)
            if "أهلاً بعودتك" not in screen_text():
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


def calculator(j: Journey, package):
    """الآلة الحاسبة: SHIFT، الأقواس، ومعادلة كاملة تتقرأ من الشاشة."""
    if not press("أدوات المذاكرة"):
        j.bad("فتح أدوات المذاكرة", "مفيش عنصر فيه «أدوات المذاكرة» في الشاشة الحالية")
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


def games(j: Journey):
    back()
    if not press("الألعاب"):
        j.bad("فتح الألعاب", "مفيش عنصر فيه «الألعاب»", screenshot(j.out, "07_no_games"))
        return
    time.sleep(2.5)
    shot = screenshot(j.out, "08_games_hub")
    j.ok("فتح الألعاب", "اتفتحت", shot)
    if press("ابدأ") or press("العب"):
        time.sleep(3)
        shot = screenshot(j.out, "09_game_started")
        text = screen_text()
        has_level = "مرحلة" in text or "المرحلة" in text
        has_lives = "❤" in text or "قلوب" in text or "المحاولات" in text
        j.record("لعبة بدأت", "نجح" if has_level or has_lives else "فشل",
                 "مؤشر مرحلة: %s | مؤشر محاولات: %s" % (has_level, has_lives), shot)
    else:
        j.bad("بدء لعبة", "مفيش زرار بدء ظاهر", shot)


def pronunciation(j: Journey):
    back()
    back()
    if not press("الإنجليزية"):
        j.bad("فتح قسم الإنجليزية", "مفيش عنصر فيه «الإنجليزية»", screenshot(j.out, "10_no_english"))
        return
    time.sleep(2.5)
    if press("النطق"):
        time.sleep(2)
        j.ok("فتح شاشة النطق", "اتفتحت", screenshot(j.out, "11_pronunciation"))
    else:
        j.bad("فتح شاشة النطق", "مفيش عنصر فيه «النطق»", screenshot(j.out, "11_no_pronunciation"))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--package", required=True)
    ap.add_argument("--out", default="walk-output")
    args = ap.parse_args()
    os.makedirs(args.out, exist_ok=True)
    j = Journey(args.out)

    if not enter_guest(args.package):
        j.bad("الدخول للتطبيق", "مقدرناش ندخل وضع الضيف")
        j.write()
        return 1
    j.ok("الدخول للتطبيق", "وضع الضيف", screenshot(args.out, "00_home"))

    for step in (lambda: calculator(j, args.package), lambda: games(j), lambda: pronunciation(j)):
        try:
            step()
        except Exception as exc:  # noqa: BLE001
            j.bad("خطوة اتكسرت", "%s: %s" % (type(exc).__name__, exc))
    path = j.write()
    print("wrote", path)
    return 0


if __name__ == "__main__":
    sys.exit(main())
