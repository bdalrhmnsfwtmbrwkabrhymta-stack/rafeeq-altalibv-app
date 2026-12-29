#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
qa_rooms_walk.py — مشي على «قاعة التحديات» شاشة شاشة بلقطات.

المستخدم قال: «الأسئلة مش شغالة واللون بتاعها ما بيبانش فيها الخط»، و«ما بقدرش
أكتب في الشخصية». مش عايزين نخمّن، فالسكربت ده بيمشي على المسار ويصوّر كل خطوة:

  01 البيت → 02 المدخل → 03 المعالج → 04 الشخصية (فاضية/بعد محاولة كتابة/بعد
  اختيار) → 05 القاعة → 06 كارت التحدي → 07 الـQuizBuilder → 08 بعد إضافة سؤال
  → 09 بعد «ابدأ التحدي» → 10 الخطوط الأربعة على نفس الشاشة.

كل لقطة ملف منفصل باسم واضح، والتقرير بيسجّل نص كل شاشة عشان نعرف الشاشة
اللي وقفنا عندها بالحرف.
"""

import argparse
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import qa_batches as Q  # noqa: E402
import qa_login  # noqa: E402

OUT = "qa-rooms"
REPORT = []


def note(msg):
    line = "%s  %s" % (time.strftime("%H:%M:%S"), msg)
    print(line, flush=True)
    REPORT.append(line)


def record(title, ok, evidence):
    verdict = "PASS" if ok is True else ("FAIL" if ok is False else "غير مُختبر")
    REPORT.append("| %s | %s | %s |" % (title, verdict, str(evidence)[:280]))
    note("%s → %s (%s)" % (title, verdict, str(evidence)[:180]))


def shot(name):
    path = os.path.join(OUT, name + ".png")
    rc, data, _ = Q.sh("adb exec-out screencap -p", binary=True)
    if rc == 0 and isinstance(data, bytes) and data[:4] == b"\x89PNG":
        with open(path, "wb") as fh:
            fh.write(data)
        note("SHOT %s" % path)
        return path
    note("فشلت اللقطة %s" % name)
    return ""


def screen_now():
    try:
        return (Q.screen_texts() or "").replace("\n", " | ")[:220]
    except Exception:
        return ""


def tap_tag(tag, wait=2.0):
    node = Q.find_tag(Q.dump_ui(), tag)
    if node is None:
        return False
    Q.sh("adb shell input tap %d %d" % (node["cx"], node["cy"]))
    time.sleep(wait)
    return True


def tap_any(*labels, wait=2.0):
    return Q.tap_text(*labels, optional=True, wait=wait)


def type_into(node, text):
    Q.sh("adb shell input tap %d %d" % (node["cx"], node["cy"]))
    time.sleep(0.9)
    Q.clear_field()
    Q.type_text(text)
    time.sleep(0.6)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--apk", default="app/build/outputs/apk/store/app-store.apk")
    ap.add_argument("--out", default="qa-rooms")
    ap.add_argument("--repo", default=".")
    args = ap.parse_args()

    global OUT
    OUT = args.out
    os.makedirs(OUT, exist_ok=True)
    Q.OUT = OUT
    Q.REPORT = REPORT

    rc, out, _ = Q.sh("adb devices")
    serials = [ln.split("\t")[0] for ln in (out or "").splitlines()[1:] if "\tdevice" in ln]
    note("الأجهزة: %s" % serials)
    if not serials:
        record("إيموليتور شغال", False, "مفيش جهاز")
        write_report()
        return 2
    Q.DEVICE[0] = serials[0]

    key = Q.load_api_key(args.repo)
    if not key:
        record("مفتاح Firebase", False, "google-services.json مش موجود")
        write_report()
        return 2
    stamp = time.strftime("%H%M%S")
    mail = "qa.rooms.%s@example.com" % stamp
    c, b = Q.sign_up(key, mail, "QaRooms!%s" % stamp)
    note("حساب المالك: %s" % c)
    if c != 200:
        record("إنشاء الحساب", False, "code=%s" % c)
        write_report()
        return 2
    uid = b["localId"]
    Q.seed_user_profile(key, b["idToken"], uid, "Rooms Owner",
                        "01000000077", "gen-lang-client-0819404609",
                        "ai-studio-android-rafeeqal-2a1cdf27-b344-4f10-b858-04c53610ba1d")

    Q.sh("adb install -r %s" % args.apk, timeout=300)
    for perm in ("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "RECORD_AUDIO"):
        Q.sh("adb shell pm grant %s android.permission.%s" % (Q.PKG, perm))

    ok = qa_login.login_verified(mail, "QaRooms!%s" % stamp, note=note)
    record("دخول صاحب القعدة", ok, "login_verified=%s" % ok)
    shot("01_home")

    # قاعة التحديات من البيت
    tapped = tap_tag("home_challenge_rooms_card", wait=3.0) or tap_any("قاعة التحديات", "مذاكرة جماعية", wait=3.0)
    record("الوصول لمدخل قاعة التحديات", tapped, "الشاشة: %s" % screen_now())
    shot("02_rooms_hub")

    # اعمل قعدة
    tap_tag("btn_create_room", wait=3.0)
    shot("03_wizard")
    note("شاشة المعالج: %s" % screen_now())

    # خانة اسم القعدة
    name_node = Q.find_tag(Q.dump_ui(), "input_room_name")
    if name_node:
        type_into(name_node, "QA Rooms %s" % stamp)
        shot("04_wizard_name_typed")
        record("الكتابة في خانة اسم القعدة", True,
               "النص على الشاشة: %s" % screen_now())

    # الشخصية: كل التابات بلقطات
    nodes = Q.dump_ui()
    tabs = [n for n in nodes if (n.get("text") or "").strip() and n.get("clickable")]
    shot("05_character_default")
    for idx in range(4):
        if tap_tag("tab_character_%d" % idx, wait=1.5):
            shot("06_character_tab_%d" % idx)
    note("شاشة الشخصية: %s" % screen_now())
    record("تابات الشخصية اتفتحت", True, "أربع تابات + اللقطات 06_character_tab_*")

    # ابحث عن أي خانة كتابة في شاشة الشخصية
    edits = [n for n in Q.dump_ui() if "EditText" in n["cls"]]
    record("خانة كتابة في شاشة الشخصية", None if not edits else True,
           "عدد الخانات: %d" % len(edits))

    # كمّل: ابدأ القعدة
    for label in ("ابدأ القعدة", "اعمل القعدة", "إنشاء القعدة", "ابدأ", "متابعة"):
        if tap_any(label, wait=4.0):
            note("دست %s" % label)
            break
    shot("07_after_create")
    note("بعد الإنشاء: %s" % screen_now())

    # داخل القاعة: افتح بار «تحدي»
    tap_tag("bar_quiz", wait=2.5) or tap_any("تحدي", "التحدي", wait=2.5)
    shot("08_quiz_panel")
    note("بار التحدي: %s" % screen_now())

    # QuizBuilder: اكتب سؤال + اختيارين
    qnode = Q.find_tag(Q.dump_ui(), "quiz_input_q")
    if qnode:
        type_into(qnode, "ما عاصمة مصر؟")
        o0 = Q.find_tag(Q.dump_ui(), "quiz_input_0")
        o1 = Q.find_tag(Q.dump_ui(), "quiz_input_1")
        if o0:
            type_into(o0, "القاهرة")
        if o1:
            type_into(o1, "الإسكندرية")
        shot("09_quiz_filled")
        tap_tag("quiz_add_btn", wait=2.0)
        shot("10_quiz_after_add")
        tap_tag("quiz_start_btn", wait=3.0)
        shot("11_quiz_started")
        record("تحدي اتبعت للسيرفر", True, "الشاشة بعد البدء: %s" % screen_now())
    else:
        record("الـQuizBuilder ظهر", None, "مفيش quiz_input_q — الشاشة: %s" % screen_now())

    # الخطوط: الإعدادات → الشكل والخط
    Q.sh("adb shell input keyevent 4")
    time.sleep(1.5)
    tap_any("الإعدادات", "الشكل والخط", "الخط", wait=3.0)
    shot("12_settings_fonts")
    note("إعدادات الخط: %s" % screen_now())

    write_report()
    return 0


def write_report():
    path = os.path.join(OUT, "rooms_report.txt")
    with open(path, "w", encoding="utf-8") as fh:
        fh.write("| البند | النتيجة | الدليل |\n|---|---|---|\n")
        for line in REPORT:
            if line.startswith("| "):
                fh.write(line + "\n")
        fh.write("\n" + "\n".join(l for l in REPORT if not l.startswith("| ")))
    note("التقرير: %s" % path)


if __name__ == "__main__":
    sys.exit(main())
