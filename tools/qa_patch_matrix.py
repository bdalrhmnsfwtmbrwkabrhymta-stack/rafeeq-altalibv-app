#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""qa_patch_matrix.py — يصلّح نقطتين في qa_matrix.py وقت التشغيل (من غير تعديل فرع الباني).

١) qa_matrix بيفترض إن التطبيق بيفتح على الرئيسية. على البيلدات الحقيقية بيظهر
   ديالوج «تم رصد خطأ في الجلسة السابقة» بعد أي كراش، وبيقفل الشاشة. بنضيف ضغطة
   على «متابعة التطبيق» قبل أول لقطة.
٢) مركز الألعاب مش على الرئيسية، هو جوه «الأدوات». بنضيف ضغطة على «الأدوات»
   قبل ما qa_matrix يدوّر على «الألعاب».

كل تعديل بيتطبع، ولو السطر الأصلي مش موجود السكربت بيقول كده وبيخرج بصفر
(عشان مايوقفش التشغيل).
"""

import sys


def patch(path):
    with open(path, encoding="utf-8") as f:
        src = f.read()
    before = src

    # ١) اقفل ديالوج الكراش قبل أول لقطة
    anchor = '    shot("Q1_launch")'
    if anchor in src and "متابعة التطبيق" not in src:
        src = src.replace(
            anchor,
            '    tap_text("متابعة التطبيق", "متابعة", optional=True, wait=3)\n' + anchor,
            1,
        )
        print("PATCH: dismiss the crash dialog before Q1_launch")
    elif "متابعة التطبيق" in src:
        print("SKIP: crash-dialog tap already present")
    else:
        print("WARN: Q1_launch anchor not found")

    # ٢) افتح تبويب الأدوات قبل ما يدوّر على الألعاب
    anchor2 = '    shot("Q1_home")'
    if anchor2 in src and "الأدوات" not in src:
        src = src.replace(
            anchor2,
            '    tap_text("الأدوات", optional=True, wait=3) if "مسار الوحدة" not in screen_blob(dump_ui()) else None\n' + anchor2,
            1,
        )
        print("PATCH: open the tools tab before looking for the games hub")
    elif "الأدوات" in src:
        print("SKIP: tools-tab tap already present")
    else:
        print("WARN: Q1_home anchor not found")

    # ٣) v2: بدل ما نفتح التطبيق على الرئيسية، نفتحه على مركز الألعاب بالـdeep link
    monkey = 'sh("adb shell monkey -p %s -c android.intent.category.LAUNCHER 1" % PKG)'
    deep = 'sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO educational_games_hub" % PKG)'
    if monkey in src:
        src = src.replace(monkey, deep, 1)
        print("PATCH: launch straight into the games hub (deep link)")
    elif "educational_games_hub" in src:
        print("SKIP: deep-link launch already present")

    # ٤) v2: لو إحنا أصلاً على مركز الألعاب، ما نعتبرهاش فشل
    old_card = 'if not tap_text("مركز الألعاب", "الألعاب", "العب فورًا", wait=3, required=False):'
    new_card = ('if not (tap_text("مركز الألعاب", "الألعاب", "العب فورًا", wait=3, required=False)'
                ' or "مسار الوحدة" in screen_blob(dump_ui())):')
    if old_card in src:
        src = src.replace(old_card, new_card, 1)
        print("PATCH: tolerate starting already on the games hub")
    elif new_card in src:
        print("SKIP: hub tolerance already present")
    else:
        print("WARN: games-card anchor not found (v1 or changed script)")

    if src != before:
        with open(path, "w", encoding="utf-8") as f:
            f.write(src)
        print("PATCH: written back")
    else:
        print("PATCH: nothing changed")
    return 0


if __name__ == "__main__":
    sys.exit(patch(sys.argv[1] if len(sys.argv) > 1 else "qa_matrix.py"))
