#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""qa_patch_games.py — يضيف مرحلة «استنزاف القلوب» لسكربت walk_games.py وقت التشغيل.

المشكلة: walk_games بيلعب `--play-seconds` ثانية وبعدها بيبص على شاشة النتيجة. في
البيلدات الحالية المرحلة مش بتخلص في الوقت ده (القلوب لسه فيها)، فصورة النتيجة
عمرها ما بتتطلع. الحل: بعد نهاية اللعب نسيب اللعبة **من غير أي إدخال** مدة إضافية
(٧٥ ثانية افتراضيًا) ونصوّر لحد ما شاشة النتيجة تظهر — القلوب بتخلص لوحدها.

بيتطبّق على نسخة وقت التشغيل بس؛ ملف الباني ما بيتعدلش.
"""

import sys

DRAIN = '''    # استنزاف: من غير أي إدخال لحد ما القلوب تخلص وتظهر شاشة النتيجة
    drain_deadline = time.time() + 75
    log("درين: بنسيب اللعبة من غير إدخال ٧٥ ثانية لحد ما القلوب تخلص")
    while time.time() < drain_deadline:
        xml = dump_xml()
        if any(m in xml for m in RESULT_MARKERS):
            result_shown = True
            log("شاشة النتيجة ظهرت أثناء الدرين")
            break
        time.sleep(2.0)
    log("صورة نهاية الدرين: " + shot(args.out, "G03d_drain"))
'''


def patch(path):
    with open(path, encoding="utf-8") as f:
        src = f.read()
    before = src

    anchor = '    log("بوابات ظهرت أثناء الجولة: %d" % gates_seen)\n'
    if "G03d_drain" in src:
        print("SKIP: drain already present")
    elif anchor in src:
        src = src.replace(anchor, anchor + DRAIN, 1)
        print("PATCH: drain the hearts with no input before the result check")
    else:
        print("WARN: drain anchor not found")

    if src != before:
        with open(path, "w", encoding="utf-8") as f:
            f.write(src)
        print("PATCH: written back")
    else:
        print("PATCH: nothing changed")
    return 0


if __name__ == "__main__":
    sys.exit(patch(sys.argv[1] if len(sys.argv) > 1 else "walk_games.py"))
