#!/usr/bin/env python3
"""End-to-end smoke check for the new tabs, using a fresh local debug guest."""
import argparse
import subprocess
import time

from walk_dofaati import DEFAULT_PACKAGE, SHEET_BUTTONS, dump_xml, focused, launch, nodes, shot, tap


def adb(*args):
    return subprocess.run(["adb", *args], check=True, timeout=30, capture_output=True, text=True).stdout


def visible(text, exact=False, tries=5):
    for _ in range(tries):
        candidates = nodes(dump_xml())
        matches = [n for n in candidates if (n["label"] == text if exact else text in n["label"])]
        if matches:
            return next((n for n in matches if n["clickable"]), matches[0])
        time.sleep(1)
    raise AssertionError(f"Not visible: {text}")


def press(text, exact=False):
    n = visible(text, exact)
    tap(n["cx"], n["cy"])


def farther_down():
    size = adb("shell", "wm", "size").strip().split()[-1]
    w, h = map(int, size.split("x"))
    adb("shell", "input", "swipe", str(w // 2), str(h * 3 // 4), str(w // 2), str(h // 3), "380")
    time.sleep(1)



def find_down(text, tries=12):
    for _ in range(tries):
        try:
            return visible(text, tries=1)
        except AssertionError:
            farther_down()
    return visible(text, tries=1)

def reach_home():
    for attempt in range(16):
        items = nodes(dump_xml())
        labels = [n["label"] for n in items]
        if "الأهم" in labels:
            return
        print(f"startup {attempt + 1}: focus={focused()} nodes={len(items)} labels={labels[:14]}", flush=True)
        skip = next((n for n in items if "تخطي للتجربة" in n["label"] or "Skip for testing" in n["label"]), None)
        if skip is None:
            skip = next((n for n in items if n["label"] == "تخطي الآن والمتابعة"), None)
        if skip is None and "تحديد الموقع" in labels:
            # Set a fixed test city instead of asking Android for the emulator's location.
            skip = next((n for n in items if n["label"] == "القاهرة"), None)
        if skip is None and "com.google.android.permissioncontroller" in focused():
            skip = next((n for n in items if n["label"] in ("Deny", "عدم السماح")), None)
        if skip is None:
            skip = next((n for n in items if n["label"] in SHEET_BUTTONS and n["label"] != "تحديد الموقع الآن"), None)
        if skip is not None:
            tap(skip["cx"], skip["cy"])
        elif any("اسأل فهيم" in label or "مُتعل" in label for label in labels):
            farther_down()
        elif not items:
            result = adb("shell", "uiautomator", "dump", "/sdcard/home-debug.xml")
            print(f"accessibility snapshot: {result.strip()}", flush=True)
        time.sleep(2)
    raise AssertionError("Local guest home or navigation strip did not become visible")


def walk(package, out):
    launch(package)
    reach_home()
    home = visible("الأهم", exact=True)
    ask = visible("اسأل فهيم")
    assert home["cy"] < ask["cy"], "The strip did not land above the quick-ask bar"
    shot(out, "01-home-strip")
    press("الأدوات", exact=True)
    visible("مؤقت المذاكرة")
    shot(out, "02-tools")
    for _ in range(12):
        try:
            visible("دمج عدة ملفات", tries=1)
            break
        except AssertionError:
            farther_down()
    press("دمج عدة ملفات")
    visible("اختيار ملفات PDF")
    shot(out, "03-pdf-tool")
    adb("shell", "input", "keyevent", "4")
    visible("الأدوات", exact=True)
    press("خططي", exact=True)
    visible("رفيق المذاكرة")
    shot(out, "04-plans")
    find_down("نظّم مذاكرتك")
    shot(out, "07-plans-grid")
    press("تحدياتي", exact=True)
    visible("مذاكرة جماعية")
    shot(out, "05-challenges")
    press("اعمل قعدة")
    visible("لسه مفيش قعدة صوتية")
    shot(out, "06-honest-preview")
    press("رجوع", exact=True)
    find_down("المتصدرين")
    shot(out, "08-challenges-leaderboard")
    visible("لسه مفيش ترتيب متاح")
    press("الأهم", exact=True)
    visible("اسأل فهيم")
    print("PASS: home strip order; Tools, direct PDF tool and Back; Plans; Challenges; honest voice-room preview; return to home", flush=True)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--package", default=DEFAULT_PACKAGE)
    parser.add_argument("--out", default="walk-home-output")
    args = parser.parse_args()
    try:
        walk(args.package, args.out)
    except Exception:
        shot(args.out, "failure")
        print("failure labels:", [n["label"] for n in nodes(dump_xml())][:30], flush=True)
        print(adb("logcat", "-d", "-t", "75", "AndroidRuntime:E", "*:S"), flush=True)
        raise


if __name__ == "__main__":
    main()
