#!/usr/bin/env python3
"""يمشي على التطبيق جوه المحاكي ويدوس على كل زرار يقدر عليه، ويصوّر كل شاشة.

ليه: صاحب التطبيق عايز كل زرار يتجرب قبل ما النسخة توصله. السكربت ده بيعمل
ده على GitHub Actions (محاكي أندرويد حقيقي) وبيكتب تقرير سطر لكل ضغطة:
الشاشة، الزرار، واللي حصل بعد الضغط.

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

def sh(cmd, timeout=90):
    p = subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=timeout)
    return p.returncode, (p.stdout or "") + (p.stderr or "")

def adb(*args, timeout=90):
    return sh("adb " + " ".join(args), timeout=timeout)

def dump_xml():
    for _ in range(3):
        code, _out = adb("shell uiautomator dump /sdcard/ui.xml")
        if "dumped" in _out or code == 0:
            code2, xml_text = sh("adb shell cat /sdcard/ui.xml")
            if xml_text.strip().startswith("<?xml"):
                return xml_text
        time.sleep(1)
    return ""

def nodes(xml_text):
    """كل العناصر القابلة للضغط اللي ليها اسم مقروء."""
    out = []
    if not xml_text:
        return out
    try:
        root = ET.fromstring(xml_text)
    except Exception:
        return out
    for n in root.iter("node"):
        if n.get("clickable") != "true":
            continue
        label = (n.get("text") or "").strip() or (n.get("content-desc") or "").strip()
        bounds = n.get("bounds") or ""
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", bounds)
        if not label or not m:
            continue
        x1, y1, x2, y2 = map(int, m.groups())
        out.append({
            "label": label,
            "cx": (x1 + x2) // 2,
            "cy": (y1 + y2) // 2,
            "bounds": bounds,
        })
    return out

def screen_signature(xml_text):
    """بصمة الشاشة: نصوص العناصر، عشان نعرف الشاشة اتغيرت ولا لأ."""
    if not xml_text:
        return ""
    try:
        root = ET.fromstring(xml_text)
    except Exception:
        return ""
    texts = []
    for n in root.iter("node"):
        t = (n.get("text") or "").strip()
        if t:
            texts.append(t)
    return "|".join(sorted(set(texts)))[:4000]

def screenshot(path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    adb("exec-out screencap -p > " + path, timeout=60)

def resumed_activity():
    _code, out = adb("shell dumpsys activity activities | grep -m1 mResumedActivity")
    return out.strip()

def crashed():
    _code, out = adb("logcat -d -t 200 | grep -c 'FATAL EXCEPTION'")
    try:
        return int(out.strip().split()[-1]) > 0
    except Exception:
        return False

def press(cx, cy):
    adb("shell input tap %d %d" % (cx, cy), timeout=60)

def back():
    adb("shell input keyevent KEYCODE_BACK", timeout=60)

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--package", required=True)
    ap.add_argument("--out", default="walk-output")
    ap.add_argument("--max-screens", type=int, default=25)
    ap.add_argument("--max-presses-per-screen", type=int, default=30)
    ap.add_argument("--budget-seconds", type=int, default=1500)
    args = ap.parse_args()

    os.makedirs(args.out, exist_ok=True)
    started = time.time()
    def out_of_time():
        return time.time() - started > args.budget_seconds
    report_path = os.path.join(args.out, "report.md")
    rows = []
    visited = set()

    _c, out = adb("shell pm list packages | grep %s" % args.package)
    if args.package not in out:
        open(report_path, "w", encoding="utf-8").write(
            "# UI walk\n\nالتطبيق مش متثبت على المحاكي: %s\n" % args.package)
        return 1

    adb("shell pm grant %s android.permission.RECORD_AUDIO" % args.package)
    adb("shell am force-stop %s" % args.package)
    adb("shell monkey -p %s -c android.intent.category.LAUNCHER 1" % args.package, timeout=120)
    time.sleep(10)

    for screen_index in range(args.max_screens):
        if out_of_time():
            rows.append((screen_index, "-", "خلص وقت المشي المسموح، وقفنا هنا", "-"))
            break
        xml_text = dump_xml()
        sig = screen_signature(xml_text)
        if not sig:
            rows.append((screen_index, "-", "شاشة فاضية أو مش متقرية", "-"))
            break
        if sig in visited:
            rows.append((screen_index, "-", "شاشة اتزارت قبل كده، وقفنا", "-"))
            break
        visited.add(sig)

        shot = os.path.join(args.out, "screens", "screen_%02d.png" % screen_index)
        screenshot(shot)
        title = " ".join(sorted(set(re.findall(r"[\u0600-\u06FFA-Za-z]{3,}", sig)))[:6])

        controls = nodes(xml_text)
        if not controls:
            rows.append((screen_index, title, "مفيش زرار قابل للضغط في الشاشة", shot))
        seen_labels = set()
        for press_index, control in enumerate(controls[: args.max_presses_per_screen]):
            if out_of_time():
                rows.append((screen_index, title, "خلص وقت المشي المسموح وسط الشاشة", "-"))
                break
            if control["label"] in seen_labels:
                continue
            seen_labels.add(control["label"])
            before = sig
            press(control["cx"], control["cy"])
            time.sleep(2.5)
            after_xml = dump_xml()
            after = screen_signature(after_xml)
            after_shot = os.path.join(
                args.out, "screens", "press_%02d_%02d.png" % (screen_index, press_index))
            screenshot(after_shot)
            if crashed():
                rows.append((screen_index, title, "الضغط على «%s» كسر التطبيق (FATAL EXCEPTION)" % control["label"], after_shot))
                adb("shell am force-stop %s" % args.package)
                adb("shell monkey -p %s -c android.intent.category.LAUNCHER 1" % args.package, timeout=120)
                time.sleep(8)
                break
            if args.package not in resumed_activity():
                rows.append((screen_index, title, "الضغط على «%s» خرج من التطبيق" % control["label"], after_shot))
                adb("shell monkey -p %s -c android.intent.category.LAUNCHER 1" % args.package, timeout=120)
                time.sleep(8)
                break
            if after != before:
                rows.append((screen_index, title, "«%s» فتح شاشة تانية" % control["label"], after_shot))
                # نرجع للشاشة اللي كنا فيها
                for _ in range(3):
                    back()
                    time.sleep(1.5)
                    if screen_signature(dump_xml()) == before:
                        break
                else:
                    rows.append((screen_index, title, "مقدرناش نرجع من «%s»" % control["label"], "-"))
                    break
            else:
                rows.append((screen_index, title, "«%s» ماعملش حاجة ظاهرة" % control["label"], after_shot))

        # نروح للشاشة اللي بعدها: نضغط أول زرار بيفتح شاشة جديدة
        moved = False
        for control in controls[: args.max_presses_per_screen]:
            press(control["cx"], control["cy"])
            time.sleep(2.5)
            new_sig = screen_signature(dump_xml())
            if new_sig and new_sig != sig:
                moved = True
                break
            back()
            time.sleep(1.0)
        if not moved:
            break

    with open(report_path, "w", encoding="utf-8") as f:
        f.write("# UI walk\n\n")
        f.write("| شاشة | الشاشة | الزرار | اللي حصل | صورة |\n|---|---|---|---|---|\n")
        for idx, title, what, shot in rows:
            f.write("| %d | %s | %s | %s | %s |\n" % (
                idx, title.replace("|", "/")[:60], "", what.replace("|", "/"),
                os.path.basename(shot) if shot and shot != "-" else "-"))
        f.write("\nعدد السطور: %d\n" % len(rows))
    print("wrote", report_path, len(rows), "rows")
    return 0

if __name__ == "__main__":
    sys.exit(main())
