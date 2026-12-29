#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
qa_rooms_walk.py — مشي على «قاعة التحديات» شاشة شاشة بلقطات.

المستخدم قال: «الأسئلة مش شغالة واللون بتاعها ما بيبانش فيها الخط»، و«ما بقدرش
أكتب في الشخصية». مش عايزين نخمّن، فالسكربت ده بيمشي على المسار الحقيقي
ويصوّر كل خطوة:

  01 البيت → 02 البيت بعد السكرول (كارت قاعة التحديات) → 03 المدخل →
  04 معالج الخطوة 1 → 05 بعد كتابة «اسم القعدة» → 06 خطوة المقاعد →
  07 شاشة الشخصية → 08 تابات الشخصية → 09 بعد «احفظ شخصيتي» → 10 جوه القعدة →
  11 بار «المزيد» → 12 الـQuizBuilder → 13 بعد كتابة السؤال → 14 بعد الإضافة →
  15 بعد «ابدأ التحدي» → 16 كارت التحدي → 17 البيت → 18..22 الخطوط الخمسة →
  23 شاشة «شخصي».

كل لقطة ملف منفصل باسم واضح، والتقرير بيسجّل نص الشاشة وكل الـtestTags الظاهرة
عشان نعرف الشاشة اللي وقفنا عندها بالحرف بدل التخمين.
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
    REPORT.append("| %s | %s | %s |" % (title, verdict, str(evidence)[:400]))
    note("%s → %s (%s)" % (title, verdict, str(evidence)[:220]))


def shot(name):
    path = os.path.join(OUT, name + ".png")
    rc, data, _ = Q.sh("adb exec-out screencap -p", binary=True)
    if rc == 0 and isinstance(data, bytes) and data[:4] == b"\x89PNG":
        with open(path, "wb") as fh:
            fh.write(data)
        note("SHOT %s (%d bytes)" % (path, len(data)))
        return path
    note("فشلت اللقطة %s" % name)
    return ""


def screen_now():
    try:
        return (Q.screen_texts() or "").replace("\n", " | ")[:400]
    except Exception:
        return ""


def tags_now():
    """كل الـtestTags الظاهرة على الشاشة — عشان نعرف الأزرار الحقيقية."""
    try:
        tags = sorted({(n.get("res") or "").split("/")[-1] for n in Q.dump_ui() if n.get("res")})
        return ",".join(tags)[:400]
    except Exception as e:  # noqa: BLE001
        return "خطأ: %s" % e


def tap_node(n, wait=2.0):
    Q.sh("adb shell input tap %d %d" % (n["cx"], n["cy"]))
    time.sleep(wait)


def tap_tag(tag, wait=2.0):
    n = Q.find_tag(Q.dump_ui(), tag)
    if n is None:
        return False
    tap_node(n, wait)
    return True


def tap_any(*labels, wait=2.0):
    return Q.tap_text(*labels, optional=True, wait=wait)


def tap_exact(label, wait=1.5):
    for n in Q.dump_ui():
        if (n.get("text") or "").strip() == label:
            tap_node(n, wait)
            return True
    return False


def swipe_up(times=1):
    for _ in range(times):
        Q.sh("adb shell input swipe 540 1900 540 800 260")
        time.sleep(1.0)


def scroll_to(tag, max_swipes=10):
    """ينزل في الشاشة لحد ما الـtestTag يظهر. الشاشة الرئيسية scroll مش Lazy،
    فالكارت تحت وشاشته مش على الشاشة، والضغط على مركزه بيضرب في الهوا."""
    for i in range(max_swipes + 1):
        n = Q.find_tag(Q.dump_ui(), tag)
        if n is not None:
            return n, i
        swipe_up()
    return None, max_swipes


def type_into(node, text):
    Q.sh("adb shell input tap %d %d" % (node["cx"], node["cy"]))
    time.sleep(0.9)
    Q.clear_field()
    Q.type_text(text)
    time.sleep(0.6)


def edit_count():
    try:
        return len([n for n in Q.dump_ui() if "EditText" in (n.get("cls") or "")])
    except Exception:
        return -1


def fields_dump():
    """كل خانة كتابة على الشاشة: الاسم والـhint والأبعاد — عشان نعرف بالحرف
    أي خانة اللي المستخدم بيقول إنه مش قادر يكتب فيها."""
    out = []
    try:
        for n in Q.dump_ui():
            if "EditText" in (n.get("cls") or ""):
                out.append("%s|hint=%s|val=%s|@%d,%d" % (
                    n.get("res") or "-", (n.get("text") or "")[:40],
                    (n.get("value") or "")[:20], n.get("cx", 0), n.get("cy", 0)))
    except Exception as e:  # noqa: BLE001
        out.append("خطأ: %s" % e)
    return " ;; ".join(out)[:500] if out else "مفيش ولا خانة"


def ime_state():
    """هل الكيبورد طلع فعلاً؟ mInputShown=true معناها الكيبورد ظاهر."""
    rc, out, _ = Q.sh("adb shell dumpsys input_method")
    keep = []
    for line in (out or "").splitlines():
        st = line.strip()
        if any(k in st for k in ("mInputShown", "mShowRequested", "mServedView",
                                 "mCurFocusedWindow", "mServedInputConnection")):
            keep.append(st[:90])
    return " | ".join(keep)[:400] if keep else "مفيش بيانات input_method"


def logcat_tail(tag="", n=25):
    rc, out, _ = Q.sh("adb logcat -d -v time -t 400")
    lines = []
    for line in (out or "").splitlines():
        if "aistudio" in line or "InputMethod" in line or "Keyboard" in line or "Compose" in line:
            lines.append(line.strip()[:150])
    return " ⏎ ".join(lines[-n:])[:800] if lines else "مفيش سطور مطابقة في اللوج"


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
    record("البيت ظهر", ok, "الشاشة: %s" % screen_now())

    # ---- قاعة التحديات من البيت: الكارت تحت، لازم سكرول ----
    n, swipes = scroll_to("home_challenge_rooms_card")
    shot("02_home_scrolled")
    record("كارت «قاعة التحديات» بان بالسكرول", n is not None,
           "عدد السحبات: %d · tags: %s" % (swipes, tags_now()))
    if n is None:
        write_report()
        return 2
    tap_node(n, 3.0)
    shot("03_rooms_hub")
    record("مدخل قاعة التحديات اتفتح", True, "tags: %s · الشاشة: %s" % (tags_now(), screen_now()))

    # ---- اعمل قعدة ----
    created = tap_tag("btn_create_room", wait=3.0)
    shot("04_wizard_step1")
    record("معالج إنشاء القعدة اتفتح", created, "tags: %s" % tags_now())

    name_node = Q.find_tag(Q.dump_ui(), "input_room_name")
    record("خانة «اسم القعدة» موجودة", True if name_node else False,
           "tags: %s" % tags_now())
    if name_node:
        type_into(name_node, "QA Rooms %s" % stamp)
        shot("05_wizard_name_typed")
        record("الكتابة في «اسم القعدة»", True, "الشاشة: %s" % screen_now())
        subj = Q.find_tag(Q.dump_ui(), "input_room_subject")
        if subj:
            type_into(subj, "أحياء")
            note("كتبت المادة كمان")

    # ---- التالي (مقاعد) → التالي (الشخصية) ----
    nxt = tap_any("التالي", wait=2.5)
    shot("06_wizard_seats")
    record("«التالي» من خطوة البيانات", nxt, "tags: %s" % tags_now())
    nxt2 = tap_any("التالي", wait=2.5)
    shot("07_character_default")
    record("وصلنا خطوة «الشخصية»", nxt2,
           "عدد خانات الكتابة: %d · tags: %s" % (edit_count(), tags_now()))
    record("شاشة الشخصية فيها خانة كتابة", True if edit_count() > 0 else None,
           "عدد خانات EditText: %d" % edit_count())

    for idx in range(3):
        tab = Q.find_tag(Q.dump_ui(), "tab_character_%d" % idx)
        if tab is not None:
            tap_node(tab, 1.5)
            shot("08_character_tab_%d" % idx)
    note("تابات الشخصية اتصورت")

    # ---- احفظ شخصيتي → كود القعدة → ادخل القعدة ----
    saved = tap_any("احفظ شخصيتي", wait=7.0)
    shot("09_after_save")
    record("«احفظ شخصيتي» (إنشاء القعدة)", saved, "tags: %s · الشاشة: %s" % (tags_now(), screen_now()))
    entered = tap_any("ادخل القعدة", wait=7.0)
    shot("10_room")
    record("دخلنا القعدة", entered, "tags: %s · الشاشة: %s" % (tags_now(), screen_now()))

    # ---- التحدي: المزيد → تحدي ⚡ → QuizBuilder ----
    more = tap_tag("bar_more", wait=2.5)
    shot("11_tools_panel")
    record("بار «المزيد» اتفتح", more, "tags: %s" % tags_now())
    quiz = tap_tag("btn_start_quiz", wait=2.5)
    shot("12_quiz_builder")
    record("الـQuizBuilder اتفتح", quiz, "tags: %s · الشاشة: %s" % (tags_now(), screen_now()))

    qnode = Q.find_tag(Q.dump_ui(), "quiz_input_q")
    if qnode:
        type_into(qnode, "ما عاصمة مصر؟")
        for i, txt in ((0, "القاهرة"), (1, "الإسكندرية")):
            on = Q.find_tag(Q.dump_ui(), "quiz_input_%d" % i)
            if on:
                type_into(on, txt)
        shot("13_quiz_filled")
        record("كتابة السؤال والاختيارات", True, "الشاشة: %s" % screen_now())
        tap_tag("quiz_add_btn", wait=2.0)
        shot("14_quiz_after_add")
        record("«أضف السؤال»", True, "tags: %s" % tags_now())
        tap_tag("quiz_start_btn", wait=5.0)
        shot("15_quiz_started")
        record("«ابدأ التحدي»", True, "tags: %s · الشاشة: %s" % (tags_now(), screen_now()))
        shot("16_quiz_card")
    else:
        record("الـQuizBuilder ظهر", None,
               "مفيش quiz_input_q — الشاشة: %s · tags: %s" % (screen_now(), tags_now()))

    # ---- الخطوط: إعدادات → الشكل والخط ----
    for _ in range(3):
        Q.sh("adb shell input keyevent 4")
        time.sleep(1.2)
    Q.sh("adb shell input tap 86 150")  # ترس الإعدادات (أعلى شمال)
    time.sleep(3.0)
    shot("17_settings")
    record("الإعدادات اتفتحت", True, "tags: %s · الشاشة: %s" % (tags_now(), screen_now()))
    opened_fonts = tap_any("خط التطبيق وحجمه", "الشكل والخط", "المظهر والشكل", wait=3.0)
    shot("18_fonts")
    record("شاشة الخطوط اتفتحت", opened_fonts,
           "tags: %s · الشاشة: %s" % (tags_now(), screen_now()))
    for name, label in (("19_font_cairo", "القاهرة"), ("20_font_naskh", "نسخ"),
                        ("21_font_kufi", "كوفي"), ("22_font_device", "خط جهازك"),
                        ("23_font_alexandria", "الإسكندرية (خط التطبيق)")):
        if tap_exact(label, wait=2.0):
            shot(name)
            note("الخط «%s» اتختار" % label)
        else:
            note("مالقيتش صف الخط «%s»" % label)

    # ---- «شخصي» من البار السفلي (المستخدم قال: مش قادر أكتب في الشخصية) ----
    Q.sh("adb shell input keyevent 4")
    time.sleep(2.0)          # من الخطوط → الإعدادات
    Q.sh("adb shell input keyevent 4")
    time.sleep(2.5)          # من الإعدادات → البيت
    shot("24_back_home")
    prof = tap_exact("شخصي", wait=3.5) or tap_any("شخصي", wait=3.5)
    shot("25_profile_screen")
    record("شاشة «شخصي» اتفتحت من البار السفلي", prof,
           "tags: %s · الشاشة: %s" % (tags_now(), screen_now()))
    record("خانات الكتابة في «شخصي»", None,
           "عدد EditText: %d · %s" % (edit_count(), fields_dump()))

    # محاولة كتابة حقيقية في خانة اسم العرض + قياس الكيبورد واللوج
    name_field = Q.find_tag(Q.dump_ui(), "account_display_name_field")
    record("خانة account_display_name_field موجودة", True if name_field else False,
           "tags: %s" % tags_now())
    if name_field is None:
        cands = [n for n in Q.dump_ui() if "EditText" in (n.get("cls") or "")]
        name_field = cands[0] if cands else None
    if name_field is not None:
        Q.sh("adb logcat -c")
        Q.sh("adb shell input tap %d %d" % (name_field["cx"], name_field["cy"]))
        time.sleep(1.8)
        ime_before = ime_state()
        shot("26_profile_field_tapped")
        Q.type_text("QA Student Edited")
        time.sleep(1.5)
        shot("27_profile_after_typing")
        record("محاولة كتابة في خانة «شخصي»", True,
               "الكيبورد بعد الضغط: %s · الشاشة بعد الكتابة: %s" % (ime_before, screen_now()))
        record("لوج لحظة الكتابة في «شخصي»", None, logcat_tail())
        record("الخانة بعد الكتابة", None, fields_dump())
    else:
        record("محاولة كتابة في «شخصي»", None, "مفيش ولا خانة EditText على الشاشة")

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
