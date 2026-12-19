#!/usr/bin/env python3
"""يمشي على التطبيق جوه محاكي أندرويد ويدوس على كل زرار، ويكتب تقرير يتقري في مرة.

ليه: صاحب التطبيق عايز كل زرار يتجرب قبل ما النسخة توصله. السكربت بيدخل وضع
الضيف اللي موجود في نسخة الديبج بس (BuildConfig.DEBUG) فمابيلمسش حساب حقيقي
ولا بيانات Firestore، وبعدين بيلف على الشاشات ويصوّر ويسجل المشاكل بس.

الاستخدام:
    python3 tools/ui_walk.py --package com.aistudio.rafiqaltalib.app.tlzqbp --out walk-output
"""
import argparse
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

# أزرار بتوّدي لحساب جوجل الحقيقي، مش شاشة في التطبيق: مانلمسهاش
SKIP_LABELS = ("google", "جوجل", "sign in with", "تسجيل الدخول بحساب")


def sh(cmd, timeout=120):
    p = subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=timeout)
    return p.returncode, (p.stdout or "") + (p.stderr or "")


def adb(*args, timeout=120):
    return sh("adb " + " ".join(args), timeout=timeout)


def dump_xml():
    for _ in range(3):
        adb("shell uiautomator dump /sdcard/ui.xml", timeout=90)
        _code, xml_text = sh("adb shell cat /sdcard/ui.xml", timeout=60)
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
    """(نص الشاشة، العناصر اللي تتضغط، عنوان الشاشة)

    كومبوز بتحط النص على عنصر جوه الزرار والضغط على الأب، فبنمشي الشجرة وبناخد
    أقرب أب قابل للضغط لأي نص، وإلا الزرار بيضيع من القايمة.
    """
    if not xml_text:
        return "", [], ""
    try:
        root = ET.fromstring(xml_text)
    except Exception:
        return "", [], ""
    controls = []
    texts = []
    title_candidates = []

    def walk(node, clickable_ancestor):
        b = _bounds(node)
        if node.get("clickable") == "true" and b:
            clickable_ancestor = b
        t = (node.get("text") or "").strip()
        d = (node.get("content-desc") or "").strip()
        if t:
            texts.append(t)
            if b and len(t) <= 45:
                title_candidates.append((b[1], t))
        label = t or d
        if label and clickable_ancestor:
            x1, y1, x2, y2 = clickable_ancestor
            controls.append({
                "label": label,
                "cx": (x1 + x2) // 2,
                "cy": (y1 + y2) // 2,
            })
        for child in list(node):
            walk(child, clickable_ancestor)

    walk(root, None)
    title = ""
    for y, t in sorted(title_candidates):
        if y < 420 and len(t) >= 3 and not t.isdigit():
            title = t
            break
    if not title:
        for y, t in sorted(title_candidates):
            if len(t) >= 3 and not t.isdigit():
                title = t
                break
    return "|".join(sorted(set(texts)))[:4000], controls, title


ALLOW_LABELS = ("أثناء استخدام التطبيق", "While using the app", "السماح", "Allow", "موافق", "OK")


def dismiss_system_dialog():
    """بيقفل حوارات النظام (إذن الموقع/الإشعارات) اللي بتقف في نص المشي."""
    xml_text = dump_xml()
    if not xml_text:
        return False
    try:
        root = ET.fromstring(xml_text)
    except Exception:
        return False
    package = root.get("package") or ""
    if package and "permissioncontroller" not in package and package != "android":
        return False
    for node in root.iter("node"):
        t = (node.get("text") or "").strip()
        if t in ALLOW_LABELS:
            b = _bounds(node)
            if b:
                tap((b[0] + b[2]) // 2, (b[1] + b[3]) // 2)
                time.sleep(1.5)
                return True
    return False


def screenshot(path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    adb("exec-out screencap -p > " + path, timeout=90)


def resumed_package():
    _c, out = adb("shell dumpsys activity activities | grep -m1 mResumedActivity", timeout=90)
    return out


def fatal_count():
    _c, out = adb("shell logcat -d -t 400 | grep -c 'FATAL EXCEPTION'", timeout=90)
    try:
        return int(out.strip().split()[-1])
    except Exception:
        return 0


def tap(x, y):
    adb("shell input tap %d %d" % (x, y), timeout=60)


def back():
    adb("shell input keyevent KEYCODE_BACK", timeout=60)


def screen_size():
    _c, out = adb("shell wm size", timeout=60)
    m = re.search(r"(\d+)x(\d+)", out)
    if m:
        return int(m.group(1)), int(m.group(2))
    return 1080, 1920


def swipe_up():
    w, h = screen_size()
    adb("shell input swipe %d %d %d %d 300" % (w // 2, int(h * 0.72), w // 2, int(h * 0.28)), timeout=60)
    time.sleep(1.2)


def launch(package):
    adb("shell monkey -p %s -c android.intent.category.LAUNCHER 1" % package, timeout=180)
    time.sleep(9)


def find_control(substrings, scrolls=6):
    """بيدور على زرار بالنص، وبينزل بالشاشة لحد ما يلاقيه (الزرار ساعات تحت الشاشة)."""
    for attempt in range(scrolls + 1):
        _sig, controls, _title = parse(dump_xml())
        for c in controls:
            if any(sub in c["label"] for sub in substrings):
                return c
        if attempt < scrolls:
            swipe_up()
    return None


def ensure_guest(package):
    """بيدخل وضع الضيف اللي في نسخة الديبج بس. بيرجع True لو دخل."""
    launch(package)
    for _ in range(3):
        control = find_control(["تخطي", "تخطى"])
        if control is not None:
            tap(control["cx"], control["cy"])
            time.sleep(5)
            _sig, controls, title = parse(dump_xml())
            if title and "أهلاً بعودتك" not in title:
                return True
        launch(package)
    return False


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--package", required=True)
    ap.add_argument("--out", default="walk-output")
    ap.add_argument("--max-screens", type=int, default=30)
    ap.add_argument("--max-presses-per-screen", type=int, default=25)
    ap.add_argument("--budget-seconds", type=int, default=1500)
    args = ap.parse_args()

    os.makedirs(args.out, exist_ok=True)
    started = time.time()

    def out_of_time():
        return time.time() - started > args.budget_seconds

    screens = []       # [(title, pressed, problems, shot)]
    problems = []      # [(screen, control, what)]
    reached_guest = ensure_guest(args.package)
    baseline_fatals = fatal_count()
    visited = set()

    for screen_index in range(args.max_screens):
        if out_of_time():
            break
        sig, controls, title = parse(dump_xml())
        if not sig or sig in visited:
            break
        visited.add(sig)
        title = title or ("شاشة %d" % screen_index)
        shot = os.path.join(args.out, "screens", "screen_%02d.png" % screen_index)
        screenshot(shot)

        # نلم كل الزراير اللي في الشاشة، وبعدين ننزل ونلم اللي تحت
        for _ in range(2):
            swipe_up()
            _s2, more_controls, _t2 = parse(dump_xml())
            for c in more_controls:
                if c["label"] not in {x["label"] for x in controls}:
                    controls.append(c)

        pressed = 0
        seen = set()
        for press_index, control in enumerate(controls[: args.max_presses_per_screen]):
            if out_of_time():
                break
            label = control["label"]
            if label in seen:
                continue
            seen.add(label)
            if any(skip in label.lower() for skip in SKIP_LABELS):
                continue
            tap(control["cx"], control["cy"])
            time.sleep(2.2)
            pressed += 1
            after_sig, _after_controls, _after_title = parse(dump_xml())
            after_shot = os.path.join(
                args.out, "screens", "press_%02d_%02d.png" % (screen_index, press_index))
            if fatal_count() > baseline_fatals:
                screenshot(after_shot)
                problems.append((title, label, "كسر التطبيق (FATAL EXCEPTION)"))
                baseline_fatals = fatal_count()
                ensure_guest(args.package)
                break
            if args.package not in resumed_package():
                if dismiss_system_dialog():
                    problems.append((title, label, "فتح حوار إذن من النظام، وافقنا عليه وكملنا"))
                    continue
                screenshot(after_shot)
                problems.append((title, label, "خرج من التطبيق"))
                ensure_guest(args.package)
                break
            if after_sig == sig:
                problems.append((title, label, "ماعملش حاجة ظاهرة"))
            else:
                screenshot(after_shot)
                for _ in range(3):
                    back()
                    time.sleep(1.4)
                    if parse(dump_xml())[0] == sig:
                        break
                else:
                    problems.append((title, label, "فتح شاشة ومقدرناش نرجع منها"))
                    ensure_guest(args.package)
                    break
        screens.append((title, pressed, shot))

        moved = False
        for control in controls[: args.max_presses_per_screen]:
            if out_of_time():
                break
            tap(control["cx"], control["cy"])
            time.sleep(2.2)
            new_sig = parse(dump_xml())[0]
            if new_sig and new_sig != sig:
                moved = True
                break
            back()
            time.sleep(1.0)
        if not moved:
            break

    total_pressed = sum(s[1] for s in screens)
    with open(os.path.join(args.out, "report.md"), "w", encoding="utf-8") as f:
        f.write("# مشي على التطبيق — تقرير\n\n")
        f.write("- وضع الدخول: %s\n" % ("وضع الضيف (ديبج)" if reached_guest else "مقدرناش ندخل وضع الضيف — التقرير من الشاشة اللي وقفنا عندها"))
        f.write("- شاشات اتزارت: %d\n" % len(screens))
        f.write("- ضغطات: %d\n" % total_pressed)
        f.write("- مشاكل: %d\n\n" % len(problems))
        f.write("## الشاشات\n\n| الشاشة | ضغطات | صورة |\n|---|---|---|\n")
        for title, pressed, shot in screens:
            f.write("| %s | %d | %s |\n" % (title.replace("|", "/"), pressed, os.path.basename(shot)))
        f.write("\n## المشاكل\n\n")
        if problems:
            f.write("| الشاشة | الزرار | اللي حصل |\n|---|---|---|\n")
            for screen, control, what in problems:
                f.write("| %s | %s | %s |\n" % (
                    screen.replace("|", "/"), control.replace("|", "/"), what.replace("|", "/")))
        else:
            f.write("مفيش مشاكل مسجلة.\n")
    print("wrote report:", len(screens), "screens,", total_pressed, "presses,", len(problems), "problems")
    return 0


if __name__ == "__main__":
    sys.exit(main())
