#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
qa_login.py — دخول مضمون للهارنسات.

ليه ملف لوحده: `qa_batches.login()` بيرجّع True من غير ما يبص على الشاشة،
والجلسة من غير «تذكرني» بترجع لشاشة الدخول بعد أي restart. النتيجة اللي شفناها
في رن المكالمة #10: اللوج بيقول «دخول A: True» وبعد دقيقتين الشاشة
«أهلًا بعودتك — سجّل الدخول للمتابعة»، فكل اللي بعده وقع.

وفي رن المسح #1: الشاشة في اللقطة كانت **الخانات فاضية** — يعني الكتابة
ماروحتش للخانة أصلًا، والهارنس كان بيدوس «تسجيل الدخول» على خانات فاضية.
عشان كده الدالة هنا بتتأكد إن النص وصل فعلًا قبل ما تدوس.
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


def _edits():
    return [n for n in Q.dump_ui() if "EditText" in n["cls"]]


def _fill(node, value, label, masked=False, say=None):
    """يكتب في خانة ويتأكد إن النص وصل — بـ٣ طرق مختلفة قبل ما يستسلم."""
    def fields():
        return [n.get("text") or "" for n in _edits()]

    def arrived():
        got = fields()
        if masked:
            return any(g.strip() for g in got)
        return any(value[:8] in g for g in got)

    for attempt in range(1, 4):
        Q.sh("adb shell input tap %d %d" % (node["cx"], node["cy"]))
        time.sleep(0.9)
        Q.sh("adb shell input text '%s'" % value.replace(" ", "%s"))
        time.sleep(0.7)
        if arrived():
            if say:
                say("كتابة %s: وصلت (محاولة %d)" % (label, attempt))
            return True
        # طريقة تانية: input keyboard text (بتشتغل على API 30 لما input text مابيوصلش)
        Q.sh("adb shell input keyboard text '%s'" % value.replace(" ", "%s"))
        time.sleep(0.7)
        if arrived():
            if say:
                say("كتابة %s: وصلت بـinput keyboard (محاولة %d)" % (label, attempt))
            return True
        if say:
            say("كتابة %s: مادخلتش — الخانات دلوقتي %s"
                % (label, [g[:24] for g in fields()]))
        time.sleep(0.8)
    return False


def login_verified(email, password, tries=2, note=None):
    """دخول + تأكيد الشاشة + تأكيد إن الكتابة وصلت. note: دالة تسجيل اختيارية."""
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

        edits = [n for n in nodes if "EditText" in n["cls"]]
        email_node = next((n for n in edits if not n.get("pwd")), None) \
            or Q.find(nodes, "اسم المستخدم أو البريد")
        pwd_node = next((n for n in edits if n.get("pwd")), None)
        if pwd_node is None and len(edits) > 1:
            pwd_node = edits[1]
        if email_node is None or pwd_node is None:
            say("دخول: خانات الدخول مش في الشجرة (email=%s pwd=%s)"
                % (email_node is not None, pwd_node is not None))
            time.sleep(3)
            continue

        typed_mail = _fill(email_node, email, "الإيميل", say=say)
        typed_pwd = _fill(pwd_node, password, "الباسورد", masked=True, say=say)
        say("دخول: إيميل=%s باسورد=%s · تذكرني=%s"
            % (typed_mail, typed_pwd, "معلّم" if remember_me_on() else "مالقيتوش"))
        if not (typed_mail and typed_pwd):
            Q.sh("adb shell input keyevent 4")
            time.sleep(2)
            continue

        Q.hide_keyboard_soft()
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
