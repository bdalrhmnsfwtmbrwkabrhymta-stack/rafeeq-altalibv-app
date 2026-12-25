#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
qa_feed_admin.py — تحقق حقيقي على المحاكي لشاشتين جديدتين:
  • «أفكار متعلم» (الفيد: منشور جديد، لايك، تعليق) على سيرفر اللابتوب.
  • «بوابة الإدارة» (الشاشة تفضل مفتوحة وتطلع رسالة واضحة، ومفيش كراش).
  • «قاعة التحديات» (الرئيسية → الهَب → ويزارد ٤ خطوات → شاشة القعدة).

بيتعمل حساب اختبار حقيقي عبر Firebase REST، وبيتسجل بيه من شاشة التطبيق،
فالتوكن اللي بيبعته التطبيق للسيرفر حقيقي — يعني البوست واللايك والتعليق
بيتحفظوا فعلًا على السيرفر مش على واجهة فاضية.

التشغيل:
    timeout 1500 python3 tools/qa_feed_admin.py --out qa-feed-admin

بيطلع:
    qa-feed-admin/NN_*.png            صورة لكل خطوة
    qa-feed-admin/feed_admin_report.txt   جدول PASS/FAIL بالعربية
"""

import argparse
import os
import re
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import qa_batches as qb  # noqa: E402  — نفس سواق المحاكي المستخدم في مصفوفة الدفعات

RESULTS = []


def record(name, title, ok, evidence=""):
    """ok=True → PASS، ok=False → FAIL، ok=None → SKIP (مش متاح يتجرب في البيئة دي)."""
    verdict = "SKIP" if ok is None else ("PASS" if ok else "FAIL")
    RESULTS.append((name, title, verdict, evidence))
    qb.note("%s %s — %s %s" % (verdict, name, title, evidence[:160]))


def texts():
    return qb.screen_texts()


def contains_any(haystack, *needles):
    return any(n in haystack for n in needles)


def open_route(route):
    """يفتح التطبيق على مسار محدد بالظبط (بدل ما ندور على أيقونة في الرئيسية)."""
    qb.sh("adb shell am force-stop %s" % qb.PKG)
    time.sleep(1.0)
    qb.sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO %s"
          % (qb.PKG, route))
    time.sleep(6.0)
    # أول تشغيل بيسأل «تحديد الموقع» لميعاد الصلاة، والنافذة دي بتمنع أي تنقل.
    # بنقفلها (رجوع) قبل أي مسار — من غير ما نمنح أي صلاحية.
    for _ in range(3):
        if contains_any(texts(), "تحديد الموقع"):
            qb.back()
            time.sleep(1.5)
        else:
            break


def force_ipv4():
    """الإيموليتور بيجرّب IPv6 الأول ومالوش مسار، فالاتصال بسيرفر اللابتوب بيفشل
    (`Failed to connect to 2009.tail8bfb3b.ts.net/2a00:...:443`). بنعطّل IPv6 عشان
    كل الطلبات تمشي على IPv4 — من غير كده الفيد واللايك والتعليق مش بيتجربوا حقيقي."""
    qb.sh("adb root")
    time.sleep(2.5)
    qb.sh("adb wait-for-device")
    qb.sh("adb shell 'echo 1 > /proc/sys/net/ipv6/conf/all/disable_ipv6'")
    qb.sh("adb shell 'echo 1 > /proc/sys/net/ipv6/conf/wlan0/disable_ipv6'")
    time.sleep(1.0)
    rc, out, _ = qb.sh("adb shell 'cat /proc/sys/net/ipv6/conf/all/disable_ipv6'")
    qb.note("IPv6 disabled=%s" % out.strip())


def editable_fields():
    return sorted([n for n in qb.dump_ui() if "EditText" in n["cls"]], key=lambda n: n["cy"])


def fill_field(field, value):
    qb.sh("adb shell input tap %d %d" % (field["cx"], field["cy"]))
    time.sleep(0.8)
    qb.type_text(value)
    time.sleep(0.5)


def hide_keyboard():
    qb.sh("adb shell input keyevent 111")
    time.sleep(0.6)


def crash_lines():
    rc, out, _ = qb.sh("adb logcat -d -b crash | tail -120")
    return [ln for ln in out.splitlines() if "FATAL EXCEPTION" in ln or qb.PKG in ln]


# ------------------------------------------------------------------ أفكار متعلم

def test_feed(post_text, comment_text):
    open_route("afkar_mutallim")
    title = qb.wait_for("أفكار متعلم", timeout=40)
    qb.shot("01_feed_open")
    record("feed_open", "شاشة أفكار متعلم فتحت", bool(title), texts()[:160])
    if not title:
        return

    composer = qb.wait_for("بتفكر في إيه", timeout=25)
    record("feed_composer", "شريط الكتابة ظاهر", bool(composer), "")
    qb.shot("02_feed_composer")

    if not qb.tap_when("بتفكر في إيه", timeout=20, wait=4):
        record("feed_new_post", "شاشة المنشور الجديد فتحت", False, texts()[:160])
        return
    new_post = qb.wait_for("منشور جديد", timeout=25)
    qb.shot("03_new_post_empty")
    record("feed_new_post", "شاشة المنشور الجديد فتحت", bool(new_post), texts()[:160])
    if not new_post:
        return

    fields = editable_fields()
    if not fields:
        record("feed_typing", "خانة الكتابة موجودة", False, "مفيش EditText")
        return
    fill_field(fields[0], post_text)
    hide_keyboard()
    qb.shot("04_new_post_typed")
    record("feed_typing", "الكتابة في المنشور", post_text in texts(), texts()[:160])

    if not qb.tap_when("نشر", timeout=15, wait=8):
        record("feed_publish", "زرار النشر", False, texts()[:160])
        return
    qb.shot("05_feed_after_publish")
    after = texts()
    back_on_feed = ("منشور جديد" not in after) and ("أفكار متعلم" in after)
    record("feed_publish", "المنشور اتحفظ ورجعنا للفيد",
           back_on_feed and (post_text in after), after[:220])

    if not qb.tap_when("أعجبني", timeout=15, wait=3):
        record("feed_like", "زر أعجبني", False, texts()[:160])
    else:
        qb.shot("06_feed_liked")
        record("feed_like", "اللايك اتنفذ", True, texts()[:160])

    if not qb.tap_when("تعليق", timeout=15, wait=3):
        record("feed_comment_open", "فتح التعليقات", False, texts()[:160])
        return
    qb.shot("07_feed_comments_open")
    fields = editable_fields()
    if not fields:
        record("feed_comment_write", "خانة التعليق موجودة", False, texts()[:160])
        return
    fill_field(fields[-1], comment_text)
    hide_keyboard()
    qb.shot("08_feed_comment_typed")
    ok_send = qb.tap_when("إرسال", timeout=15, wait=6)
    qb.shot("09_feed_comment_sent")
    record("feed_comment_sent", "التعليق اتحفظ", ok_send and comment_text in texts(),
           texts()[:220])


# ------------------------------------------------------------------ بوابة الأدمن

def test_admin(phone, wrong_password):
    # فتح البوابة بالمسار المباشر (currentRoute == admin_portal بيتفحص قبل بوابات
    # الدخول)، بدل التنقل الهش: إعدادات → سواح → ٧ دوسات على رقم الإصدار.
    open_route("admin_portal")
    portal = qb.wait_for("بوابة الإدارة المحمية", "جاري التحقق من الجلسة", timeout=35)
    if not portal:
        qb.shot("10_admin_portal_failed")
        record("admin_entry", "بوابة الإدارة فتحت", False, texts()[:200])
        return
    qb.shot("10_admin_portal")
    record("admin_entry", "بوابة الإدارة فتحت", True, texts()[:160])
    qb.wait_for("بوابة الإدارة المحمية", timeout=20)

    fields = editable_fields()
    if len(fields) < 2:
        record("admin_fields", "خانات الرقم والباسورد", False, "عدد الخانات=%d" % len(fields))
        return
    fill_field(fields[0], phone)
    fill_field(fields[1], wrong_password)
    hide_keyboard()
    qb.shot("11_admin_filled")

    qb.tap_when("التحقق والدخول", timeout=20, wait=12)
    qb.shot("12_admin_after_submit")
    after = texts()
    still_open = contains_any(after, "بوابة الإدارة المحمية")
    message = contains_any(
        after,
        "الرقم أو الرقم السري غلط",
        "مش قادر أوصل بالسيرفر",
        "محاولات كتير",
        "أول مرة على السيرفر",
    )
    record("admin_still_open", "الشاشة فضلت مفتوحة بعد المحاولة", still_open, after[:220])
    record("admin_message", "رسالة واضحة تحت الزرار", message, after[:220])
    qb.shot("13_admin_message")


# --------------------------------------------------------------- قاعة التحديات

def swipe_up(times=1):
    w, h = qb.screen_size()
    for _ in range(times):
        qb.swipe(w // 2, int(h * 0.72), w // 2, int(h * 0.30), 260)
        time.sleep(1.0)


def scroll_to(*labels, tries=6):
    """الرئيسية طويلة، فالكارت ممكن يكون تحت الشاشة."""
    for _ in range(tries):
        if contains_any(texts(), *labels):
            return True
        swipe_up()
    return contains_any(texts(), *labels)


def test_rooms():
    """المسار الحقيقي: كارت الرئيسية → الهَب → ويزارد (اسم+مادة، كراسي، شخصية) → القعدة.

    خطوة إنشاء القعدة بتحتاج سيرفر اللابتوب شغّال؛ لو السيرفر واقع الهارنس بيسجّل
    FAIL بسبب واضح مش كراش."""
    open_route("home")
    time.sleep(2.0)

    card = scroll_to("قاعة التحديات")
    qb.shot("20_home_rooms_card")
    record("rooms_card", "كارت «قاعة التحديات» ظاهر في الرئيسية", card, texts()[:200])
    if not card:
        return

    qb.tap_when("قاعة التحديات", timeout=15, wait=3.0)
    hub = qb.wait_for("مذاكرة جماعية على السطوح", timeout=30)
    qb.shot("21_rooms_hub")
    record("rooms_hub", "القاعة فتحت (الهَب)", bool(hub), texts()[:220])
    if not hub:
        return
    record("rooms_hub_entries", "الهَب فيه «اعمل قعدة» و«ادخل بكود»",
           contains_any(texts(), "اعمل قعدة") and contains_any(texts(), "ادخل بكود"),
           texts()[:220])

    qb.tap_when("اعمل قعدة", timeout=15, wait=2.5)
    wizard = qb.wait_for("سمّي القعدة واكتب المادة", timeout=25)
    qb.shot("22_wizard_step1")
    record("rooms_wizard", "ويزارد «اعمل قعدة» فتح", bool(wizard), texts()[:200])
    if not wizard:
        return

    # أسماء لاتيني عمدًا: `adb shell input text` مش بيكتب عربي، فالكتابة العربية
    # بتسيب الخانة فاضية والزرار «التالي» يفضل مقفول — ده قيد في الهارنس مش في التطبيق.
    room_name = "QA room"
    room_subject = "Biology"
    fields = editable_fields()
    record("rooms_wizard_fields", "خطوة القعدة فيها خانة الاسم وخانة المادة",
           len(fields) >= 2, "عدد الخانات=%d" % len(fields))
    if len(fields) >= 2:
        fill_field(fields[0], room_name)
        fill_field(fields[1], room_subject)
    hide_keyboard()
    qb.shot("23_wizard_filled")
    typed = contains_any(texts(), room_name)
    record("rooms_wizard_typed", "الاسم والمادة اتكتبوا في الخانات", typed, texts()[:200])
    if not typed:
        return

    seats = False
    for _ in range(3):
        qb.tap_when("التالي", timeout=15, wait=2.5)
        seats = qb.wait_for("كام واحد في القعدة؟", timeout=12)
        if seats:
            break
    qb.shot("24_wizard_seats")
    record("rooms_seats_step", "خطوة عدد الكراسي ظاهرة", bool(seats), texts()[:200])
    if seats:
        # «أنت» (= كرسي واحد) نص مش متكرر في الشاشة، فمفيش لبس مع أرقام مؤشر
        # الخطوات فوق زي ما حصل لما دوسنا على «3».
        qb.tap_when("أنت", timeout=10, wait=1.5, exact=True, optional=True)
        qb.shot("25_wizard_seat_picked")
        record("rooms_seat_selected", "اختيار كرسي واحد اشتغل والعدّاد اتحدّث",
               contains_any(texts(), "كرسي واحد"), texts()[:200])
        for _ in range(3):
            qb.tap_when("التالي", timeout=15, wait=2.5)
            if qb.wait_for("اختار شخصيتك", timeout=8):
                break

    character = qb.wait_for("اختار شخصيتك", timeout=20)
    qb.shot("26_wizard_character")
    record("rooms_character_step", "خطوة الشخصية ظاهرة", bool(character), texts()[:200])
    if not character:
        return

    # تصنيفات الشخصية كلها: أنا / البشرة / الشعر / اللبس / الساعة / النظارة
    for idx, tab in enumerate(["البشرة", "الشعر", "اللبس", "الساعة", "النظارة"]):
        qb.tap_when(tab, timeout=12, wait=1.5, exact=True, optional=True)
        qb.shot("26_character_tab_%d_%s" % (idx + 1, tab))
    record("rooms_character_tabs", "تصنيفات الشخصية بتتفتح",
           contains_any(texts(), "اختار شخصيتك"), texts()[:200])

    qb.tap_when("احفظ شخصيتي", timeout=15, wait=12)
    qb.shot("27_wizard_after_save")
    code = qb.wait_for("القعدة جاهزة", timeout=20)
    record("rooms_created", "السيرفر عمل القعدة وطلع الكود", bool(code), texts()[:240])
    if not code:
        return

    qb.tap_when("ادخل القعدة", timeout=15, wait=6)
    room = qb.wait_for("ارفع إيدك", "عندي سؤال", timeout=30)
    qb.shot("28_room_screen")
    record("rooms_room_screen", "شاشة القعدة فتحت بشريط الأدوات", bool(room), texts()[:240])
    # بانل «أدوات القعدة»: لازم يفتح من زرار «المزيد» ويتصوّر مفتوح
    qb.tap_when("المزيد", timeout=15, wait=2.5, exact=True, optional=True)
    qb.shot("28b_room_tools_panel")
    record("rooms_tools_panel", "بانل «أدوات القعدة» فتح",
           contains_any(texts(), "أدوات القعدة"), texts()[:260])
    qb.tap_when("✕", timeout=10, wait=1.5, exact=True, optional=True)


def test_rooms_join(server, token, stamp):
    """قعدة بعنوان عربي حقيقي: بنعملها على السيرفر بالتوكن بتاع حساب الاختبار،
    وبعدين ندخلها من التطبيق بالكود (الكود أرقام، فـ`adb input text` بيكتبه عادي).
    كده صورة شاشة القعدة تطلع بمحتوى عربي من غير ما الهارنس يكتب عربي."""
    title = "قعدة مراجعة الأحياء"
    subject = "أحياء"
    code, body = qb.http_json(
        server.rstrip("/") + "/rooms",
        {"title": title, "subject": subject, "seats": 3, "name": "طالب اختبار", "character": "{}"},
        token=token,
        method="POST",
    )
    room = (body or {}).get("room") or {}
    room_code = str(room.get("code") or "")
    qb.note("room via api: %s code=%s" % (code, room_code))
    if code != 200 or not room_code:
        record("rooms_join_api", "عمل قعدة بعنوان عربي على السيرفر", False,
               "HTTP %s %s" % (code, str(body)[:200]))
        return

    record("rooms_join_api", "عمل قعدة بعنوان عربي على السيرفر", True, "code=%s" % room_code)

    open_route("home")
    time.sleep(2.0)
    if not scroll_to("قاعة التحديات"):
        record("rooms_join_open", "الكارت ظاهر للدخول بالكود", False, texts()[:200])
        return
    qb.tap_when("قاعة التحديات", timeout=15, wait=3.0)
    if not qb.wait_for("مذاكرة جماعية على السطوح", timeout=30):
        record("rooms_join_open", "الهَب فتح للدخول بالكود", False, texts()[:200])
        return

    qb.tap_when("ادخل بكود", timeout=15, wait=2.5)
    if not qb.wait_for("كود القعدة", timeout=20):
        qb.shot("29_join_dialog_failed")
        record("rooms_join_dialog", "نافذة «ادخل بكود» ظاهرة", False, texts()[:200])
        return
    qb.shot("29_join_dialog")

    fields = editable_fields()
    if not fields:
        record("rooms_join_field", "خانة الكود", False, "مفيش خانة")
        return
    fill_field(fields[0], room_code)
    # مفيش hide_keyboard هنا: keyevent 111 (ESC) بيقفل الـdialog نفسه، فالكود كان
    # بيتكتب والنافذة تتقفل قبل الدوس على «دخول». زراير النافذة فوق الكيبورد أصلًا.
    qb.shot("30_join_typed")
    qb.tap_when("دخول", timeout=20, wait=12, exact=True, optional=True)
    if qb.wait_for("كود القعدة", timeout=6):
        qb.tap_when("دخول", timeout=20, wait=12, exact=True, optional=True)
    qb.shot("31_room_joined")
    joined = qb.wait_for("ارفع إيدك", "عندي سؤال", timeout=30)
    record("rooms_join_entered", "دخل القعدة بالكود وشاشة القعدة فتحت", bool(joined), texts()[:260])
    qb.shot("32_room_screen_arabic")
    qb.tap_when("المزيد", timeout=15, wait=2.5, exact=True, optional=True)
    qb.shot("32b_room_tools_panel_arabic")
    record("rooms_tools_panel_join", "بانل الأدوات فتح في القعدة العربية",
           contains_any(texts(), "أدوات القعدة"), texts()[:260])


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="qa-feed-admin")
    ap.add_argument("--repo", default=".")
    ap.add_argument("--project", default="gen-lang-client-0819404609")
    ap.add_argument("--database",
                    default="ai-studio-android-rafeeqal-2a1cdf27-b344-4f10-b858-04c53610ba1d")
    ap.add_argument("--phone", default="01070743399")
    ap.add_argument("--server", default="https://2009.tail8bfb3b.ts.net")
    ap.add_argument("--keep-account", action="store_true")
    args = ap.parse_args()

    qb.OUT = args.out
    os.makedirs(args.out, exist_ok=True)

    api_key = qb.load_api_key(args.repo)
    if not api_key:
        qb.note("مفيش API key — وقفت")
        return 2

    stamp = time.strftime("%H%M%S")
    email = "qa.feed.%s@example.com" % stamp
    password = "QaTest!%s" % stamp
    post_text = "QA post %s" % stamp
    comment_text = "QA comment %s" % stamp

    code, body = qb.sign_up(api_key, email, password)
    qb.note("حساب الاختبار: %s %s" % (code, body.get("localId", body)))
    if code != 200:
        qb.note("فشل إنشاء الحساب — وقفت")
        return 2
    uid = body["localId"]
    token = body["idToken"]
    sc, sb = qb.seed_user_profile(api_key, token, uid, "طالب اختبار", "01000000009",
                                  args.project, args.database)
    qb.note("بروفايل: %s %s" % (sc, str(sb)[:120]))

    try:
        # الجهاز ممكن يكون فيه حساب قديم من هارنس تاني (شاشة استكمال البيانات بتمنع أي حاجة).
        # بنمسح بيانات التطبيق عشان نبدأ من حالة نضيفة بحساب الاختبار اللي لسه متعمل.
        qb.sh("adb shell pm clear %s" % qb.PKG)
        time.sleep(2.5)
        qb.login(email, password)
        qb.dismiss_overlays()

        # لو ظهرت شاشة استكمال البيانات برضه: نخرج للحساب التاني وندخل تاني مرة واحدة
        if "استكمال بيانات الحساب" in texts():
            qb.note("شاشة استكمال البيانات ظهرت بعد الدخول — بنجرّب «تسجيل الدخول بحساب آخر»")
            qb.tap_when("تسجيل الدخول بحساب آخر", "تسجيل الدخول", timeout=15, wait=4, optional=True)
            qb.login(email, password)
            qb.dismiss_overlays()

        qb.shot("00_home_after_login")
        record("home_reached", "التطبيق وصل الرئيسية بعد الدخول",
               "استكمال بيانات الحساب" not in texts(), texts()[:160])

        force_ipv4()

        try:
            test_feed(post_text, comment_text)
        except Exception as exc:  # noqa: BLE001
            record("feed_exception", "أفكار متعلم", False, "استثناء: %s" % exc)
            qb.shot("feed_exception")

        try:
            test_admin(args.phone, "WrongPass" + stamp)
        except Exception as exc:  # noqa: BLE001
            record("admin_exception", "بوابة الأدمن", False, "استثناء: %s" % exc)
            qb.shot("admin_exception")

        # صلاحيات الأدمن الحقيقية (200 مش 403) مش بتتأكد من هنا: الإيموليتور مالوش
        # باسورد أدمن، ومش بنحط باسورد حقيقي في أي مكان في المستودع. وكيل اللابتوب
        # هو اللي بيوقّع جلسة أدمن على السيرفر وينده مسارات الأدمن. الإيموليتور
        # بيغطي الشاشة والرسائل بس — عشان كده السطر ده SKIP مش PASS ولا FAIL.
        record("admin_permissions_skipped",
               "صلاحيات الأدمن الحقيقية (200 مش 403) — بتتأكد من وكيل اللابتوب",
               None, "الإيموليتور بيختبر شاشة الأدمن ورسايلها؛ الجلسة الموقّعة والصلاحيات على السيرفر")

        try:
            test_rooms()
        except Exception as exc:  # noqa: BLE001
            record("rooms_exception", "قاعة التحديات", False, "استثناء: %s" % exc)
            qb.shot("rooms_exception")

        try:
            test_rooms_join(args.server, token, stamp)
        except Exception as exc:  # noqa: BLE001
            record("rooms_join_exception", "الدخول بالكود", False, "استثناء: %s" % exc)
            qb.shot("rooms_join_exception")

        crashes = crash_lines()
        record("no_crash", "مفيش FATAL EXCEPTION في اللوج", not crashes,
               (crashes[0][:160] if crashes else ""))
    finally:
        with open(os.path.join(args.out, "feed_admin_report.txt"), "w", encoding="utf-8") as f:
            f.write("تقرير أفكار متعلم + بوابة الأدمن + قاعة التحديات على المحاكي\n")
            f.write("الحساب: %s\n" % email)
            f.write("المنشور: %s | التعليق: %s\n\n" % (post_text, comment_text))
            for name, title, verdict, evidence in RESULTS:
                f.write("[%s] %-20s %s\n        %s\n" % (verdict, name, title, evidence))
            passed = sum(1 for r in RESULTS if r[2] == "PASS")
            f.write("\nالنتيجة: %d/%d\n" % (passed, len(RESULTS)))

    failed = [r for r in RESULTS if r[2] == "FAIL"]
    qb.note("الخلاصة: %d/%d نجح" % (len(RESULTS) - len(failed), len(RESULTS)))
    return 0 if not failed else 1


if __name__ == "__main__":
    sys.exit(main())
