#!/usr/bin/env python3
"""كل لعبة في «كل الألعاب» بتتفتح من كارتها: بنضغط الكارت، بنصوّر اللعبة،
وبنرجع. الغرض إننا نشوف كل لعبة بعيننا بدل ما نقول إنها موجودة.

الطريق الصح: الرئيسية ← بانر «مركز الألعاب» ← «كل الألعاب» ← كارت اللعبة.
قبل كده كان بيدوّر على أسماء الكروت في الرئيسية نفسها، فماكانش بيلاقيها
وبيقفل، فماوصلناش لشاشة الشطرنج ولا مرة. كل كارت بيتفتح من جديد بعد
إعادة تشغيل التطبيق، عشان أي شاشة تسيبنا في مكان تاني ماتأثرش على اللي بعدها.
"""

import argparse
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET

DEFAULT_PACKAGE = "com.aistudio.rafiqaltalib.app.tlzqbp"
CARDS = ("الشطرنج", "ألعاب الذكاء", "أسئلة المنهج", "ركض المتفوقين")
HUB_BANNER = ("مركز الألعاب", "العب الآن")
HUB_MARKER = "كل الألعاب"


def sh(cmd, timeout=120):
    try:
        p = subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=timeout)
        return (p.stdout or "") + (p.stderr or "")
    except subprocess.TimeoutExpired:
        return "TIMEOUT: " + cmd


def dump_xml(tries=4):
    """uiautomator بيرجع فاضي ساعات والأنيميشن شغال، فبنعيد المحاولة."""
    for _ in range(tries):
        sh("adb shell uiautomator dump /sdcard/wg.xml", timeout=90)
        out = sh("adb shell cat /sdcard/wg.xml", timeout=90)
        if "<hierarchy" in out:
            return out
        time.sleep(1.5)
    return ""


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
        items.append({"label": label, "cx": (x1 + x2) // 2, "cy": (y1 + y2) // 2,
                      "x1": x1, "y1": y1, "x2": x2, "y2": y2})
    return items


def find(xml, needle):
    for n in nodes(xml):
        if needle in n["label"]:
            return n
    return None


def find_retry(needle, tries=4, pause=1.5):
    for _ in range(tries):
        n = find(dump_xml(), needle)
        if n:
            return n
        time.sleep(pause)
    return None


def tap(x, y):
    sh("adb shell input tap %d %d" % (x, y), timeout=60)
    time.sleep(1.6)


def shot(out, name):
    path = os.path.join(out, name + ".png")
    sh("adb exec-out screencap -p > %s" % path, timeout=120)
    return path


SHEET_BUTTONS = (
    # شيتات التطبيق نفسه
    "تحديد الموقع الآن", "متابعة كضيف", "الدخول كضيف", "تخطي", "التالي",
    "أثناء استخدام التطبيق", "السماح", "ليس الآن", "إغلاق", "متابعة",
    # نوافذ أندرويد الإنجليزية اللي بتطلع أول مرة (الموقع، الإشعارات)
    "While using the app", "Allow", "Only this time", "Allow all the time",
    "Don't allow", "OK",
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


def open_hub(package, log):
    """من الرئيسية لشاشة «كل الألعاب» عن طريق بانر مركز الألعاب."""
    sh("adb shell am force-stop %s" % package, timeout=60)
    launch(package)
    if not reach_home(package, log):
        log("مش عارفين نوصل للرئيسية. على الشاشة: %s"
            % " | ".join(n["label"] for n in nodes(dump_xml()))[:250])
        return False
    for step in range(5):
        xml = dump_xml()
        if find(xml, HUB_MARKER):
            log("إحنا في «كل الألعاب» خلاص.")
            return True
        banner = None
        for needle in HUB_BANNER:
            banner = find(xml, needle)
            if banner:
                break
        if banner:
            log("بندوس بانر المركز: %s" % banner["label"][:40])
            tap(banner["cx"], banner["cy"])
            time.sleep(4)
            if find(dump_xml(), HUB_MARKER):
                log("المركز اتفتح.")
                return True
            continue
        log("البانر مش ظاهر، بننزل. على الشاشة: %s"
            % " | ".join(n["label"] for n in nodes(xml))[:200])
        sh("adb shell input swipe 540 1500 540 800 300", timeout=60)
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

    for index, card in enumerate(CARDS, start=1):
        if not open_hub(args.package, log):
            log("المركز مفتحش لكارت %s" % card)
            continue
        log("صورة المركز: %s" % shot(args.out, "G20_hub_with_all_games"))
        node = find_retry(card, tries=3)
        if not node:
            log("الكارت مش موجود في المركز: %s. اللي على الشاشة: %s"
                % (card, " | ".join(n["label"] for n in nodes(dump_xml()))[:250]))
            continue
        log("بندوس كارت: %s عند %d,%d" % (card, node["cx"], node["cy"]))
        tap(node["cx"], node["cy"])
        time.sleep(6)
        name = "G21_card_%02d_%s" % (index, card.replace(" ", "_"))
        log("صورة اللعبة: %s" % shot(args.out, name))
        labels = [n["label"] for n in nodes(dump_xml())]
        log("اللي على الشاشة: %s" % " | ".join(labels)[:400])
        # لو اللعبة ليها زرار بدء، بندوسه ونصوّر اللعب نفسه.
        for starter in ("ابدأ اللعب", "ابدأ", "العب الآن", "العب فورًا"):
            btn = find(dump_xml(), starter)
            if btn:
                log("بندوس زرار البدء: %s" % starter)
                tap(btn["cx"], btn["cy"])
                time.sleep(5)
                log("صورة بعد البدء: %s" % shot(args.out, name + "_play"))
                break
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
