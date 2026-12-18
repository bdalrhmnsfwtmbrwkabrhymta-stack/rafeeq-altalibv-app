#!/usr/bin/env python3
"""Guest walk for the barcode tools (المسح الضوئي / منشئ الباركود) and the rebuilt دوراتي screen."""
import argparse
import subprocess
import time

from walk_dofaati import DEFAULT_PACKAGE, dump_xml, launch, nodes, shot, tap
from walk_home_tabs import farther_down, reach_home, visible


def adb(*args):
    return subprocess.run(
        ["adb", *args], check=True, timeout=30, capture_output=True, text=True
    ).stdout


def press(text, exact=False):
    node = visible(text, exact)
    tap(node["cx"], node["cy"])


def scroll_until(text, tries=14, exact=False):
    for _ in range(tries):
        try:
            node = visible(text, exact=exact, tries=1)
            return node
        except AssertionError:
            farther_down()
    return visible(text, exact=exact, tries=3)


def back():
    adb("shell", "input", "keyevent", "4")
    time.sleep(1.2)


def open_file_tools():
    press("الأدوات", exact=True)
    scroll_until("أدوات الملفات وPDF")
    press("أدوات الملفات وPDF")
    scroll_until("باركود")
    press("باركود")


def walk(package, out):
    adb("shell", "pm", "grant", package, "android.permission.CAMERA")
    launch(package)
    reach_home()

    # 1) المسح الضوئي (قارئ الباركود)
    open_file_tools()
    scroll_until("قارئ الباركود")
    press("قارئ الباركود")
    visible("المسح الضوئي")
    visible("اختيار صور")
    shot(out, "01-scan-reader")
    print("PASS: reader opens with the big المسح الضوئي title and live camera area", flush=True)

    # 2) منشئ الباركود
    back()
    scroll_until("منشئ الباركود")
    press("منشئ الباركود")
    visible("منشئ الباركود")
    visible("Code128")
    shot(out, "02-scan-creator")
    print("PASS: creator opens with the same header and the Code128/QR switch", flush=True)

    # 3) دوراتي
    back()
    back()
    press("الأهم", exact=True)
    scroll_until("الدورات", exact=True)
    press("الدورات", exact=True)
    visible("كمّل من حيث وقفت")
    visible("كورساتي")
    shot(out, "03-courses-top")
    farther_down()
    shot(out, "04-courses-bottom")
    visible("أدوات الكورس")
    print("PASS: دوراتي renders in the خطتي system with its sections", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--package", default=DEFAULT_PACKAGE)
    parser.add_argument("--out", default="walk-scan-output")
    args = parser.parse_args()
    walk(args.package, args.out)
