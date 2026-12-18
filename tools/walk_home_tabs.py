#!/usr/bin/env python3
"""End-to-end smoke check for the new tabs, using a fresh local debug guest."""
import argparse
import subprocess
import time

from walk_dofaati import DEFAULT_PACKAGE, dump_xml, nodes, shot, tap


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


def reach_home():
    for _ in range(10):
        items = nodes(dump_xml())
        for n in items:
            if n["label"] == "الأهم":
                return
        for n in items:
            if any(s in n["label"] for s in ("تخطي للتجربة", "الدخول كضيف", "الدخول كزائر", "تجربة التطبيق")):
                tap(n["cx"], n["cy"])
                break
        time.sleep(1)
    raise AssertionError("Local guest home did not open")


def walk(package, out):
    adb("shell", "am", "start", "-n", package + "/.MainActivity", "--ez", "walk_mode", "true", "--es", "NAVIGATE_TO", "home")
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
    press("تحدياتي", exact=True)
    visible("مذاكرة جماعية")
    shot(out, "05-challenges")
    press("اعمل قعدة")
    visible("لسه مفيش قعدة صوتية")
    shot(out, "06-honest-preview")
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
        raise


if __name__ == "__main__":
    main()
