#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
walk_games_only.py — مشي قصير على الألعاب بس: مركز الألعاب ← مسار الوحدة ← المرحلة
← ٧٥ ثانية استنزاف عشان شاشة النتيجة تظهر فعلًا.

بيطلع:
    games-out/G1_hub.png
    games-out/G2_unit_path.png
    games-out/G3_stage.png        (المسار والسماء)
    games-out/G4_gate.png         (بوابة السؤال لو ظهرت)
    games-out/G5_result.png       (شاشة النتيجة بعد الاستنزاف)
    games-out/games_report.txt
"""

import argparse
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "com.aistudio.rafiqaltalib.app.tlzqbp"
REPORT = []
SHOT_N = [0]


def sh(cmd, timeout=90, binary=False):
    try:
        r = subprocess.run(cmd, shell=True, capture_output=True, timeout=timeout)
        out = r.stdout if binary else r.stdout.decode("utf-8", "replace")
        return r.returncode, out, r.stderr.decode("utf-8", "replace")
    except Exception as e:  # noqa: BLE001
        return 1, b"" if binary else "", str(e)


def log(msg):
    line = "%s  %s" % (time.strftime("%H:%M:%S"), msg)
    print(line, flush=True)
    REPORT.append(line)


def dump_xml():
    for _ in range(3):
        rc, xml, _ = sh("adb exec-out uiautomator dump /dev/tty")
        if rc == 0 and "<hierarchy" in xml:
            return xml
        time.sleep(0.7)
    return ""


def nodes_of(xml):
    start = xml.find("<?xml")
    if start < 0:
        start = xml.find("<hierarchy")
    if start < 0:
        return []
    try:
        root = ET.fromstring(xml[start:])
    except ET.ParseError:
        return []
    out = []
    for n in root.iter("node"):
        b = n.get("bounds") or ""
        m = re.findall(r"\d+", b)
        if len(m) != 4:
            continue
        x1, y1, x2, y2 = map(int, m)
        out.append({
            "text": (n.get("text") or "").strip(),
            "desc": (n.get("content-desc") or "").strip(),
            "cx": (x1 + x2) // 2,
            "cy": (y1 + y2) // 2,
        })
    return out


def find(xml, *labels):
    for n in nodes_of(xml):
        for t in (n["text"], n["desc"]):
            if not t:
                continue
            for lab in labels:
                if lab in t:
                    return n
    return None


def tap(x, y):
    sh("adb shell input tap %d %d" % (x, y), timeout=30)


def texts(xml):
    return " | ".join(n["text"] for n in nodes_of(xml) if n["text"])


def shot(out, name):
    SHOT_N[0] += 1
    path = os.path.join(out, "%02d_%s.png" % (SHOT_N[0], re.sub(r"[^A-Za-z0-9_.-]+", "_", name)))
    rc, data, err = sh("adb exec-out screencap -p", binary=True)
    if rc == 0 and isinstance(data, bytes) and len(data) > 1000:
        with open(path, "wb") as f:
            f.write(data)
        return path
    return "SHOT FAILED %s %s" % (name, err[:100])


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="games-out")
    ap.add_argument("--package", default=PKG)
    ap.add_argument("--drain", type=int, default=75, help="ثواني استنزاف المرحلة لحد شاشة النتيجة")
    args = ap.parse_args()
    os.makedirs(args.out, exist_ok=True)

    sh("adb shell am force-stop %s" % args.package, timeout=90)
    time.sleep(1.5)
    sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO educational_games_hub"
       % args.package, timeout=60)
    time.sleep(7.0)

    xml = dump_xml()
    skip = find(xml, "تخطي للتجربة")
    if skip:
        log("شاشة الدخول ظاهرة — بندوس «تخطي للتجربة»")
        tap(skip["cx"], skip["cy"])
        time.sleep(3.0)
        sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO educational_games_hub"
           % args.package, timeout=60)
        time.sleep(7.0)
        xml = dump_xml()

    log("مركز الألعاب: " + shot(args.out, "G1_hub"))
    log("نص المركز: " + texts(xml)[:400])

    unit = find(xml, "مسار الوحدة")
    if not unit:
        log("مالقيتش «مسار الوحدة» في مركز الألعاب — وقفت")
        return 2
    tap(unit["cx"], unit["cy"])
    time.sleep(4.0)
    xml = dump_xml()
    log("مسار الوحدة: " + shot(args.out, "G2_unit_path"))
    log("نص المسار: " + texts(xml)[:400])

    play = find(xml, "العب المرحلة") or find(xml, "ابدأ المرحلة")
    if not play:
        log("مالقيتش زرار بدء المرحلة — وقفت")
        return 2
    # قلوب كتير للمشي الآلي (ملف موجود في نسخة debug بس)
    sh("adb shell run-as %s touch files/debug_invincible" % args.package, timeout=60)
    tap(play["cx"], play["cy"])
    time.sleep(9.0)
    log("المرحلة بدأت (المسار والسماء): " + shot(args.out, "G3_stage"))
    log("نص المرحلة: " + texts(dump_xml())[:400])

    # استنزاف: بنلعب لحد ما الوقت يخلص عشان شاشة النتيجة تظهر
    started = time.time()
    got_gate = False
    while time.time() - started < args.drain:
        xml = dump_xml()
        if not got_gate and ("استعد لبوابة السؤال" in xml or "بوابة السؤال" in xml):
            got_gate = True
            log("بوابة السؤال ظهرت: " + shot(args.out, "G4_gate"))
            # بندوس أول اختيار
            for n in nodes_of(xml):
                if n["text"] and n["cy"] > 900:
                    tap(n["cx"], n["cy"])
                    break
            time.sleep(2.0)
            continue
        if "إعادة المحاولة الآن" in xml or "فزت" in xml or "خسرت" in xml or "النتيجة" in xml:
            break
        tap(900, 1350)
        time.sleep(1.0)

    xml = dump_xml()
    log("بعد الاستنزاف: " + shot(args.out, "G5_result"))
    log("نص شاشة النتيجة: " + texts(xml)[:500])
    log("فيه بوابة سؤال: " + ("أيوه" if got_gate else "لأ"))
    log("خلص مشي الألعاب")
    with open(os.path.join(args.out, "games_report.txt"), "w", encoding="utf-8") as f:
        f.write("\n".join(REPORT))
    return 0


if __name__ == "__main__":
    sys.exit(main())
