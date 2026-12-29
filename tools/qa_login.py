#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
qa_login.py — دخول مضمون للهارنسات.

ليه ملف لوحده: `qa_batches.login()` بيرجّع True من غير ما يبص على الشاشة،
والجلسة من غير «تذكرني» بترجع لشاشة الدخول بعد أي restart. النتيجة اللي شفناها
في رن المكالمة #10: اللوج بيقول «دخول A: True» وبعد دقيقتين الشاشة
«أهلًا بعودتك — سجّل الدخول للمتابعة»، فكل اللي بعده وقع.

الدالة هنا بتعمل ٣ حاجات زيادة:
  ١) تعلّم «تذكرني» (checkbox_remember_me) قبل ما تدوس دخول.
  ٢) تتأكد إن الشاشة اللي بعد الدخول (الرئيسية/دفعات) ظهرت فعلًا.
  ٣) تعيد المحاولة مرة تانية لو ما ظهرتش.
"""

import time

import qa_batches as Q


def remember_me_on():
    """يعلّم «تذكرني» لو مش معلّم. بيرجّع True لو معلّم في الآخر."""
    _rc, xml, _ = Q.sh("adb shell uiautomator dump /sdcard/qa_ui.xml")
    _rc, xml, _ = Q.sh("adb shell cat /sdcard/qa_ui.xml")
    if "checkbox_remember_me" not in (xml or ""):
        return False
    pos = xml.find("checkbox_remember_me")
    if 'checked="true"' in (xml[pos:pos + 1600]):
        return True
    node = Q.find_tag(Q.dump_ui(), "checkbox_remember_me")
    if node is None:
        return False
    Q.sh("adb shell input tap %d %d" % (node["cx"], node["cy"]))
    time.sleep(0.8)
    return True


HOME_TEXTS = ("الرئيسية", "دفعات", "مركز الألعاب", "دفعاتك")


def at_home(timeout=3):
    return Q.wait_for(*HOME_TEXTS, timeout=timeout) is not None


def login_verified(email, password, tries=2, note=None):
    """دخول + تأكيد الشاشة. note: دالة تسجيل اختيارية (note(msg))."""
    def say(msg):
        if note:
            note(msg)

    for attempt in range(1, tries + 1):
        Q.app_start()
        Q.dismiss_adhan_alarm()
        Q.sh("adb shell appops set %s SCHEDULE_EXACT_ALARM allow" % Q.PKG)
        Q.dismiss_system_dialogs()
        Q.wait_for("تسجيل الدخول", "اسم المستخدم أو البريد", *HOME_TEXTS, timeout=40)
        Q.dismiss_adhan_alarm()
        if at_home(timeout=3):
            say("دخول: الحساب داخل بالفعل (محاولة %d)" % attempt)
            return True
        nodes = Q.dump_ui()
        if not Q.find(nodes, "تسجيل الدخول", "اسم المستخدم أو البريد"):
            say("دخول: مفيش شاشة دخول ولا رئيسية — نص الشاشة: %s" % (Q.screen_texts() or "")[:140])
            time.sleep(3)
            continue
        f = next((n for n in nodes if "EditText" in n["cls"] and not n.get("pwd")), None)
        if f is None:
            f = Q.find(nodes, "اسم المستخدم أو البريد")
        if f:
            Q.sh("adb shell input tap %d %d" % (f["cx"], f["cy"]))
            time.sleep(0.9)
            Q.type_text(email)
            time.sleep(0.6)
        nodes = Q.dump_ui()
        f = next((n for n in nodes if n.get("pwd")), None)
        if f is None:
            edits = [n for n in nodes if "EditText" in n["cls"]]
            f = edits[1] if len(edits) > 1 else None
        if f:
            Q.sh("adb shell input tap %d %d" % (f["cx"], f["cy"]))
            time.sleep(0.9)
            Q.type_text(password)
        Q.hide_keyboard_soft()
        say("دخول: تذكرني = %s" % ("معلّم" if remember_me_on() else "مالقيتوش"))
        Q.tap_text("تسجيل الدخول", wait=3)
        if Q.find(Q.dump_ui(), "تسجيل الدخول") and not at_home(timeout=2):
            Q.hide_keyboard_soft()
            Q.tap_text("تسجيل الدخول", wait=3)
        Q.complete_profile_if_asked()
        if at_home(timeout=45):
            say("دخول: الرئيسية ظهرت (محاولة %d)" % attempt)
            Q.CURRENT_EMAIL[0] = email
            return True
        say("دخول: مارجعش للرئيسية — نص الشاشة: %s" % (Q.screen_texts() or "")[:160])
        time.sleep(2)
    return False
