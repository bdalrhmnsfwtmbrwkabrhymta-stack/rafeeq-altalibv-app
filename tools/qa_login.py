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
    """يفضّي الخانة ويكتب — ويتأكد إن النص وصل فعلًا.

    الدرس من رن المسح #1: `input text` من غير تفريغ الخانة بيسيب نص قديم،
    والدوس على «تسجيل الدخول» بيبعت بيانات غلط. وكمان لازم نتأكد من الشجرة
    إن النص دخل قبل ما نكمّل.
    """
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
        # محاولة واحدة للتأكد إن الخانة اتاخدت: الخانة لازم تبقى focused قبل الكتابة.
        # قبل كده كنا بندوس وبنتأكد إن النص وصل بس — والدوسة كانت أحيانًا بتروح
        # لخانة تانية أو مش بتوصل، فالكتابة تروح في الفراغ.
        focus_now = _focused_edit()
        if say:
            say("تركيز %s: %s" % (label, "الخانة اتاخدت" if focus_now else "مش واخد التركيز"))
        if not focus_now:
            Q.sh("adb shell input tap %d %d" % (node["cx"], node["cy"]))
            time.sleep(0.8)
        Q.clear_field()
        Q.type_text(value)
        time.sleep(0.6)
        if arrived():
            if say:
                say("كتابة %s: وصلت (محاولة %d)" % (label, attempt))
            return True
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


def _focused_edit():
    """هل فيه خانة كتابة واخدة التركيز دلوقتي؟

    بنقرا الـXML بنفسنا بدل ما نعتمد على `dump_ui` في qa_batches — الملف ده
    (~١٠٦ كيلو) مش بيترفع من محرر الويب، فمش عايزين نغيّره عشان خاصية واحدة.
    """
    Q.sh("adb shell uiautomator dump /sdcard/qa_focus.xml")
    _rc, xml, _ = Q.sh("adb shell cat /sdcard/qa_focus.xml")
    if not xml or "<node" not in xml:
        return False
    for node in xml.split("<node")[1:]:
        tag = node[:1200]
        if "EditText" in tag and 'focused="true"' in tag:
            return True
    return False


PROFILE_SCREEN_TEXTS = ("استكمال بيانات الحساب",)


def _profile_screen_visible(timeout=15):
    """الشاشة لسه بترندر بعد الدخول — قراءة واحدة بترجع False وهي هتظهر.

    كانت dump واحد، فالهارنس كان بياخد قرار «مفيش شاشة استكمال» في أول ثانية
    وبعدين يمشي مسار مختلف — وده اللي خلّى رن ١٧ يقف على صورة واحدة.
    """
    deadline = time.time() + timeout
    while True:
        if Q.find(Q.dump_ui(), *PROFILE_SCREEN_TEXTS) is not None:
            return True
        if time.time() >= deadline:
            return False
        time.sleep(1.0)


def crash_logcat():
    """لو التطبيق وقع: السبب الحقيقي في AndroidRuntime."""
    _rc, out, _ = Q.sh("adb logcat -d -s AndroidRuntime:E | tail -40", timeout=60)
    return (out or "").strip()


def _by_tag(tag):
    """(nodes, node) لأول عنصر الـresource-id بتاعه فيه الـtestTag."""
    nodes = Q.dump_ui()
    for n in nodes:
        if tag in (n.get("res") or ""):
            return nodes, n
    return nodes, None


def tap_tag(tag, wait=1.5):
    nodes, n = _by_tag(tag)
    if n is None:
        return False
    pt = Q.tap_point_of(nodes, n)
    if pt:
        Q.sh("adb shell input tap %d %d" % (pt[0], pt[1]))
        time.sleep(wait)
        return True
    return False


def skip_tour(rounds=12, say=None, shot=None):
    """جولة البطاقات الـ٧ بعد الإعداد وقبل الرئيسية — لازم تتخطى.

    الـtestTags اللي الباني بيحطها: app_tour · app_tour_skip · app_tour_next ·
    app_tour_image_<i>. لو الجولة ظهرت والهارنس ماداسش «تخطي»، الرئيسية مش
    هتظهر والشاشة كلها هتتحسب فشل وهي سليمة.
    """
    say = say or (lambda *a: None)
    for i in range(rounds):
        # الجولة بتترسم **فوق** الرئيسية، ونصوص الرئيسية بتفضل موجودة في الشجرة.
        # فلو بدأنا بسؤال «الرئيسية ظاهرة؟» بنرجع True والجولة لسه فوق الشاشة —
        # وده اللي خلّى صورة home تطلع كارت جولة في رن ٢٦ و٣١.
        nodes, n = _by_tag("app_tour")
        if n is None:
            return Q.wait_for(*HOME_TEXTS, timeout=1) is not None
        # صورة الجولة **قبل** التخطي — الدليل إنها ظهرت فعلًا.
        if shot is not None and i == 0:
            try:
                shot("first_run_tour")
            except Exception:  # noqa: BLE001
                pass
        if tap_tag("app_tour_skip", wait=2.0):
            say("الجولة: اتخطّت عند البطاقة %d" % (i + 1))
            time.sleep(1.5)
            if Q.wait_for(*HOME_TEXTS, timeout=8) is not None:
                say("الجولة: اتخطّت والرئيسية ظهرت")
                return True
            continue
        if tap_tag("app_tour_next", wait=1.2):
            say("الجولة: «التالي» بدل «تخطي» (بطاقة %d)" % (i + 1))
            continue
        break
    ok = Q.wait_for(*HOME_TEXTS, timeout=10) is not None
    say("الجولة: تخطّي %s" % ("نجح" if ok else "فشل — الرئيسية مش ظاهرة"))
    return ok


def complete_profile_by_coords(say=None):
    """شاشة «استكمال بيانات الحساب»: خاناتها مش EditText في شجرة uiautomator.

    النسخة الأولى كانت بتدوس على نسب ثابتة من طول الشاشة (٠٫٣٢٥ / ٠٫٤٧٩ /
    ٠٫٧١٣) مأخوذة من لقطة ٧٢٠×١٦٠٠. على بروفايل Nexus 5X (١٠٨٠×١٩٢٠) الحقول
    أطرف من كده بكتير، فالضغطات كانت بتقع فوق الخانة — والنتيجة في رن ١١:
    «شاشة استكمال البيانات ما اتعدهتش» والتطبيق واقف عليها ١٣ صورة.

    دلوقتي: العنوان «الاسم» و«رقم الموبايل» **موجودين في الشجرة** كنصوص (شوف
    اللوج: الخانات: [('الاسم', False), ('رقم الموبايل', False)]). فبندوس على
    مركز النص نفسه — وهو جوه الصندوق — بدل أي رقم ثابت. والنسب القديمة بقت
    احتياطي بس.
    """
    if not _profile_screen_visible():
        return False

    def say_(m):
        if say:
            say(m)

    w, h = Q.screen_size()
    say_("استكمال البيانات: الشاشة ظاهرة على %dx%d — بكتب من الشجرة" % (w, h))

    def has_exact(value):
        """الخانة فيها القيمة بالظبط؟ (مش prefix — «01000000099yyvv» مش مطابقة)"""
        return any((n.get("text") or "").strip() == value for n in Q.dump_ui())

    def fill(label, value, tries=3):
        """بيكتب ويتحقق من اللي اتكتب فعلًا. رن ١٢: الخانة طلعت
        «01000000099yyvv» — الكتابة اتلخبطت والفحص كمّل كأنها نجحت."""
        for attempt in range(1, tries + 1):
            nodes = Q.dump_ui()
            node = Q.find(nodes, label)
            if node is None or not Q.is_real(node):
                say_("استكمال البيانات: مالقيتش «%s» في الشجرة" % label)
                return False
            pt = Q.tap_point_of(nodes, node)
            if not pt:
                return False
            Q.sh("adb shell input tap %d %d" % (pt[0], pt[1]))
            time.sleep(1.0)
            Q.clear_field()
            Q.type_text(value)
            time.sleep(1.0)
            if has_exact(value):
                say_("استكمال البيانات: %s اتكتب صح (محاولة %d)" % (label, attempt))
                return True
            got = [t for t in (Q.screen_texts() or "").split("|") if t.strip()][:6]
            say_("استكمال البيانات: %s اتكتب غلط — %s (محاولة %d)"
                 % (label, " / ".join(got)[:80], attempt))
        return False

    got_name = fill("الاسم", "QA Student")
    # الموبايل بقى اختياري (باتش ٠١٨): الشاشة بتقبل اسم + صف من غيره.
    # بنكتبه بس لو الخانة موجودة، وغيابه مش فشل.
    has_phone = Q.find(Q.dump_ui(), "رقم الموبايل") is not None
    got_phone = fill("رقم الموبايل", "01000000099") if has_phone else True
    if not has_phone:
        say_("استكمال البيانات: مفيش خانة موبايل — اختياري، بنكمّل")

    # المرحلة الدراسية: الشاشة بتطلبها. من غير اختيارها «تأكيد والمتابعة»
    # بيرجع لنفس الشاشة (لوج رن ١٢: «لسه على الشاشة — التعليم الابتدائي |
    # التعليم الإعدادي | الثانوية العامة | …»). ده اللي كان بيوقّف كل حاجة.
    def pick(label, option, fallback):
        nodes = Q.dump_ui()
        node = Q.find(nodes, label)
        if node is None or not Q.is_real(node):
            say_("استكمال البيانات: مالقيتش «%s»" % label)
            return False
        pt = Q.tap_point_of(nodes, node)
        if pt:
            Q.sh("adb shell input tap %d %d" % (pt[0], pt[1]))
            time.sleep(1.5)
        if Q.tap_text(option, fallback, optional=True, wait=2.0):
            say_("استكمال البيانات: %s = %s" % (label, option))
            time.sleep(0.8)
            return True
        say_("استكمال البيانات: دوست %s بس مالقيتش «%s»" % (label, option))
        Q.back()
        time.sleep(0.8)
        return False

    pick("المرحلة الدراسية", "الثانوية العامة", "الثانوى العام")
    pick("الصف الدراسي", "الصف الثالث الثانوي", "الثالث الثانوي")

    # احتياطي: النسب القديمة، بس لو الشجرة ماساعدتش
    if not got_name:
        Q.sh("adb shell input tap %d %d" % (int(w * 0.5), int(h * 0.325)))
        time.sleep(1.0)
        Q.clear_field()
        Q.type_text("QA Student")
    if not got_phone and has_phone:
        Q.sh("adb shell input tap %d %d" % (int(w * 0.5), int(h * 0.479)))
        time.sleep(1.0)
        Q.clear_field()
        Q.type_text("01000000099")

    Q.hide_keyboard_soft()
    time.sleep(0.8)

    # الزرار بالنص، ولو مش موجود بالنسب
    if not Q.tap_text("تأكيد والمتابعة", "تأكيد", "متابعة", optional=True, wait=3.0):
        Q.sh("adb shell input tap %d %d" % (int(w * 0.5), int(h * 0.713)))
        time.sleep(3.0)

    skip_tour(say=say_)
    if Q.wait_for(*HOME_TEXTS, timeout=45) is not None:
        say_("استكمال البيانات: عدّت والرئيسية ظهرت")
        return True
    # محاولة تانية: يمكن الكيبورد لسه مفتوح ومغطي الزرار
    Q.hide_keyboard_soft()
    time.sleep(1.0)
    Q.tap_text("تأكيد والمتابعة", "تأكيد", optional=True, wait=3.0)
    skip_tour(say=say_)
    if Q.wait_for(*HOME_TEXTS, timeout=30) is not None:
        say_("استكمال البيانات: عدّت في المحاولة التانية")
        return True
    say_("استكمال البيانات: لسه على الشاشة — %s" % (Q.screen_texts() or "")[:160])
    return False


def auth_logcat():
    """آخر سطور لوج التطبيق عن الدخول — التطبيق بيسجّل السبب الحقيقي.

    FirebaseAuthRepository بيكتب `Email/Password sign-in failed` مع الاستثناء
    تحت تاج «Auth»، ودي أوضح حاجة تشرح ليه الدخول مارجعش.
    """
    _rc, out, _ = Q.sh("adb logcat -d -s Auth:* FirebaseAuth:* | tail -30", timeout=60)
    return (out or "").strip()


def _setup_advance():
    """يشيل شيتات أول تشغيل (تحديد الموقع / نظام إنذار) اللي بتغطي الرئيسية."""
    return Q.tap_text("تخطي الآن والمتابعة", "تحديد الموقع الآن", "تخطي", "لاحقًا",
                      "متابعة", "التالي", "تم", "Allow", "السماح", "أثناء الاستخدام",
                      optional=True, wait=2.0)


ASTRA_ADVANCE = ("كمّل", "كمل", "متابعة", "التالي", "تم", "حفظ", "ابدأ",
                 "يلا بينا", "تأكيد", "اختار", "اختر", "موافق", "دخول")


def _tap_first_tag(prefixes):
    """يدوس أول عنصر الـresource-id بتاعه فيه واحد من البادئات (شرائح الصف/المواد)."""
    nodes = Q.dump_ui()
    for n in nodes:
        rid = n.get("res") or ""
        if any(p in rid for p in prefixes) and Q.is_real(n):
            pt = Q.tap_point_of(nodes, n)
            if pt:
                Q.sh("adb shell input tap %d %d" % (pt[0], pt[1]))
                time.sleep(1.2)
                return True
    return False


def walk_astra(say=None, max_steps=14, shot=None):
    """أسترا: عدد الخطوات بيتغيّر (كان ١١، بقى ٣). بنمشي اللي نلاقيه.

    مفيش رقم خطوات ثابت: بنختار أول خيار متاح (صف/مواد/هدف)، وبندوس زرار
    التقدّم، ولو خطوة مالقيناش فيها زرار معروف بنسجّلها SKIP وبنكمّل —
    مش بنوقف الرن كله.
    """
    say = say or (lambda *a: None)
    skipped = []
    for i in range(max_steps):
        nodes = Q.dump_ui()
        if Q.find(nodes, *HOME_TEXTS):
            return "home", skipped
        if _by_tag("app_tour")[1] is not None:
            return "tour", skipped
        # صورة كل خطوة أسترا — دليل إن المستخدم الجديد عدّى من هنا.
        if shot is not None:
            try:
                shot("first_run_astra_%d" % (i + 1))
            except Exception:  # noqa: BLE001
                pass
        if _tap_first_tag(("app_grade", "grade_", "app_subject", "subject_",
                           "app_goal", "goal_")):
            say("أسترا: خطوة %d — اخترت أول خيار متاح" % (i + 1))
            continue
        if Q.tap_text(*ASTRA_ADVANCE, optional=True, wait=2.0):
            say("أسترا: خطوة %d — دوست زرار التقدّم" % (i + 1))
            continue
        if _setup_advance():
            say("أسترا: خطوة %d — اتشالت بشيت إعداد" % (i + 1))
            continue
        skipped.append("خطوة %d: مفيش زرار معروف" % (i + 1))
        say("أسترا: خطوة %d — مفيش زرار معروف، SKIP وبنكمّل" % (i + 1))
        Q.sh("adb shell input swipe 540 1600 540 700 300")
        time.sleep(1.2)
    return "unknown", skipped


def walk_setup(timeout=45, say=None):
    """بعد الدخول التطبيق بيعرض خطوات إعداد لمرة واحدة؛ بنمشيها ونشوف الرئيسية.

    من غير دي، الدخول بينجح والفحص بيقول فاشل لأن الشيت واقف فوق الرئيسية.
    """
    deadline = time.time() + timeout
    while time.time() < deadline:
        nodes = Q.dump_ui()
        if Q.find(nodes, *HOME_TEXTS):
            return True
        # الجولة ممكن تظهر في أي لحظة بعد الإعداد — نتخطاها بدل ما نستنى للأبد.
        if _by_tag("app_tour")[1] is not None:
            if say:
                say("دخول: جولة البطاقات ظهرت — بتتخطى")
            skip_tour(say=say)
            continue
        if Q.find(nodes, "تحديد الموقع", "نظام إنذار ذكي", "تثبيت الإشعارات",
                  "إذن جدولة التنبيهات", "Allow", "أثناء الاستخدام"):
            if say:
                say("دخول: شيت إعداد واقف — بشيله")
            if not _setup_advance():
                Q.back()
            time.sleep(1.5)
            continue
        time.sleep(1.2)
    return False


def login_verified(email, password, tries=3, note=None):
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
        email_node = Q.find(nodes, "اسم المستخدم أو البريد") \
            or next((n for n in edits if not n.get("pwd")), None)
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

        Q.sh("adb logcat -c")
        Q.hide_keyboard_soft()
        time.sleep(0.6)
        Q.tap_text("تسجيل الدخول", wait=3)
        # اللي التطبيق بيقوله بعد الدوس — الخطأ لو موجود بيظهر هنا
        time.sleep(3.5)
        say("دخول: بعد الدوس — %s" % (" | ".join(
            (t or "") for t in (Q.screen_texts() or "").split("|") if t)[:200]))
        # المسارين بيعدّوا من نفس الدالة — مفيش «مسار جديد» و«مسار قديم».
        if _profile_screen_visible(timeout=15):
            say("دخول: شاشة استكمال البيانات ظاهرة — بكمّلها بالإحداثيات")
            complete_profile_by_coords(say=say)
        else:
            say("دخول: مفيش شاشة استكمال — بنكمّل للإعداد")
        if walk_setup(timeout=40, say=say):
            say("دخول: الرئيسية ظهرت (محاولة %d)" % attempt)
            Q.CURRENT_EMAIL[0] = email
            return True
        say("دخول: مارجعش للرئيسية (محاولة %d) — الشاشة: %s · لوج: %s · كراش: %s"
            % (attempt, (Q.screen_texts() or "")[:160], auth_logcat()[-600:], crash_logcat()[-400:]))
        time.sleep(2)
    return False
