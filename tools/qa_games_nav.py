#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""qa_games_nav.py — يوصل التطبيق لمركز الألعاب قبل qa_matrix.py.

qa_matrix بيفترض إنه بيدخل من الرئيسية على «الألعاب» لوحده. على البيلدات الحقيقية
مركز الألعاب غالبًا جوه «الأدوات»، فالسكربت ده بيدوّر عليه ويوصل له ويسيبه مفتوح.
مش بيعدّل حاجة ومش بيحكم على حاجة — بيطبع اللي شافه عشان اللوج يبان.
"""

import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "com.aistudio.rafiqaltalib.app.tlzqbp"


def sh(cmd, timeout=60):
    try:
        return subprocess.run(cmd, shell=True, capture_output=True, text=True,
                              timeout=timeout).stdout
    except Exception:  # noqa: BLE001
        return ""


def nodes():
    sh("adb shell uiautomator dump /sdcard/games_nav.xml", timeout=40)
    xml = sh("adb shell cat /sdcard/games_nav.xml", timeout=40)
    out = []
    if "<hierarchy" not in xml:
        return out
    try:
        root = ET.fromstring(xml)
    except Exception:  # noqa: BLE001
        return out
    for n in root.iter("node"):
        text = ((n.get("text") or "") + " " + (n.get("content-desc") or "")).strip()
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds") or "")
        if text and m:
            x1, y1, x2, y2 = map(int, m.groups())
            out.append((text, (x1 + x2) // 2, (y1 + y2) // 2))
    return out


def labels():
    return [t[:22] for t, _, _ in nodes()][:16]


def tap(label, wait=3.0):
    for text, cx, cy in nodes():
        if label in text:
            sh("adb shell input tap %d %d" % (cx, cy))
            time.sleep(wait)
            return text
    return None


def main():
    print("NAV start:", labels())
    for _ in range(3):
        if tap("الألعاب") or tap("مركز الألعاب"):
            print("NAV games hub opened")
            print("NAV end:", labels())
            return 0
        if tap("الأدوات", wait=2.5):
            print("NAV opened tools")
            for lab in ("الألعاب", "مركز الألعاب", "العب"):
                if tap(lab):
                    print("NAV games hub opened via tools:", lab)
                    print("NAV end:", labels())
                    return 0
        sh("adb shell input swipe 540 1700 540 700 300")
        time.sleep(1.5)
    print("NAV FAILED — الشاشة:", labels())
    return 1


if __name__ == "__main__":
    sys.exit(main())
