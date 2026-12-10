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


def parse(xml_text):
    """(نص الشاشة كامل، العناصر القابلة للضغط، عنوان الشاشة)"""
    if not xml_text:
        return "", [], ""
    try:
        root = ET.fromstring(xml_text)
    except Exception:
        return "", [], ""
    controls = []
    texts = []
    title_candidates = []
    for n in root.iter("node"):
        t = (n.get("text") or "").strip()
        d = (n.get("content-desc") or "").strip()
        bounds = n.get("bounds") or ""
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", bounds)
        if t:
            texts.append(t)
            if m and len(t) <= 45:
                title_candidates.append((int(m.group(2)), t))
        if n.get("clickable") != "true" or not m:
            continue
        label = t or d
        if not label:
            continue
        x1, y1, x2, y2 = map(int, m.groups())
        controls.append({
            "label": label,
            "cx": (x1 + x2) // 2,
            "cy": (y1 + y2) // 2,
        })
    title = ""
    for y, t in sorted(title_candidates):
        if y < 700 and not t.isdigit():
            title = t
            break
    return "|".join(sorted(set(texts)))[:4000], controls, title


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


def launch(package):
    adb("shell monkey -p %s -c android.intent.category.LAUNCHER 1" % package, timeout=180)
    time.sleep(9)


def ensure_guest(package):
    """بيدخل وضع الضيف اللي في نسخة الديبج بس. بيرجع True لو دخل."""
    launch(package)
    for _ in range(4):
        _sig, controls, _title = parse(dump_xml())
        for c in controls:
            if "تخطي" in c["label"]:
                tap(c["cx"], c["cy"])
                time.sleep(5)
                return True
        time.sleep(3)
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
