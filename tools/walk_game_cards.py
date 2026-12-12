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
    entry = None
    for _attempt in range(5):
        xml = dump_xml()
        entry = find(xml, "مركز الألعاب")
        if entry:
            break
        home = find(xml, "الرئيسية")
        if home:
            tap(home["cx"], home["cy"])
            time.sleep(3)
            continue
        # إعادة تشغيل التطبيق من الأول: أضمن طريقة نرجع بيها للرئيسية مهما
        # كانت الشاشة اللي المشي اللي قبله سابها.
        sh("adb shell am force-stop %s" % args.package, timeout=60)
        sh("adb shell monkey -p %s -c android.intent.category.LAUNCHER 1" % args.package, timeout=60)
        time.sleep(7)
        skip = find(dump_xml(), "تخطي")
        if skip:
            tap(skip["cx"], skip["cy"])
            time.sleep(2)
        # لو المركز تحت الشاشة، بننزل لحد ما يبان، وبنكتب اللي على الشاشة
        # كل مرة عشان نعرف ليه مالقيناه لو ما لقيناهوش.
        for _scroll in range(4):
            if find(dump_xml(), "مركز الألعاب"):
                break
            log("المركز مش ظاهر، بننزل. على الشاشة: %s"
                % " | ".join(n["label"] for n in nodes(dump_xml()))[:200])
            sh("adb shell input swipe 540 1500 540 800 300", timeout=60)
            time.sleep(2)
    if not entry:
        log("مفيش مدخل لمركز الألعاب")
        return 1
    tap(entry["cx"], entry["cy"])
    time.sleep(4)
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
