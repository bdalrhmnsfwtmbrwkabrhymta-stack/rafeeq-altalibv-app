#!/usr/bin/env python3
"""كل لعبة في «كل الألعاب» بتتفتح من كارتها: بنضغط الكارت، بنصوّر اللعبة،
وبنرجع. الغرض إننا نشوف كل لعبة بعيننا بدل ما نقول إنها موجودة.
"""

import argparse
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET

DEFAULT_PACKAGE = "com.aistudio.rafiqaltalib.app.tlzqbp"
CARDS = ("الشطرنج", "ألعاب الذكاء", "أسئلة المنهج", "ركض المتفوقين")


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
        label = (n.get("text") or "").strip() or (n.get("content-desc") or "").strip()
        if not label:
            continue
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds") or "")
        if not m:
            continue
        x1, y1, x2, y2 = map(int, m.groups())
        if x2 <= x1 or y2 <= y1:
            continue
        items.append({"label": label, "cx": (x1 + x2) // 2, "cy": (y1 + y2) // 2})
    return items


def find(xml, needle):
    for n in nodes(xml):
        if needle in n["label"]:
            return n
    return None


def tap(x, y):
    sh("adb shell input tap %d %d" % (x, y), timeout=60)
    time.sleep(1.6)


def shot(out, name):
    path = os.path.join(out, name + ".png")
    sh("adb exec-out screencap -p > %s" % path, timeout=120)
    return path


SHEET_BUTTONS = (
    "تحديد الموقع الآن", "متابعة كضيف", "الدخول كضيف", "تخطي", "التالي",
    "أثناء استخدام التطبيق", "السماح", "ليس الآن", "إغلاق", "متابعة",
)
HOME_MARKERS = ("أدوات المذاكرة", "مركز الألعاب", "دفعات", "المصحف")


def launch(package):
    sh("adb shell monkey -p %s -c android.intent.category.LAUNCHER 1" % package, timeout=60)
    time.sleep(5)


def reach_home(package, log, tries=20):
    """نرجع للرئيسية بنفس منطق مشي الدفعات: بنقفل الشيتات اللي بتطلع أول مرة."""
    for _ in range(tries):
        xml = dump_xml()
        items = nodes(xml)
        hits = sum(1 for m in HOME_MARKERS if any(m in n["label"] for n in items))
        login = any(("تسجيل الدخول" in n["label"]) or ("كلمة المرور" in n["label"]) for n in items)
        if hits >= 2 and not login:
            return True
        pressed = False
        for label in SHEET_BUTTONS:
            n = find(xml, label)
            if n:
                log("بنقفل شيت: %s" % label)
                tap(n["cx"], n["cy"])
                time.sleep(1.2)
                pressed = True
                break
        if not pressed:
            time.sleep(2)
    return False


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--package", default=DEFAULT_PACKAGE)
    ap.add_argument("--out", default="walk-output")
    args = ap.parse_args()
    os.makedirs(args.out, exist_ok=True)
    lines = []

    def log(msg):
        lines.append(str(msg))
        print(msg, flush=True)
        with open(os.path.join(args.out, "walk_game_cards.log"), "w", encoding="utf-8") as f:
            f.write("\n".join(lines) + "\n")

    # من الرئيسية لمركز الألعاب: بنتأكد إننا جوه التطبيق وعلى الرئيسية الأول.
    sh("adb shell am force-stop %s" % args.package, timeout=60)
    launch(args.package)
    if not reach_home(args.package, log):
        log("مش عارفين نوصل للرئيسية. على الشاشة: %s"
            % " | ".join(n["label"] for n in nodes(dump_xml()))[:250])
    entry = None
    for _scroll in range(4):
        entry = find(dump_xml(), "مركز الألعاب")
        if entry:
            break
        log("المركز مش ظاهر، بننزل. على الشاشة: %s"
            % " | ".join(n["label"] for n in nodes(dump_xml()))[:200])
        sh("adb shell input swipe 540 1500 540 800 300", timeout=60)
        time.sleep(2)

    log("صورة المركز: %s" % shot(args.out, "G20_hub_with_all_games"))

    for index, card in enumerate(CARDS, start=1):
        node = find(dump_xml(), card)
        if not node:
            log("الكارت مش موجود: %s" % card)
            continue
        log("بندوس كارت: %s" % card)
        tap(node["cx"], node["cy"])
        time.sleep(5)
        name = "G21_card_%02d_%s" % (index, card.replace(" ", "_"))
        log("صورة اللعبة: %s" % shot(args.out, name))
        log("اللي على الشاشة: %s" % " | ".join(n["label"] for n in nodes(dump_xml()))[:300])
        sh("adb shell input keyevent 4", timeout=30)
        time.sleep(3)
        # لو خرجنا من المركز نفسه، بنرجع له
        if not find(dump_xml(), "كل الألعاب"):
            back = find(dump_xml(), "مركز الألعاب")
            if back:
                tap(back["cx"], back["cy"])
                time.sleep(4)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
