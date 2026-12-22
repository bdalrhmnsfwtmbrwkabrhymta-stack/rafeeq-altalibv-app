#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""qa_patch_batches.py — يصلّح نقطتين في qa_batches.py وقت التشغيل (من غير ما نعدّل نسخة الباني).

١) `adb exec-out uiautomator dump /dev/tty` مش بيرجّع XML على صورة المحاكي اللي بنستخدمها،
   فكل الشاشات بتتقرأ فاضية ومفيش زرار بيتلقى. بنستبدلها بـdump على /sdcard ثم cat.
٢) السكربت بيعمل حسابات جديدة كل مرة، وأول دخول لأي حساب جديد بيقف على «استكمال بيانات
   الحساب» (اسم/موبايل/مرحلة/صف) وبعدها شاشة الموقع وشاشة الترحيب. مفيش خطوة بتعدّيها،
   فبند ١ وعشرين بند بعده بيفشلوا. بنحقن دالة صغيرة بتعدّي الشاشات دي بعد الدخول.
"""

import sys


NEW_LOGIN = '''def login(email, password):
    app_start()
    nodes = dump_ui()
    if not find(nodes, "تسجيل الدخول", "اسم المستخدم أو البريد"):
        return False
    edits = [n for n in nodes if "EditText" in n["cls"]]
    if len(edits) >= 2:
        sh("adb shell input tap %d %d" % (edits[0]["cx"], edits[0]["cy"]))
        time.sleep(0.8)
        type_text(email)
        sh("adb shell input tap %d %d" % (edits[1]["cx"], edits[1]["cy"]))
        time.sleep(0.8)
        type_text(password)
    else:
        f = find(nodes, "اسم المستخدم أو البريد")
        if f:
            sh("adb shell input tap %d %d" % (f["cx"], f["cy"]))
            time.sleep(0.7)
            type_text(email)
        nodes = dump_ui()
        f = find(nodes, "كلمة المرور")
        if f:
            sh("adb shell input tap %d %d" % (f["cx"], f["cy"]))
            time.sleep(0.7)
            type_text(password)
    sh("adb shell input keyevent 111")
    time.sleep(0.6)
    tap_text("تسجيل الدخول", wait=5)
    _qa_onboard()
    return True


'''

HELPER = '''
def _qa_onboard():
    """يعدّي «استكمال بيانات الحساب» + الموقع + الترحيب لأول دخول."""
    for _ in range(16):
        nodes = dump_ui()
        blob = " | ".join(n["text"] for n in nodes)
        if ("دفعاتي" in blob) or ("القائمة الجانبية" in blob) or ("محاضراتي" in blob):
            return True
        if "استكمال بيانات الحساب" in blob:
            edits = [n for n in nodes if "EditText" in n["cls"]]
            vals = ["QA Student", "01000000000"]
            for i, n in enumerate(edits[:2]):
                sh("adb shell input tap %d %d" % (n["cx"], n["cy"]))
                time.sleep(0.6)
                sh("adb shell input text '%s'" % vals[i])
                time.sleep(0.5)
            sh("adb shell input keyevent 111")
            time.sleep(0.6)
            if tap_text("المرحلة الدراسية", wait=2, optional=True):
                tap_text("الجامعة", wait=2, optional=True)
            if tap_text("الصف الدراسي", wait=2, optional=True):
                tap_text("الفرقة الأولى", wait=2, optional=True)
            tap_text("تأكيد والمتابعة", wait=5, optional=True)
            continue
        if tap_text("القاهرة", wait=2.5, optional=True):
            continue
        if tap_text("تخطي الآن والمتابعة", "تخطي", wait=3, optional=True):
            continue
        time.sleep(2)
    return False


'''


def patch(path):
    with open(path, encoding="utf-8") as f:
        src = f.read()
    before = src

    old_dump = '        rc, xml, _ = sh("adb exec-out uiautomator dump /dev/tty")'
    new_dump = ('        sh("adb shell uiautomator dump /sdcard/qa_batches_ui.xml > /dev/null 2>&1")\n'
                '        rc, xml, _ = sh("adb shell cat /sdcard/qa_batches_ui.xml")')
    if old_dump in src:
        src = src.replace(old_dump, new_dump, 1)
        print("PATCH: read the UI tree from /sdcard (exec-out dump returns nothing here)")
    elif "qa_batches_ui.xml" in src:
        print("SKIP: dump already patched")
    else:
        print("WARN: dump anchor not found")

    # ٣) login(): الخانتين بتتقرا كـEditText بالترتيب — الضغط على النص (label) مش بيفوكس
    #    الخانة على Compose، فالإيميل والباسورد كانوا بيتكتبوا في نفس الخانة.
    start = src.find("def login(email, password):")
    if start >= 0:
        nxt = src.find("\ndef ", start + 10)
        new_login = NEW_LOGIN if nxt > start else NEW_LOGIN.rstrip() + "\n"
        if "edits = [n for n in nodes if \"EditText\" in n[\"cls\"]]" not in src:
            src = src[:start] + new_login + src[nxt + 1:] if nxt > start else src[:start] + new_login
            print("PATCH: login() types into the two EditText fields by index")
        else:
            print("SKIP: login already patched")
    else:
        print("WARN: login() not found")

    if "def _qa_onboard" not in src:
        anchor = "def login(email, password):"
        if anchor in src:
            src = src.replace(anchor, HELPER.lstrip("\n") + anchor, 1)
            src = src.replace('        tap_text("تسجيل الدخول", wait=5)\n        return True',
                              '        tap_text("تسجيل الدخول", wait=5)\n        _qa_onboard()\n        return True',
                              1)
            print("PATCH: complete the onboarding screens after login")
        else:
            print("WARN: login anchor not found")
    else:
        print("SKIP: onboarding helper already present")

    if src != before:
        with open(path, "w", encoding="utf-8") as f:
            f.write(src)
        print("PATCH: written back")
    else:
        print("PATCH: nothing changed")
    return 0


if __name__ == "__main__":
    sys.exit(patch(sys.argv[1] if len(sys.argv) > 1 else "tools/qa_batches.py"))
