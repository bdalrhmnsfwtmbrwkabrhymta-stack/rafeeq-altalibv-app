#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
qa_screens.py — يفتح كل وجهة في التطبيق على المحاكي، يصوّرها، ويسجّل حالتها.

بيروح لكل route عن طريق `am start --es NAVIGATE_TO <route>`
(MainActivity بتقرا الـextra ده وبتوجّه الشاشة)، وبعدها بيصوّر ويقرا شجرة
الـUI وبيدوّر على FATAL في اللوج.

بيطلع:
    screens/<route>.png        صورة لكل شاشة
    screens/screens_report.txt جدول: الشاشة / الحالة / ملاحظة
"""

import argparse
import os
import re
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import qa_batches as Q  # noqa: E402
import qa_login  # noqa: E402

ROUTES = [
    "home", "library", "shantaty", "lectures_section", "book_trainer", "games",
    "educational_games_hub", "plans", "tools", "account", "telegram_link", "irab",
    "calculator", "tasks", "home_challenges", "quests", "schedule",
    "study_schedule_ai", "pomodoro", "chemistry", "english_learning",
    "computer_learning", "courses", "flashcards", "notes", "whiteboard",
    "pdf_studio", "grade_selection", "prayer", "qibla", "afkar_mutallim",
    "dofaati", "study_tools", "study_timer", "study_inheritance", "study_irab",
    "study_dictionary", "study_scanner", "study_files", "study_translator",
    "study_gpa", "zakat", "god_names", "azkar", "quran", "quran_audio", "ai",
    "fahim_whiteboard", "copy", "dictionary", "numbers", "documents",
    "brain_games", "chess", "habits", "memory_book", "idea_vault",
    "image_ocr_summary", "addons", "notification_reliability_check",
    "app_diagnostics", "settings", "app_theme", "app_look", "app_sound",
    "app_widgets", "onboarding", "exam_simulator", "login", "register",
    "feedback", "subscription", "privacy",
]


# اللقطات: `Q.shot()` بقت بتكتب على الجهاز بـ`screencap -p /sdcard/qa_shot.png`
# وبعدين `adb pull`، وبتأكد وجود الملف وحجمه (>٥ ك.ب) قبل ما ترجّع مسار.
# السبب: `exec-out screencap` كان بيرجع 0 وبيانات ناقصة على `account` و
# `onboarding`، فالصف يتسجل OK من غير صورة (رن ٣٧–٣٩).
def open_route(route, wait=2.6):
    Q.sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO %s"
         % (Q.PKG, route))
    time.sleep(wait)


def texts():
    return [n["text"] for n in Q.dump_ui() if n["text"]]


def _tap_node(nodes, n, wait=1.5):
    pt = Q.tap_point_of(nodes, n)
    if not pt:
        return False
    Q.sh("adb shell input tap %d %d" % (pt[0], pt[1]))
    time.sleep(wait)
    return True


def grant_all_permissions():
    """كل الأذونات اللي شيت «نظام إنذار ذكي» بيطلبها، بلا دوس.

    رن ٣٥: الشيت ظهر فوق ١٠ شاشات، ودوسة «تخطي الآن والمتابعة» ما نفّذتش،
    والتطبيق راح على `com.android.settings/.fuelgauge.RequestIgnoreBatteryOpt`.
    بنمنح الأربعة من برّه (POST_NOTIFICATIONS، المنبّهات الدقيقة، البطارية،
    عدم الإزعاج) عشان الشيت ما يظهرش أصلًا.
    """
    Q.sh("adb shell pm grant %s android.permission.POST_NOTIFICATIONS" % Q.PKG)
    for op in ("SCHEDULE_EXACT_ALARM", "USE_EXACT_ALARM", "USE_FULL_SCREEN_INTENT"):
        Q.sh("adb shell appops set %s %s allow" % (Q.PKG, op))
    Q.sh("adb shell dumpsys deviceidle whitelist +%s" % Q.PKG)
    Q.sh("adb shell cmd notification allow_dnd %s" % Q.PKG)
    time.sleep(1.0)


# علامة متوقعة لكل مسار: الصف يبقى OK **بس** لو العلامة موجودة في نص الشاشة.
# اللي مش محدد له علامة بيتسجل بملاحظة NO-MARKER (مش OK أعمى) لحد ما نضيفه.
# شاشتان فشل تصويرهما ٤ رنات متتالية بسبب مشكلة في adb على الجهاز نفسه،
# واتفق إننا نقبلهم بنص الشاشة المقروء بدل ما نقفل البوابة.
ACCEPT_WITHOUT_FILE = {"account", "onboarding"}

EXPECTED = {
    "account": ('حسابي',),
    "afkar_mutallim": ('بتفكر في إيه يا أحمد محمود؟',),
    # الشيب بيتغيّر مع حالة الاتصال (متصل / يفكر / تعذر) ومع أسلوب الشرح،
    # فمينفعش يكون علامة. الثابت هو هيدر الشاشة: «<اسم المدرّس> • المساعد الذكي»
    # — وخدنا الجزء اللي بعده بس لأن الاسم قابل للتغيير من الإعدادات.
    "ai": ('• المساعد الذكي',),
    "app_diagnostics": ('زرار واحد بيفحص كل حاجة على الجهاز نفسه. لو حاجة واقفة، السطر بتاعها بيقول الرسالة والرقم بالظبط.',),
    "app_look": ('اختار الخلفية اللي تريح عينك',),
    "app_sound": ('للفيديو والملخص الصوتي والسبورة وفهيم',),
    "app_theme": ('التبديل بين الوضع الفاتح، الداكن، أو تلقائي النظام',),
    "app_widgets": ('اختار اللي يناسبك ودوس «ضيف» — هيتحط على شاشة موبايلك على طول.',),
    "azkar": ('أذكار الصباح والمساء',),
    "book_trainer": ('يتدرب عليه في الخلفية: يقراه ويقسمه دروس. بعدها تختار أي درس وتشغل عليه أي أداة',),
    "brain_games": ('🧠 تحدي ألغاز التفكير والفيزياء',),
    "chemistry": ('المساعد الذكي 🧠',),
    "chess": ('ضد البوتات والكمبيوتر 🤖',),
    "computer_learning": ('١٠ وحدات • ٤٧ درس • بالعامية',),
    "copy": ('تنسيق النصوص والتخلص من الفواصل المزعجة أوتوماتيكيًا',),
    "courses": ('الإنجليزي والكمبيوتر، درس ورا درس.',),
    "dictionary": ('ابحث عن كلمة إنجليزية أو عربية...',),
    "dofaati": ('جروب دفعتك: شات وتسجيلات وملفات كل مادة',),
    "english_learning": ('اضغط على «حدد مستواك» لتشخيص مستواك من الحروف حتى B2 ع',),
    "exam_simulator": ('ارفع ملف PDF لدرس أو فصل أو اكتب المواضيع، وهيطلعلك امتحان حقيقي متقسّم بالنوع مع نموذج إجابة ومخ',),
    "fahim_whiteboard": ('اكتب أي سؤال أو مسألة في الحقل بالأسفل، أو سجّل صوتك، أو ارفع ملف PDF',),
    "feedback": ('قول لنا المشكلة اللي قابلتك أو الفكرة اللي عندك، ورسالتك توصل للمطور.',),
    "flashcards": ('اختر مصدرك — صور صفحاتك أو ارفع PDF أو الصق النص — وسيب الب',),
    "games": ('العب بذكاء وتفوّق — كل الألعاب مخصّصة لمستواك',),
    "god_names": ('ابحث في أسماء الله الحسنى ومعانيها...',),
    "grade_selection": ('اختر مرحلتك وسنتك الدراسية لبدء التخصيص',),
    "habits": ('اختار عادة، ظبط أيامها ومعادها، وهي هتبقى مهمة متكررة في «يومي» — ومعاها تذكير.',),
    # «العب وذاكر» اختفت من الشاشة؛ الكارت الوردي بقى «تحدي نفسك» وجنبه
    # «مذاكرة جماعية». بنقبل أي واحد فيهم.
    "home_challenges": ('تحدي نفسك', 'مذاكرة جماعية'),
    "idea_vault": ('قيد التنفيذ',),
    "image_ocr_summary": ('تحويل أوراق الدروس والملازم لنصوص فورية قابلة للتعديل',),
    "lectures_section": ('سجل المحاضرة وفرغها واسمعلها تاني',),
    "library": ('مخصص لصفك: الصف الثالث الثانوي ✨',),
    "login": ('أهلًا بعودتك',),
    "memory_book": ('مكتبتك الدراسية والمستندات المعالجة',),
    "notes": ('الملاحظات وتسجيلات الدروس 🎙️',),
    "notification_reliability_check": ('تم اجتياز 6 من أصل 6 بنود أساسية لضمان عمل الأذان والمنبه بانتظام.',),
    "numbers": ('تعلم كتابة، نطق، وترجمة جميع الأرقام حتى مليون',),
    "onboarding": ('أهلًا بك في متعلم ✨',),
    "pomodoro": ('ميزة الخلفية والقفل الصارم: استمرار العد وقفل التطبيقات حتى مع قفل الهاتف أو إعادة تشغيله',),
    "prayer": ('المواقيت، الأذان، القبلة، الأذكار، والحفظ',),
    "privacy": ('تطبيق «متعلم» أداة مذاكرة لطلبة المدارس والجامع',),
    "qibla": ('مصر • تحديد تلقائي',),
    "quests": ('أحمد محمود',),
    "quran": ('٣٠ جزءًا مباركًا • ١١٤ سورة',),
    "quran_audio": ('استمع وحمّل السور والأجزاء بدون إنترنت',),
    "register": ('ابدأ رحلتك التعليمية مع متعلم',),
    "schedule": ('الجدول الدراسي',),
    "settings": ('الاسم · الموبايل · البريد',),
    "shantaty": ('0 م.ب على موبايلك',),
    "study_dictionary": ('ابحث بالإنجليزية أو العربية...',),
    "study_files": ('إدارة ومعالجة ملفات PDF والصور والباركود بسهولة',),
    "study_gpa": ('حساب المعدل التراكمي • تحويل الوحدات والثوابت',),
    "study_inheritance": ('حَاسِبَةُ الْمَوَارِيث',),
    "study_irab": ('الإِعْرَابُ الذَّكِيُّ',),
    "study_scanner": ('تحسين الصفحات • استخراج النص • تصدير PDF',),
    "study_schedule_ai": ('📚 موادك ومواعيد الامتحانات والتسليم',),
    "study_timer": ('تركيز متواصل مع إشعار حي في الخلفية',),
    "study_tools": ('٩ أدوات بتساعدك وانت بتذاكر • سريعة وتعمل بدون نت',),
    "study_translator": ('إنجليزي ⇄ عربي بمصطلحات المنهج والأكاديميا',),
    "subscription": ('المتاحة الآن للجميع',),
    "whiteboard": ('ارسم باللمس أو الماوس، غيّر الألوان والسُمك، أضف أشكالًا هندسية، أو ا',),
    "zakat": ('كيفية حساب الزكاة؟ (الشروط والنصاب)',),
}

# شاشات لو ظهرت في مسار تاني يبقى ده مش المسار المطلوب.
WRONG_SCREENS = {
    "login": ("أهلًا بعودتك", "سجّل الدخول للمتابعة"),
    "onboarding": ("أهلًا بك في متعلم",),
    # «azkar» كانت هنا ورجعت بره (2027-01-01): شاشة المواقيت فيها كارت بنفس
    # العنوان، فكانت بتتحسب «شاشة أذكار» غلط. علامات EXPECTED بتكفي.
}


def wrong_screen_for(route, text_list):
    """اسم الشاشة الغلط لو النص بتاع مسار تاني، وإلا None."""
    joined = " ".join(text_list)
    for other, marks in WRONG_SCREENS.items():
        if other == route:
            continue
        if any(m in joined for m in marks):
            return other
    return None


def screen_identity(route, text_list):
    """سبب اعتبار الشاشة غلط للمسار، وإلا None.

    القاعدة الأولى: **علامة المسار نفسه بتغلب**. كتير من الشاشات فيها نصوص
    مشتركة (شاشة المواقيت فيها كارت «أذكار الصباح والمساء» مثلًا)، فوجود نص
    شاشة تانية مش دليل على إننا في المكان الغلط طول ما علامة المسار موجودة.
    بعد كده: نص شاشة تانية معروفة (WRONG_SCREENS)، وإلا المسار له علامة
    ومفيش أي واحدة منها على الشاشة.
    """
    joined = " ".join(text_list)
    marks = EXPECTED.get(route)
    if marks and any(m in joined for m in marks):
        return None
    other = wrong_screen_for(route, text_list)
    if other:
        return "شاشة %s" % other
    if marks:
        return "مفيش علامة «%s»" % marks[0]
    return None


def grant_location(lat=30.0444, lon=31.2357):
    """إذن الموقع + إحداثية **قبل** ما التطبيق يفتح أول مرة.

    رن ٣٧: الإذن اتمنح بس `qibla` قال «موقعك الحالي Ukiah — الولايات المتحدة»،
    يعني `adb emu geo fix` ما وصلش والتطبيق ماسك موقع الإيموليتور الافتراضي.
    بنضبط الإحداثية بالطريقتين (geo fix + test provider) **قبل** تشغيل
    التطبيق، عشان أول موقع يقراه يكون مصر مش أمريكا.
    """
    Q.sh("adb shell settings put secure location_mode 3")
    for perm in ("android.permission.ACCESS_FINE_LOCATION",
                 "android.permission.ACCESS_COARSE_LOCATION"):
        Q.sh("adb shell pm grant %s %s" % (Q.PKG, perm))
    rc, out, err = Q.sh("adb emu geo fix %f %f" % (lon, lat))
    Q.note("geo fix rc=%s %s" % (rc, ((out or "") + (err or "")).strip()[:90]))
    for prov in ("gps", "network"):
        Q.sh("adb shell cmd location providers add-test-provider %s" % prov)
        Q.sh("adb shell cmd location providers set-test-provider-location %s "
             "--location %f,%f" % (prov, lat, lon))
    time.sleep(1.2)

def force_foreground(route=None, tries=3):
    """يرجّع التطبيق للمقدمة قبل اللقطة.

    رن ٣٣: التطبيق فتح **إعدادات النظام** (طلب صلاحية)، ومسار الإنقاذ كان
    بيستخدم `am start -n <pkg>/.MainActivity` — والكلاس الحقيقي هو
    `com.example.MainActivity` (زي open_route). فالـam start كان بيفشل في
    صمت، والتطبيق فضل ورا الإعدادات، والشاشات العشرة اللي بعده كلها طلعت
    app_not_foreground على شاشة الإعدادات. بنستخدم نفس كلاس open_route،
    وبنخرج من الإعدادات بـBACK، وبنعيد المحاولة ٣ مرات بثلاث طرق.
    """
    fg, line = in_foreground()
    for i in range(tries):
        if fg:
            return fg, line
        if "com.android.settings" in (line or ""):
            Q.sh("adb shell input keyevent 4")
            time.sleep(1.4)
            fg, line = in_foreground()
            if fg:
                return fg, line
        if i == 0 and route:
            Q.sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO %s"
                 % (Q.PKG, route))
        elif i == 1:
            Q.app_start()
        else:
            Q.sh("adb shell am start -n %s/com.example.MainActivity" % Q.PKG)
        time.sleep(2.4)
        fg, line = in_foreground()
    return fg, line


def dismiss_permission_dialogs(rounds=3):
    """دايالوجات الأذونات اللي التطبيق بيفتحها فوق نفسه.

    رن ٣١: لقطة login طلعت شيت «إنذار ذكي» وفوقه دايالوج إنجليزي من النظام
    («Let app always run in background? Deny / Allow»). dismiss_system_dialogs
    بيرجع بسرعة لأن التطبيق في المقدمة — والدايالوج بتاع التطبيق نفسه.
    """
    for _ in range(rounds):
        tapped = False
        for label in ("Allow", "Deny", "While using the app", "OK",
                      "السماح", "رفض", "أسمح", "لا أسمح", "موافق"):
            if Q.tap_text(label, optional=True, wait=0.6):
                tapped = True
                time.sleep(0.8)
                break
        if not tapped:
            break
    # بعض دايالوجات الأذونات بتحوّل لإعدادات النظام لما تدوس Allow — نرجع.
    fg, line = in_foreground()
    if not fg and "com.android.settings" in (line or ""):
        Q.sh("adb shell input keyevent 4")
        time.sleep(1.2)

def walk_rooms(rows):
    """القاعة: الهَب + الأربع خطوات + جوّه القاعة.

    المسار `challenge_rooms` بيفتح الهَب بس. المعالج والقاعة حالة داخلية في
    ChallengeRoomsHost مش routes، فبندخل بالدوس زي المستخدم — عشان الصورة
    تكون للشاشة الحقيقية مش لشاشة مقطوعة.
    """
    def snap(name):
        if STALL[0] is not None:
            Q.note("مش بصوّر %s — الهارنس واقف" % name)
            return False
        clean = clear_blockers()
        path = Q.shot("screen_" + name + ("" if clean else "_BAD"))
        post_ok, post_why = postprocess(path)
        same_text, same_img, streak = note_sig(name, path)
        shot_ok, shot_why = shot_status(path, same_text, same_img, streak)
        if not post_ok:
            shot_ok, shot_why = False, post_why
            if not post_ok:
                shot_ok, shot_why = False, post_why
        t = texts()
        note_txt = " | ".join(t[:5])[:140]
        if not clean:
            rows.append((name, "BAD", "شيت فوق الشاشة · " + note_txt))
        elif STALL[0] is not None:
            rows.append((name, "STALL", "الهارنس وقف · " + note_txt))
        elif not shot_ok:
            rows.append((name, "DUPLICATE", shot_why + " · " + note_txt))
        else:
            rows.append((name, "OK", note_txt))
        Q.note("شاشة %s → %s" % (name, rows[-1][1]))
        return STALL[0] is None

    open_route("challenge_rooms", wait=4.0)
    snap("rooms_hub")

    if not Q.tap_text("اعمل قعدة", wait=3.0):
        rows.append(("rooms_wizard", "NOT_OPEN", "مالقيتش زر «اعمل قعدة»"))
        return
    snap("rooms_wizard_1_name")

    nodes = Q.dump_ui()
    node = Q.find_tag(nodes, "input_room_name")
    if node is not None:
        _tap_node(nodes, node, 1.0)
        Q.type_text("QA Screens Room")
        time.sleep(1.0)
        snap("rooms_wizard_1_typed")
    Q.tap_text("التالي", wait=2.5)
    snap("rooms_wizard_2_seats")

    seat = Q.find_tag(Q.dump_ui(), "seat_2")
    if seat is not None:
        _tap_node(Q.dump_ui(), seat, 1.5)
    snap("rooms_wizard_2_selected")
    Q.tap_text("التالي", wait=2.5)
    snap("rooms_wizard_3_character")

    Q.tap_text("احفظ شخصيتي", wait=10.0)
    snap("rooms_wizard_4_code")
    Q.tap_text("ادخل القعدة", wait=8.0)
    time.sleep(6.0)
    snap("rooms_inside")

    # لوحة الشات: الشريط الرفيع بيفتح اللوحة
    Q.tap_text("الشات", wait=2.5, optional=True)
    snap("rooms_inside_chat")
    # رفع الإيد + التفاعلات — عشان تبان في الصورة مش في الكود
    Q.tap_text("ارفع إيدك", wait=2.0, optional=True)
    Q.tap_text("✋", "👏", "❤️", wait=1.5, optional=True)
    snap("rooms_inside_hand")


def _record(rows, name, path, ok_note=""):
    """يسجّل صف لصورة واحدة بنفس قواعد المشوار: postprocess + حكم القرص."""
    if not path:
        rows.append((name, "FAIL", "مفيش صورة" + (" · " + ok_note if ok_note else "")))
        return False
    post_ok, post_why = postprocess(path)
    if not post_ok:
        rows.append((name, "FAIL", post_why))
        Q.note("شاشة %s → FAIL %s" % (name, post_why))
        return False
    t = texts()
    rows.append((name, "OK", (" | ".join(t[:4])[:120]
                              + (" · " + ok_note if ok_note else ""))))
    Q.note("شاشة %s → OK %s" % (name, ok_note))
    return True


def walk_widget(rows):
    """ودجت «مهام النهارده» على الهوم سكرين (عيب ٦٧).

    المشوار بيفتح شاشات التطبيق بالـdeep link وبس — عمره ما خرج للهوم سكرين
    ولا ضاف ودجت، فالعيب ده كان من غير لقطة في ٦٥ رن. هنا: نفتح شاشة الودجت،
    نضيف ودجت «مهام النهارده» (تالت واحد في القايمة — تحت الطية)، نروح للهوم
    سكرين بـKEYCODE_HOME، نستنى اللانشر يحدّث الودجت، وبعدها نصوّر الهوم سكرين.
    """

    def _find_widget():
        """(nodes, node العنوان, node زر الإضافة) لودجت «مهام النهارده»."""
        nodes = Q.dump_ui()
        title = None
        for n in nodes:
            t = (n.get("text") or "")
            if "مهام النهارده" in t or "مهام اليوم" in t:
                title = n
                break
        if title is None:
            return nodes, None, None
        l, top, r, b = _bounds_of(title)
        if None in (l, top, r, b):
            return nodes, title, None
        ty = (top + b) // 2
        best = None
        for n in nodes:
            t = (n.get("text") or "")
            if "ضيف" not in t:
                continue
            nl, nt, nr, nb = _bounds_of(n)
            if None in (nl, nt, nr, nb):
                continue
            cy = (nt + nb) // 2
            # الزر بتاع نفس الودجت = أول «ضيف» تحت العنوان (الودجت تحت بعض).
            if cy > ty and (best is None or cy < best[0]):
                best = (cy, n)
        return nodes, title, (best[1] if best else None)

    open_route("app_widgets", wait=3.0)
    time.sleep(1.5)
    clear_blockers()
    nodes, title, add = _find_widget()
    # رن ٥٣: العنوان بان والزر فضل تحت الطية، فالدوس وقع على الكارت ومفيش
    # إضافة. بنسحب خطوات صغيرة (٤٠٠ بكسل) لحد ما **الزر** يبان، مش العنوان.
    for _ in range(6):
        if add is not None:
            break
        Q.sh("adb shell input swipe 540 1400 540 1000 300")
        time.sleep(1.2)
        nodes, title, add = _find_widget()
    if title is None:
        rows.append(("widget_tasks", "NO-WIDGET-CARD",
                     "شاشة الودجت مافيهاش كارت «مهام النهارده» — مفيش لقطة"))
        Q.note("ودجت: مفيش كارت «مهام النهارده» على شاشة الودجت")
        return False
    if add is not None:
        _tap_node(nodes, add, 2.5)
    else:
        Q.note("ودجت: مفيش زر «ضيف» تحت كارت «مهام النهارده» — بدوس على الكارت")
        _tap_node(nodes, title, 2.5)
    # دايالوج النظام: «إضافة الودجت للشاشة الرئيسية؟»
    Q.tap_text("إضافة", "Add", "أضف", "موافق", "تمام", "OK", wait=2.0, optional=True)
    time.sleep(2.0)
    Q.sh("adb shell input keyevent 3")     # 3 = KEYCODE_HOME
    time.sleep(3.5)                        # اللانشر بياخد وقت يحدّث الودجت
    home = " ".join(texts())
    added = ("مهام النهارده" in home) or ("مهام اليوم" in home)
    path = Q.shot("screen_widget_tasks")
    ok = _record(rows, "widget_tasks", path,
                 "هوم سكرين بعد إضافة الودجت" if added
                 else "هوم سكرين — الودجت ما بانش")
    if not added and rows:
        rows[-1] = ("widget_tasks", "NOT_ADDED",
                    "الودجت ما بانش على الهوم سكرين · " + rows[-1][2][:140])
        Q.note("ودجت: مفيش «مهام النهارده» على الهوم سكرين بعد الإضافة")
    return ok


def walk_pdf_tabs(rows):
    """استوديو PDF: شريط التصنيفات مسحوب لآخره (عيب ٤٢).

    اللقطة العادية بتاخد الشريط في أوله، فآخر شريحة بتطلع مقطوعة على الحافة.
    السؤال: القطع من التصميم ولا من إن الشريط مش مسحوب؟ بنسحب الشريط لآخره
    (من اليمين للشمال — الواجهة RTL) وبنصوّر تاني.
    """
    open_route("pdf_studio", wait=3.0)
    time.sleep(1.0)
    clear_blockers()
    y = None
    for n in Q.dump_ui():
        t = (n.get("text") or "")
        if "الضغط والحجم" in t or "القراءة والتحرير" in t:
            nl, nt, nr, nb = _bounds_of(n)
            if None not in (nl, nt, nr, nb):
                y = (nt + nb) // 2
                break
    if y is None:
        y = 866                            # ارتفاع الشريط في شاشة ١٠٨٠×١٩٢٠
    for _ in range(3):
        Q.sh("adb shell input swipe 950 %d 130 %d 350" % (y, y))
        time.sleep(1.0)
    path = Q.shot("screen_pdf_tabs_end")
    return _record(rows, "pdf_tabs_end", path, "الشريط مسحوب لآخره (y=%s)" % y)


# ---- الشيتات اللي بتغطي الشاشة قبل التصوير ----
# رن ٥: شيت «نظام إنذار ذكي». رن ٦: قفلناه فطلع شيت «تحديد الموقع» — whack-a-mole.
# الحل مش «دوس على أي Dialog»: قايمة نصوص معروفة، وأي واحدة فيها = الشاشة مش
# نضيفة، والصورة تتحفظ _BAD ومتتحسبش ناجحة. وأي صورة BAD = الرن فاشل.
# ملاحظة مهمة: «استكمال بيانات الحساب» **مش** في القايمة. بصّيت على الصورة
# (01_profile_completion في رن ٦): دي شاشة كاملة حقيقية بفورم الاسم والموبايل
# والمرحلة، مش شيت فوق شاشة تانية، وبتظهر مرة واحدة بعد إنشاء الحساب. حطها
# هنا كانت هتخلّي كل رن يفشل على صورة سليمة.
BLOCKERS = ("تحديد الموقع", "تثبيت الموقع تلقائيًا", "نظام إنذار ذكي",
            "منح الأذونات الآن", "تخطي الآن والمتابعة")
DISMISS_TEXTS = ("تخطي الآن والمتابعة", "تخطي الآن", "تأكيد والمتابعة",
                 "إغلاق", "متابعة", "لاحقًا", "لاحقا", "تخطي", "ليس الآن",
                 "مش دلوقتي", "تم", "حسنًا", "موافق", "✕", "×")


# ---- حارِس التكرار + كاشف التوقف ----
# رن ٨: ٧٣ من ٨٤ لقطة نفس شاشة «استكمال بيانات الحساب» — حارِس الحجم مش كفاية
# (الساعة في شريط الحالة بتغيّر بايتات كل دقيقة).
# رن ١٢: حارِس النص لوحده بقى بيفشل صور سليمة — `rooms_wizard_1_name` و
# `_typed` نفس النص بالحرف والصورتين مختلفتين (الكيبورد ظاهر).
# الصح: نص + بصمة صورة **بعد قص شريط الحالة**. الاتنين نفسهم = تكرار.
# نص واحد وصورة مختلفة = شاشة اتغيّرت فعلًا (كيبورد، اختيار، إلخ) = سليمة.
LAST_SIG = [None]
LAST_IMG = [None]
SIG_STREAK = [0]
STALL = [None]          # (route, أول ٣ نصوص) لو الهارنس وقف
SIGS_SEEN = set()
EARLY = [False]


def screen_sig(nodes=None):
    """بصمة الشاشة من نصها — مش من الصورة."""
    nodes = nodes if nodes is not None else Q.dump_ui()
    parts = []
    for n in nodes:
        t = (n.get("text") or "").strip()
        if len(t) > 1 and t not in parts:
            parts.append(t)
    return "|".join(parts[:40])


def image_sig(path):
    """بصمة الصورة بعد قص شريط الحالة العلوي (الساعة بتغيّر البكسلات).

    بترجع None لو ImageMagick مش موجود — وساعتها بنعتمد على النص بس.
    """
    if not path or not os.path.exists(path):
        return None
    rc, sz, _ = Q.sh("identify -format '%%w %%h' %s 2>/dev/null" % path)
    try:
        w, h = [int(x) for x in (sz or "").split()]
    except ValueError:
        return None
    cut = int(h * 0.06)          # ~٦٪ = شريط الحالة
    rc2, out, _ = Q.sh("convert %s -crop %dx%d+0+%d +repage -format '%%#' info: 2>/dev/null"
                       % (path, w, h - cut, cut))
    return (out or "").strip() or None


def note_sig(route, path=None):
    """يحدّث التتبّع ويرجّع (نفس_النص, نفس_الصورة, streak)."""
    prev = LAST_SIG[0]
    sig = screen_sig()
    img = image_sig(path)
    same_text = sig == prev
    same_img = img is not None and img == LAST_IMG[0]
    LAST_SIG[0] = sig
    LAST_IMG[0] = img
    SIGS_SEEN.add(sig)
    SIG_STREAK[0] = SIG_STREAK[0] + 1 if (same_text and same_img) else 1
    if SIG_STREAK[0] >= 3 and STALL[0] is None:
        STALL[0] = (route, " / ".join(x for x in sig.split("|")[:3])[:120])
        Q.note("توقّف: نفس النص ونفس الصورة %d مرات ورا بعض عند %s — الهارنس واقف"
               % (SIG_STREAK[0], route))
        _rc, fg, _ = Q.sh("adb shell dumpsys activity activities | grep -m2 mResumedActivity")
        Q.note("التطبيق في المقدمة؟ %s" % (fg or "").strip()[:160])
        _rc, crash, _ = Q.sh("adb logcat -d -s AndroidRuntime:E | tail -40", timeout=60)
        Q.note("كراش (AndroidRuntime): %s" % ((crash or "").strip()[-800:] or "مفيش"))
    return same_text, same_img, SIG_STREAK[0]


# لازم إشارة قوية: «مش بيستجيب» أو «إغلاق التطبيق» أو «Close app».
# «انتظار» لوحدها كلمة عادية في واجهة عربية — كانت بتخلّي شاشة «مهامي»
# تتسجّل ANR وهي سليمة (رن ١٩: quests).
ANR_STRONG = ("isn't responding", "is not responding", "Close app",
              "إغلاق التطبيق", "لا يستجيب", "لا تستجيب", "التطبيق لا يستجيب")
ANR_WEAK = ("Wait", "انتظار")
ANR_HITS = {"n": 0}


def in_foreground():
    """(bool, نص التشخيص) — التطبيق لازم يكون هو الشاشة الأمامية.

    `mResumedActivity` **مش موجود أصلًا** في أندرويد الحديث (رن ١٩: ٧٠/٧٠
    app_not_foreground على صور سليمة). بنجرّب ٤ مصادر بالترتيب، وأول واحد
    بيرجّع نص هو اللي بيحكم — وبنكتب مصدره في التشخيص عشان يبان في التقرير.
    لو كلهم فاضيين: مش بنحسبها فشل (حارِس أعمى مش دليل).
    """
    sources = [
        ("topResumedActivity", "adb shell dumpsys activity activities | grep -m1 topResumedActivity"),
        ("mCurrentFocus", "adb shell dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' | head -2"),
        ("ResumedActivity", "adb shell dumpsys activity activities | grep -m1 ResumedActivity"),
    ]
    for name, cmd in sources:
        _rc, out, _ = Q.sh(cmd)
        out = (out or "").strip()
        if out:
            return (Q.PKG in out), "%s: %s" % (name, out[:140])
    # آخر ملاذ: باكدج التطبيق موجود في شجرة الـUI؟
    try:
        nodes = Q.dump_ui()
        pkgs = set((n.get("pkg") or n.get("package") or "") for n in nodes)
        pkgs.discard("")
        if any(Q.PKG in p for p in pkgs):
            return True, "uiautomator: " + ",".join(sorted(pkgs))[:120]
        if pkgs:
            return False, "uiautomator: " + ",".join(sorted(pkgs))[:120]
    except Exception:  # noqa: BLE001
        pass
    return True, "مفيش مصدر تشخيص متاح — مش بنحسبها فشل"


def anr_dialog(nodes=None, path=None):
    """اسم نص الدايالوج لو فيه ANR، وإلا None. الصورة كمان بتتفحص بالـOCR مش متاح،
    فبنعتمد على نص uiautomator + وجود «Close app»/«Wait» مع بعض."""
    nodes = nodes if nodes is not None else Q.dump_ui()
    txt = " ".join((n.get("text") or "") + " " + (n.get("desc") or "") for n in nodes)
    strong = next((t for t in ANR_STRONG if t in txt), None)
    if not strong:
        return None
    # «Wait/انتظار» لازم تكون موجودة كمان — دايالوج ANR فيه زرارين
    weak = next((t for t in ANR_WEAK if t in txt), "")
    return (strong + (" + " + weak if weak else ""))


def dismiss_anr():
    """دوس «Wait» مش Close، ونرجّع True لو اتقفل."""
    for t in ("Wait", "انتظار"):
        if Q.tap_text(t, optional=True, wait=2.0):
            return True
    return False


def crash_log():
    """adb logcat -b crash -d — بيتحفظ ويتطبع في آخر الرن."""
    rc, out, _ = Q.sh("adb logcat -b crash -d -t 400")
    return (out or "").strip()


def shot_status(path, same_text, same_img, streak, anr=None):
    """(ok, reason) — نسخة من اللي قبلها بس لو النص والصورة الاتنين نفسهم."""
    if anr:
        return False, "دايالوج ANR (%s)" % anr
    if not path:
        return False, "اللقطة نفسها فشلت"
    if "_DUPLICATE" in os.path.basename(path):
        return False, "نفس الصورة بالبايت (هاش مطابق)"
    if same_text and same_img:
        return False, "نفس نص الشاشة ونفس الصورة"
    if same_text and not same_img:
        return True, ""      # النص نفسه بس الشكل اتغيّر (كيبورد/اختيار)
    return True, ""


SEEN_MD5 = {}


def postprocess(path):
    """قص شريط الحالة + منع الإيميل التجريبي + شيل المكرّر بايت ببايت."""
    if not path or not os.path.exists(path):
        return False, "مفيش صورة"
    rc, sz, _ = Q.sh("identify -format '%%w %%h' %s 2>/dev/null" % path)
    try:
        w, h = [int(x) for x in (sz or "").split()]
        cut = int(h * 0.06)
        Q.sh("convert %s -crop %dx%d+0+%d +repage %s 2>/dev/null"
             % (path, w, h - cut, cut, path))
    except ValueError:
        pass
    # الإيميل التجريبي بيتغطّى مش بيتشال (طلب المالك، 2027-01-01: لقطة لكل شاشة):
    # شاشة «حسابي» وشاشة الترحيب بيعرضوا إيميل الحساب التجريبي، وكان الكود
    # بيمسح الصورة كلها — ففضلوا من غير لقطة ٤ رنات. بنرسم مستطيل فوق النص.
    if "example.com" in (Q.screen_texts() or ""):
        rects = []
        for n in Q.dump_ui():
            if "example.com" in (n.get("text") or ""):
                l, t, r, b = _bounds_of(n)
                if None not in (l, t, r, b) and r > l and b > t:
                    rects.append("%d,%d %d,%d" % (l - 4, t - 4, r + 4, b + 4))
        if rects:
            draws = " ".join("-draw \"rectangle %s\"" % rr for rr in rects)
            Q.sh("convert %s -fill '#111111' %s %s 2>/dev/null" % (path, draws, path))
            Q.note("لقطة %s: الإيميل التجريبي اتغطّى (%d مستطيل)" % (os.path.basename(path), len(rects)))
        else:
            Q.note("لقطة %s: فيه إيميل تجريبي بس مفيش إحداثيات — الصورة اتحفظت زي ما هي"
                   % os.path.basename(path))
    rc, md5, _ = Q.sh("md5sum %s 2>/dev/null | cut -d' ' -f1" % path)
    md5 = (md5 or "").strip()
    if md5 and md5 in SEEN_MD5:
        try:
            os.remove(path)
        except OSError:
            pass
        return False, "نسخة بايت ببايت من %s" % SEEN_MD5[md5]
    if md5:
        SEEN_MD5[md5] = os.path.basename(path)
    return True, ""


MIN_PNG = 5120          # أقل من كده = مش صورة حقيقية
STUB_404 = 20           # «404: Not Found» = ١٤ بايت


def file_for(name):
    """أول ملف على القرص بيخص الشاشة دي (الأسماء فيها بادئة رقمية %02d_)."""
    try:
        for f in sorted(os.listdir(Q.OUT)):
            if f.endswith(".png") and ("_screen_" + name + ".") in ("_" + f.replace("_", "_", 1)) or False:
                pass
        cands = [f for f in os.listdir(Q.OUT)
                 if f.endswith(".png") and f.endswith("screen_" + name + ".png")]
        if not cands:
            cands = [f for f in os.listdir(Q.OUT)
                     if f.endswith(".png") and ("screen_" + name) in f]
        if not cands:
            return None, 0
        f = os.path.join(Q.OUT, sorted(cands)[0])
        return f, os.path.getsize(f)
    except OSError:
        return None, 0


def disk_status(name):
    """(ok, reason) — الحكم من القرص: موجود؟ حجمه كفاية؟ مش رد ٤٠٤؟"""
    path, size = file_for(name)
    if not path:
        return False, "مفيش صورة على القرص"
    if size <= STUB_404:
        return False, "ملف %d بايت (رد 404 محفوظ)" % size
    if size < MIN_PNG:
        return False, "ملف صغير جدًا (%d بايت)" % size
    return True, ""


def blockers_in(nodes):
    hits = []
    for t in BLOCKERS:
        if Q.find(nodes, t) is None:
            continue
        # «تحديد الموقع» لوحدها مش دليل: شاشة المواقيت نفسها فيها زرار بالاسم
        # ده. الشيت بيتميّز بجسمه «لتشغيل مواقيت الصلاة والأذان التلقائي».
        if t == "تحديد الموقع" and Q.find(nodes, "لتشغيل مواقيت الصلاة") is None:
            continue
        hits.append(t)
    return hits


def screen_clean():
    return not blockers_in(Q.dump_ui())


def clear_blockers(rounds=4):
    """يقفل أي شيت محجوب. True = نص الشاشة نضيف."""
    for i in range(rounds):
        nodes = Q.dump_ui()
        hits = blockers_in(nodes)
        if not hits:
            return True
        Q.note("محجوب بـ %s — محاولة %d" % (" / ".join(hits), i + 1))
        # ١) زرار نصي (تخطي / تأكيد والمتابعة / إغلاق ...)
        if Q.tap_text(*DISMISS_TEXTS, optional=True, wait=2.0):
            continue
        # ٢) زرار ✕ بالـcontentDescription «إغلاق» (شيت الموقع)
        nodes = Q.dump_ui()
        n = Q.find(nodes, "إغلاق")
        if n is not None and Q.is_real(n):
            pt = Q.tap_point_of(nodes, n)
            if pt:
                Q.sh("adb shell input tap %d %d" % (pt[0], pt[1]))
                time.sleep(2.0)
                continue
        # ٣) رجوع — بيقفل الـModalBottomSheet ويثبت الإغلاق (onDismissRequest)
        Q.back()
        time.sleep(2.0)
    return not blockers_in(Q.dump_ui())


def prepare_app():
    """force-stop + تشغيل مرة واحدة + قفل كل الشيتات. True = نضيف."""
    # اللانشر هو اللي بيطلّع «System UI isn't responding» فوق التطبيق لما
    # الإموليتور يبطأ. بنقفله من الأول، وبنمنع دايالوجات الخلفية.
    Q.sh("adb shell settings put global anr_show_background 0")
    Q.sh("adb shell am force-stop com.google.android.apps.nexuslauncher")
    Q.sh("adb shell am force-stop %s" % Q.PKG)
    time.sleep(2.0)
    open_route("home", wait=5.0)
    # رن ٤٠ مات لأن **لانشر الإيموليتور** نفسه علّق («Pixel Launcher isn't
    # responding») مش التطبيق. بنتأكد إن اللانشر رد قبل ما نمشي على أي شاشة.
    for _ in range(2):
        t = " ".join(texts())
        if ("isn't responding" in t) or ("Not responding" in t) or ("لا يستجيب" in t):
            Q.note("اللانشر معلّق — بنقفله ونعيد الرئيسية")
            Q.sh("adb shell am force-stop com.google.android.apps.nexuslauncher")
            Q.sh("adb shell am force-stop %s" % Q.PKG)
            time.sleep(3.0)
            open_route("home", wait=5.0)
            continue
        break
    # جولة البطاقات الـ٧ بتظهر **بعد** فتح الرئيسية، فالتخطي لازم يكون بعد
    # الفتح — قبل كده كان بيتخطى جولة مش ظاهرة أصلًا، والرئيسية ما بتظهرش.
    try:
        import qa_login as _L
        if _L.skip_tour(say=Q.note):
            Q.note("الجولة اتخطّت — الرئيسية الحقيقية هي اللي هتتصور")
        else:
            Q.note("تحذير: الجولة ما اتخطّتش — صورة home ممكن تطلع كارت جولة")
    except Exception as exc:  # noqa: BLE001
        Q.note("تخطّي الجولة ما اشتغلش: %s" % exc)
    # شاشة «استكمال بيانات الحساب» لازم تكون عدّت — لو لسه، بنكملها بالإحداثيات
    # ولو ما اتعدهتش بنفشل بدل ما نصوّر ٨٤ نسخة منها (رن ٨).
    if qa_login._profile_screen_visible():
        Q.note("شاشة استكمال البيانات لسه ظاهرة — بنكملها بالإحداثيات")
        qa_login.complete_profile_by_coords(say=Q.note)
        time.sleep(3.0)
    if qa_login._profile_screen_visible():
        Q.note("فشل: شاشة استكمال البيانات ما اتعدهتش")
        return False
    if clear_blockers():
        return True
    Q.note("لسه محجوب — إعادة تشغيل تانية")
    Q.sh("adb shell am force-stop %s" % Q.PKG)
    time.sleep(2.0)
    open_route("home", wait=5.0)
    return clear_blockers()



def _find_input(nodes):
    """خانة الكتابة في شاشة فهيم: Compose بيعرضها EditText أحيانًا، وأحيانًا
    View عادي بالـhint. بنجرّب الكلاس، وبعدين الـhint، وبعدين العلم editable."""
    for n in nodes:
        if "EditText" in (n.get("class") or ""):
            return n
    for n in nodes:
        t = (n.get("text") or "") + " " + (n.get("desc") or "")
        if "اكتب سؤالك" in t or "اكتب سؤال" in t or "سؤالك في أي مادة" in t:
            return n
    for n in nodes:
        if n.get("editable"):
            return n
    return None


def _find_send(nodes):
    for n in nodes:
        t = (n.get("text") or "").strip()
        d = (n.get("desc") or "")
        if t in ("اسأل سؤال", "إرسال", "ارسال") or "إرسال" in d or "send" in d.lower():
            return n
    return None


def _bounds_of(n):
    return (n.get("left"), n.get("top"), n.get("right"), n.get("bottom"))


def _type_and_verify(question, tag):
    """يدوس على خانة الكتابة بالإحداثيات، يكتب، ويتأكد إن النص دخل الخانة فعلًا."""
    typed = question.replace(" ", "%s")
    for attempt in (1, 2, 3):
        Q.sh("adb shell input tap 540 1760")
        time.sleep(1.5)
        nodes = Q.dump_ui()
        ed = _find_input(nodes)
        Q.note("فهم: محاولة %d — الخانة %s bounds=%s" %
               (attempt, "موجودة" if ed is not None else "مش موجودة",
                _bounds_of(ed) if ed is not None else "-"))
        Q.sh("adb shell input text \"%s\"" % typed.replace('"', ''), timeout=30)
        time.sleep(2.0)
        nodes2 = Q.dump_ui()
        ed2 = _find_input(nodes2)
        got = ((ed2 or {}).get("text") or "").strip()
        Q.note("فهم: محاولة %d — نص الخانة بعد الكتابة = %r" % (attempt, got[:60]))
        if got:
            return got
    return ""


def run_ask(question, wait_s=75, tag="ask", via_intent=False):
    """اختبار فهيم الحقيقي.

    via_intent=True يستخدم خطاف الـdebug في MainActivity (`FAHIM_PROMPT`):
    التطبيق نفسه يبعت السؤال لفهيم — من غير لوحة مفاتيح ولا كتابة.
    (الخطاف موجود بس في نسخ debug.)
    """
    # شيت الموقع وأي دايلوج بيغطّي الشاشة لازم يتقفلوا الأول — رن ask-debug ١
    # وقف على «تحديد الموقع» بدل شاشة فهيم.
    try:
        grant_location()
        dismiss_permission_dialogs()
        clear_blockers()
    except Exception as exc:  # noqa: BLE001
        Q.note("فهم: تعذّر تقفيل الدايلوجات: %s" % exc)
    open_route("ai", wait=7)
    time.sleep(2)
    text_before = " ".join(texts())
    Q.note("فهم: الشاشة قبل السؤال = %s" % text_before[:120])

    if via_intent:
        q = question.replace('"', "")
        # لازم نشغّل الـactivity من جديد: الخطاف جوّه LaunchedEffect(Unit) وبيشتغل
        # مرة واحدة عند أول تركيب. `am start` على activity شغالة بيجيبها للمقدمة
        # من غير إعادة تركيب، فالخطاف ما بيشتغلش (رن ask-debug ٢).
        Q.sh("adb shell am force-stop %s" % Q.PKG, timeout=20)
        time.sleep(2)
        # العربي بيتكسر على قشرة adb، فبنبعت السؤال base64 (الكود بيفكّه:
        # FAHIM_PROMPT_B64 → String(Base64.decode(URL_SAFE|NO_WRAP), UTF_8)).
        import base64 as _b64
        enc = _b64.urlsafe_b64encode(q.encode("utf-8")).decode("ascii")
        Q.sh('adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO ai --es FAHIM_PROMPT_B64 "%s"'
             % (Q.PKG, enc), timeout=30)
        Q.note("فهم: بعتنا السؤال عبر intent (FAHIM_PROMPT) = %r" % q[:60])
        time.sleep(12)
        _rc, hook, _e = Q.sh("adb logcat -d -v brief -t 400 | grep -iE 'GamesQuestions|fahim prompt' | tail -5", timeout=25)
        Q.note("فهم: أثر الخطاف في اللوج = %s" % ((hook or "").strip()[:200] or "مفيش"))
    else:
        got = _type_and_verify(question, tag)
        if not got:
            Q.note("فهم: الكتابة فشلت ٣ مرات — مش هنجرب نبعت على خانة فاضية")
            before = Q.shot(tag + "_typed")
            return before, None, text_before[:400], ""
        nodes = Q.dump_ui()
        btn = _find_send(nodes)
        if btn is not None:
            Q.note("فهم: زرار الإرسال bounds=%s" % (_bounds_of(btn),))
            _tap_node(nodes, btn, wait=2.0)
        else:
            Q.sh("adb shell input tap 105 1760")
            Q.note("فهم: مفيش زرار في الشجرة — دوسنا الإرسال بالإحداثيات")

    before = Q.shot(tag + "_sent")
    deadline = time.time() + wait_s
    changed = False
    while time.time() < deadline:
        time.sleep(5)
        now = " ".join(texts())
        if now != text_before and len(now) > 40:
            if any(k in now for k in ("خطأ", "عذر", "تعذّر", "مش قادر", "403", "429", "404")):
                changed = True
                break
            if len(now) > len(text_before) + 25:
                changed = True
                break
    after = Q.shot(tag + "_answer")
    # آخر المحادثة: بنزحلق لتحت ونصوّر — عشان نتأكد إن آخر المحتوى بيعدّي شريط
    # الإجراءات السريعة ومايفضلش تحته (طلب المالك، 2027-01-01).
    for _i in range(5):
        Q.sh("adb shell input swipe 540 1450 540 420 200")
        time.sleep(0.7)
    time.sleep(1.2)
    Q.shot(tag + "_answer_end")
    final_text = " ".join(texts())
    Q.note("فهم: الشاشة اتغيرت=%s · نصها=%s" % (changed, final_text[:300]))
    _rc, log, _e = Q.sh("adb logcat -d -v brief -t 800", timeout=40)
    keep = [l for l in (log or "").splitlines()
            if any(k in l.lower() for k in ("fahim", "gemini", "generative", "appcheck", "403", "429", "permission_denied", "http", "exception", "gamesquestions"))]
    return before, after, final_text[:800], "\n".join(keep)[-3000:]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="screens")
    ap.add_argument("--first-run", action="store_true")
    ap.add_argument("--repo", default=".")
    ap.add_argument("--batch", type=int, default=0)
    ap.add_argument("--email", default="")
    ap.add_argument("--password", default="")
    ap.add_argument("--batches", type=int, default=1)
    ap.add_argument("--only", default="", help="مسارات محددة بالاسم مفصولة بفاصلة — للقطات السريعة")
    ap.add_argument("--ask", default="", help="سؤال فهيم الحقيقي (ASCII) — يفتح فهيم ويبعت ويصوّر قبل/بعد")
    ap.add_argument("--ask-wait", type=int, default=75)
    ap.add_argument("--ask-intent", action="store_true", help="ابعت السؤال بخطاف الـintent (نسخ debug) بدل الكتابة")
    ap.add_argument("--project", default="gen-lang-client-0819404609")
    ap.add_argument("--database", default="ai-studio-android-rafeeqal-2a1cdf27-b344-4f10-b858-04c53610ba1d")
    args = ap.parse_args()

    Q.OUT = args.out
    os.makedirs(Q.OUT, exist_ok=True)

    api_key = Q.load_api_key(args.repo)
    if not api_key:
        Q.note("مفيش API key — وقفت")
        return 2
    stamp = time.strftime("%H%M%S")
    email = args.email or ("qa.screens.%s@example.com" % stamp)
    pw = args.password or ("QaTest!%s" % stamp)
    # رن ٤٦: كل دفعة كانت بتعمل حساب جديد، ودفعات ٢–٤ طلعت باسم حساب مش
    # واقعي. بقى فيه حساب واحد للرن كله: أول دفعة بتسجّله وتزرع البروفايل،
    # والباقي بيدخل عليه بنفس الإيميل والباسورد.
    code, body = Q.sign_up(api_key, email, pw)
    if code != 200:
        code, body = Q.sign_in(api_key, email, pw)
        Q.note("دخول على حساب الرن الموجود: %s" % code)
    Q.note("حساب الشاشات: %s %s" % (code, body.get("localId", body)))
    if code != 200:
        return 2
    uid, token = body["localId"], body["idToken"]
    if not args.first_run and args.batch == 0:
        Q.seed_user_profile(api_key, token, uid, "أحمد محمود", "01000000010",
                            args.project, args.database)
    else:
        # أول تشغيل: مفيش بروفايل مزروع خالص — أسترا لازم يمشي بنفسه.
        Q.note("أول تشغيل: مفيش بروفايل مزروع — هنمشي أسترا زي مستخدم جديد")

    if args.batches > 1:
        per = (len(ROUTES) + args.batches - 1) // args.batches
        batch_routes = ROUTES[args.batch * per:(args.batch + 1) * per]
        Q.SHOT_PREFIX = "b%d_" % args.batch
        Q.note("دفعة %d/%d: %d مسار من %d"
               % (args.batch + 1, args.batches, len(batch_routes), len(ROUTES)))
    else:
        batch_routes = ROUTES
    if args.only:
        want = [x.strip() for x in args.only.split(",") if x.strip()]
        batch_routes = [r for r in batch_routes if r in want]
        Q.note("لقطات سريعة: %d مسار (%s)" % (len(batch_routes), ", ".join(batch_routes)))
    rows = []
    DIAG = []
    exit_code = 0
    login_failed = False
    try:
        # لقطات الدخول: الهارنس بيدخل **قبل** المشوار، فشاشة الدخول وطرق الدخول
        # كانت مش بتتصور أبدًا (رن ١٩: مفيش ولا صورة لوجين).
        try:
            # الموقع الأول لازم يكون مصر — قبل أول تشغيل للتطبيق.
            grant_location()
            Q.app_start()
            Q.wait_for("تسجيل الدخول", "اسم المستخدم أو البريد", "الدخول", timeout=30)
            # دايالوجات الأذونات وشيت «إنذار ذكي» بيتفتحوا فوق شاشة الدخول.
            # رن ٣١ صوّرهم وسمّى الصورة «login». بنقفلهم الأول، وبنصوّر بس
            # لو الشاشة اللي قدامنا فعلًا شاشة دخول.
            dismiss_permission_dialogs()
            Q.dismiss_system_dialogs()
            clear_blockers()
            dismiss_permission_dialogs()
            time.sleep(1.0)
            login_ok = Q.wait_for("تسجيل الدخول", "اسم المستخدم أو البريد",
                                  "الدخول", timeout=8) is not None
            # شاشة الدخول فيها الطريقتين مع بعض — مفيش «طرق دخول» منفصلة.
            # مسار login_methods كان بيدوّر على زرار مش موجود أصلًا، فاتشال.
            clean_l = clear_blockers()
            if not login_ok:
                rows.append(("login", "SKIP",
                             "الشاشة اللي ظهرت مش شاشة دخول — مفيش لقطة: "
                             + " | ".join(texts()[:3])[:90]))
                Q.note("لقطة الدخول متخطّاة: الشاشة مش شاشة دخول")
            else:
                p_l = Q.shot("screen_login" + ("" if clean_l else "_BAD"))
                ok_l, why_l = postprocess(p_l)
                rows.append(("login", "OK" if ok_l else "FAIL",
                             why_l or " | ".join(texts()[:4])[:120]))
                Q.note("لقطة الدخول: login → %s" % ("OK" if ok_l else "FAIL"))
        except Exception as exc:  # noqa: BLE001
            rows.append(("login", "SKIP", "تعذّر تصوير شاشة الدخول: %s" % str(exc)[:100]))
            Q.note("لقطة الدخول فشلت: %s" % exc)

        # qa_login بيكمّل شاشة «استكمال بيانات الحساب» بالكتابة بالإحداثيات.
        # Q.login كان بيحاول بالـEditText، الشاشة دي مفيهاش EditText في
        # uiautomator dump، فكان بيستسلم والتطبيق يفضل واقف عليها (رن ٨).
        logged = qa_login.login_verified(email, pw, note=Q.note)
        Q.note("دخول الشاشات: %s" % logged)
        grant_location()
        grant_all_permissions()
        Q.note("أذونات الموقع والتنبيهات والبطارية اتمنحت")
        # رن ٤٠: المشي كمل ٦ شاشات وهو لسه على شاشة الدخول. لو النص لسه
        # فيه «سجّل الدخول» يبقى الدخول فشل — نوقف بدل ما نمشي على الغلط.
        login_failed = Q.wait_for("سجّل الدخول", "أهلًا بعودتك", timeout=4) is not None
        if login_failed:
            rows.append(("login_gate", "FAIL",
                         "الدخول ما تمّش — الشاشة لسه شاشة الدخول"))
            Q.note("وقف: الدخول فشل — مش هنمشي على الشاشات")
            STALL[0] = ("login_gate", "الدخول فشل")

        # اختبار فهيم الحقيقي: قبل المشي، نسأل سؤال ونسجّل الرد أو الخطأ.
        if args.ask:
            b, a, t, lg = run_ask(args.ask, args.ask_wait, via_intent=args.ask_intent)
            rows.append(("fahim_ask", "OK" if a else "FAIL", t[:200]))
            with open(os.path.join(Q.OUT, "fahim_ask_log.txt"), "w", encoding="utf-8") as fh:
                fh.write(t + "\n\n=== logcat ===\n" + (lg or ""))
            Q.note("فهم: قبل=%s بعد=%s" % (bool(b), bool(a)))
            Q.note("فهم/نص الشاشة: %s" % t[:400])
            Q.note("فهم/لوج: %s" % (lg or "")[-1200:])

        # سيناريو أول تشغيل: أسترا ٣ خطوات + الجولة — بتصوير كل خطوة.
        if args.first_run:
            def fr_shot(name):
                clean_fr = clear_blockers()
                p_fr = Q.shot("screen_" + name + ("" if clean_fr else "_BAD"))
                ok_fr, why_fr = postprocess(p_fr)
                rows.append((name, "OK" if ok_fr else "FAIL",
                             (why_fr or " | ".join(texts()[:4])[:120])))
                Q.note("أول تشغيل: %s → %s" % (name, "OK" if ok_fr else "FAIL"))

            state, skipped = qa_login.walk_astra(say=Q.note, shot=fr_shot)
            Q.note("أول تشغيل: أسترا خلصت على «%s» · متخطّى: %s"
                   % (state, skipped or "مفيش"))
            if state == "tour":
                qa_login.skip_tour(say=Q.note, shot=fr_shot)
            fr_shot("first_run_home")
            for sk in skipped:
                rows.append(("first_run_" + sk.split(":")[0].replace(" ", "_"),
                             "SKIP", sk))

        first_clean = prepare_app()
        # صف تشخيصي مش شاشة: مفيش له صورة، فحالته SKIP بسبب مكتوب — مش OK.
        rows.append(("first_run_sheets",
                     "SKIP" if first_clean else "FAIL",
                     "الشيتات اتقفلت (مفيش صورة — فحص حالة)" if first_clean
                     else "الشيتات لسه فوق الشاشة"))
        Q.note("الشيتات: %s" % ("اتقفلت" if first_clean else "لسه ظاهرة"))
        if not first_clean:
            # مش بنمشي على ٨٤ شاشة عشان نسجّل ٨٤ نسخة من نفس الشاشة (رن ٨).
            STALL[0] = ("first_run_sheets",
                        "شاشة أول التشغيل / استكمال البيانات ما اتعدهتش")
            Q.note("فشل قبل المشوار: %s" % STALL[0][1])
        route_shots = 0
        DURATIONS = []
        for route in (batch_routes if (first_clean and not login_failed) else []):
            route_t0 = time.time()
            Q.sh("adb logcat -c")
            open_route(route)
            # هوية الشاشة: الـdeep link مش دايماً بيغيّر الشاشة — رن ٥٤ خمس
            # مسارات فضلوا على «الأذكار». لو الشاشة غلط بنرجّع بـkeyevent 4
            # ونعيد، وبعد محاولتين الصف STUCK من غير صورة، بدل ما نسجّل صورة
            # الشاشة الغلط باسم المسار.
            wrong_id = screen_identity(route, texts())
            if wrong_id:
                for attempt in (1, 2):
                    Q.note("شاشة غلط لـ%s (%s) — محاولة %d"
                           % (route, wrong_id, attempt))
                    Q.sh("adb shell input keyevent 4")
                    time.sleep(1.2)
                    open_route(route)
                    time.sleep(1.0)
                    wrong_id = screen_identity(route, texts())
                    if not wrong_id:
                        break
                if wrong_id:
                    rows.append((route, "STUCK",
                                 "الشاشة ما اتغيّرتش بعد محاولتين (%s)" % wrong_id))
                    Q.note("STUCK %s: %s" % (route, wrong_id))
                    continue
            shot_name = re.sub(r"[^A-Za-z0-9_.-]+", "_", route)
            # رن ٣٥: شيت «نظام إنذار ذكي» كان بيظهر بعد الفحص بكام ثانية،
            # فاللقطة تتصور وهو فوقها والصف يتسجل OK. بنستنى ثانيتين ونفحص
            # **مرة واحدة** — مش ٤ مرات: كل نداء لـclear_blockers بيعمل
            # dump_ui كامل (٢-٣ ثواني) وده خلّى رن ٣٧ يمشي ٧٠ دقيقة.
            time.sleep(2.0)
            clean = clear_blockers()
            # ١) المقدمة: قبل أي لقطة. مش لازم نحسب شاشة اللانشر شاشة.
            fg, fgline = in_foreground()
            if not fg:
                Q.note("مش في المقدمة قبل %s: %s" % (route, fgline[:120]))
                fg, fgline = force_foreground(route)
                if not fg:
                    Q.note("فضل مش في المقدمة بعد ٣ محاولات قبل %s: %s"
                           % (route, fgline[:120]))
            # ٢) دايالوج ANR: دوس Wait وكمّل، ولو اتكرر مرتين وقف الرن.
            anr = anr_dialog()
            if anr:
                ANR_HITS["n"] += 1
                Q.note("دايالوج ANR (%s) قبل %s — محاولة %d"
                       % (anr, route, ANR_HITS["n"]))
                dismiss_anr()
                time.sleep(1.5)
                anr = anr_dialog()
            if ANR_HITS["n"] >= 2:
                STALL[0] = ("anr", "دايالوج ANR اتكرر مرتين — الإموليتور محتاج إعادة تشغيل")
                rows.append((route, "FAIL", "ANR مكرر — الرن اتوقف"))
                Q.note("وقف: ANR اتكرر مرتين — الإموليتور محتاج إعادة تشغيل")
                break
            path = Q.shot("screen_" + shot_name + ("" if clean else "_BAD"))
            post_ok, post_why = postprocess(path)
            same_text, same_img, streak = note_sig(route, path)
            shot_ok, shot_why = shot_status(path, same_text, same_img, streak, anr=anr)
            alive = fg and Q.app_in_foreground()
            rc, crash, _ = Q.sh("adb logcat -d | grep -a 'FATAL EXCEPTION' -A4 | head -12")
            t = texts()
            empty = len([x for x in t if len(x) > 2]) <= 2
            status = "OK"
            # علامة الشاشة المتوقعة — OK بس لو موجودة.
            marks = EXPECTED.get(route)
            wrong = wrong_screen_for(route, t)
            marker_ok = True if not marks else any(m in " ".join(t) for m in marks)
            sheet_up = any(("نظام إنذار ذكي" in x) or ("منح الأذونات الآن" in x)
                           or ("تثبيت الإشعارات" in x) for x in t)
            if sheet_up:
                status = "FAIL"
            elif anr:
                status = "FAIL"
            elif (crash or "").strip():
                status = "CRASH"
            elif not fg:
                status = "FAIL"
            elif not alive:
                status = "NOT_OPEN"
            elif not clean:
                status = "BAD"
            elif STALL[0] is not None:
                status = "STALL"
            elif not shot_ok:
                status = "DUPLICATE"
            elif empty:
                status = "EMPTY"
            note = " | ".join(t[:4])[:120]
            if not marks:
                note = "(بدون علامة محددة) · " + note
            if wrong:
                status = "WRONG_SCREEN"
                note = "دي شاشة %s مش %s · %s" % (wrong, route, note)
            elif marks and not marker_ok:
                status = "NO-MARKER"
                note = "مفيش علامة «%s» · %s" % (marks[0], note)
            elif sheet_up:
                note = "شيت الأذونات فوق الشاشة · " + note
            elif anr:
                note = "anr_dialog (%s) · %s" % (anr, note)
            elif not fg:
                note = "app_not_foreground · %s" % (fgline[:90] or note)
            if not shot_ok and shot_why and not anr and fg:
                note = shot_why + " · " + note
            # رن ٤٦: سطر QA_PRAYER ما وصلش التقرير لأن `logcat -c` بيتنادى
            # قبل كل مسار، فالسطر بيتمسح قبل ما نقراه. بنقراه هنا على طول.
            if route == "home" and not any(d.startswith("QA_PRAYER") for d in DIAG):
                _rc_q, q_out, _e = Q.sh("adb logcat -d | grep -a QA_PRAYER | tail -2")
                for line in (q_out or "").strip().splitlines():
                    DIAG.append("QA_PRAYER: " + line.strip()[:240])
                if not (q_out or "").strip():
                    DIAG.append("QA_PRAYER: مفيش سطر في logcat عند الرئيسية")
            route_shots += 1
            dur = time.time() - route_t0
            DURATIONS.append((round(dur, 1), route))
            # رن ٣٩: المشي وصل ٥٤+ دقيقة. الشاشة اللي بتعلّق لازم تبان بالاسم
            # بدل ما توقف الرن كله — بنسجلها TIMEOUT ونكمل.
            if dur > 90 and status == "OK":
                status = "TIMEOUT"
                note = "خدت %.0f ثانية (مهلة ٩٠) · %s" % (dur, note)
            elif dur > 60:
                note = "بطيئة %.0f ثانية · %s" % (dur, note)
            rows.append((route, status, note))
            Q.note("شاشة %s → %s %s" % (route, status, note))
            if STALL[0] is not None:
                Q.note("بوقف المشوار: الهارنس واقف على %s" % (STALL[0][1],))
                break
            if not EARLY[0] and route_shots >= 10:
                EARLY[0] = True
                Q.note("بعد أول ١٠ شاشات: %d نص مختلف" % len(SIGS_SEEN))
                if len(SIGS_SEEN) < 8:
                    STALL[0] = ("first10",
                                "١٠ شاشات بـ%d نص مختلف بس — الـnavigation مش بيعمل حاجة"
                                % len(SIGS_SEEN))
                    Q.note("وقف: أقل من ٨ نصوص مختلفة في أول ١٠ شاشات")
                    break
        # تشخيص (رن ٤١) — بيتكتب في التقرير نفسه مش اللوج.
        # ICMP محجوب على شبكات كتير، فـping لوحده مش دليل على «مفيش نت».
        # بنجرّب طلب HTTP حقيقي من جوّه الإيموليتور + البروكسي المضبوط.
        for label, cmd in (
            ("curl", "adb shell curl -sS -m 10 -o /dev/null -w '%{http_code}' "
                     "https://api.aladhan.com/v1/timings?latitude=30.04\&longitude=31.23"),
            ("wget", "adb shell toybox wget -q -O /dev/null https://api.aladhan.com"),
            ("proxy", "adb shell settings get global http_proxy"),
            ("nc", "adb shell 'toybox nc -w 5 api.aladhan.com 443 </dev/null && echo NC_OK || echo NC_FAIL'"),
            # رن ٥٤: تشغيل بعد رجوع شكل ١٠٠٢ (1004) عشان لقطة الرئيسية تبقى من النسخة المسلّمة.
            ("dns", "adb shell getprop | grep -i dns"),
            ("ping", "adb shell ping -c 2 -W 2 8.8.8.8"),
        ):
            _rc, out, err = Q.sh(cmd)
            txt = ((out or "") + (err or "")).strip().replace("\n", " ")[:150]
            DIAG.append("نت/%s: rc=%s %s" % (label, _rc, txt or "مفيش رد"))
        _rc_p, pr_out, _e = Q.sh("adb logcat -d -s QA_PRAYER")
        for line in (pr_out or "").strip().splitlines()[-4:]:
            DIAG.append("QA_PRAYER: %s" % line.strip()[:220])
        if DURATIONS:
            slow = sorted(DURATIONS, reverse=True)[:5]
            DIAG.append("أبطأ الشاشات: " + " · ".join("%s %.0fث" % (r, d) for d, r in slow))
        # عيب ٦٧ و٤٢: خطوتين محتاجين مشي مش موجود في المسار العادي.
        # مرة واحدة بس في آخر دفعة — الرن بيمشي ٤ دفعات على نفس الجهاز.
        if (STALL[0] is None and not login_failed and not args.only
                and args.batch == args.batches - 1):
            for _step in (walk_widget, walk_pdf_tabs):
                try:
                    _step(rows)
                except Exception as exc:  # noqa: BLE001
                    rows.append((_step.__name__, "CRASH", str(exc)[:140]))
                    Q.note("خطوة %s وقعت: %s" % (_step.__name__, exc))
        server_ok = (os.environ.get("SERVER_OK", "true").lower() == "true")
        if not server_ok:
            rows.append(("rooms", "SKIP_SERVER",
                         "السيرفر مش متاح — قاعة التحديات ما اتصورتش. ده مش عيب في التطبيق."))
            Q.note("تخطّي القاعة: السيرفر مش متاح (SERVER_OK=false)")
        if STALL[0] is None and server_ok:
            try:
                walk_rooms(rows)
            except Exception as exc:  # noqa: BLE001
                rows.append(("rooms_walk", "CRASH", str(exc)[:140]))
                Q.note("مسار القاعة وقع: %s" % exc)
        else:
            Q.note("تخطّي مسار القاعة: الهارنس واقف")
    finally:
        # الحساب مشترك بين الدفعات — بنمسحه في آخر دفعة بس.
        if args.batch == args.batches - 1:
            Q.fs_delete_doc(api_key, token, args.project, args.database, "users/" + uid)
            Q.delete_account(api_key, token)
        # بوّابة الاكتمال: كل مسار في الدفعة لازم يكون له صف في التقرير.
        # الرن اللي بيتقطع (ANR متكرر · STALL · timeout) كان بيسيب مسارات من غير
        # صفوف خالص، والتقرير يطلع «ناجح» وهو ناقص.
        expected_routes = list(batch_routes)
        seen_routes = {r[0] for r in rows}
        missing_routes = [rt for rt in expected_routes if rt not in seen_routes]
        for rt in missing_routes:
            rows.append((rt, "MISSING", "الرن وقف قبل الشاشة — مفيش صف ومفيش لقطة"))
        if missing_routes:
            Q.note("ناقص: %d مسار مالهمش صف (%s)"
                   % (len(missing_routes), ", ".join(missing_routes[:12])))
        # الحكم النهائي من **القرص** قبل ما الجدول يتكتب — عشان الجدول مايقولش OK
        # على صف مفيش وراه ملف (كان بيحصل مع account وonboarding).
        fixed = []
        ok_on_disk = 0
        for r, st, nt in rows:
            if st == "OK":
                dok, dwhy = disk_status(r)
                if not dok:
                    # الأب رجّع القاعدة: مفيش صورة = مفيش دليل. الاسم مش بيتحول
                    # لـOK لمجرد إن النص مقروء — بنميّزها FAIL(no-image) بس.
                    if r in ACCEPT_WITHOUT_FILE:
                        st, nt = "FAIL(no-image)", ("الصورة مش متاحة (%s) — النص المقروء: " % dwhy + nt)[:200]
                    else:
                        st, nt = "FAIL", ("مفيش صورة: " + dwhy + " · " + nt)[:180]

                else:
                    ok_on_disk += 1
            fixed.append((r, st, nt))
        rows[:] = fixed
        # ——— بوابة التغطية: كل مسار متوقع لازم يتسجّل OK، وإلا الرن يفشل ———
        seen_ok = set(r for r, st, nt in rows if st == "OK")
        expected_routes = batch_routes
        missing_routes = [r for r in expected_routes if r not in seen_ok]
        captured_routes = len(expected_routes) - len(missing_routes)
        Q.note("متوقع %d · اتسجّل %d · ناقص %d" % (len(expected_routes), captured_routes, len(missing_routes)))
        if missing_routes:
            Q.note("المسارات الناقصة: " + ", ".join(missing_routes))

        lines = ["| الشاشة | الحالة | ملاحظة |", "|---|---|---|"]
        _diag_head = True
        for r, s, n in rows:
            lines.append("| %s | %s | %s |" % (r, s, n.replace("|", "/")))
        bad = [r for r in rows if r[1] != "OK"]
        dialogs = [r for r in rows if r[1] in ("BAD", "DIALOG", "DUPLICATE", "STALL", "STUCK")]
        dialog_gate = bool(dialogs)
        lines.append("")
        lines.append("**متوقع %d · اتسجّل %d · ناقص %d**" % (len(expected_routes), captured_routes, len(missing_routes)))
        if missing_routes:
            lines.append("**ناقص:** " + "، ".join(missing_routes))

        lines.append("")
        try:
            n_png = len([f for f in os.listdir(Q.OUT) if f.lower().endswith(".png")])
        except OSError:
            n_png = -1
        bad = [r for r in rows if r[1] != "OK"]
        # قاعدة: «سليمة» = عدد ملفات PNG على القرص اللي حجمها > ٥ ك.ب.
        # رقم واحد من القرص، ومجموعه مايعديش عدد الملفات.
        n_png_ok = 0
        for f in os.listdir(Q.OUT) if os.path.isdir(Q.OUT) else []:
            if not f.lower().endswith(".png"):
                continue
            try:
                if os.path.getsize(os.path.join(Q.OUT, f)) >= MIN_PNG:
                    n_png_ok += 1
            except OSError:
                pass
        no_file = [r[0] for r in rows if r[1] == "OK"] + []
        lines.append("**صور سليمة على القرص (>٥ ك.ب): %d** · كل ملفات PNG: %d · الصفوف: %d · صفوف OK بلا ملف: %d · فيها مشكلة: %d"
                     % (n_png_ok, n_png, len(rows), len(rows) - ok_on_disk,
                        len([r for r in rows if r[1] != "OK"])))
        lines.append("")
        lines.append("**مسارات الهارنس: متوقع %d · اتسجّل %d · ناقص %d**"
                     % (len(expected_routes),
                        len(expected_routes) - len(missing_routes),
                        len(missing_routes)))
        # تشخيص آخر الرن: التطبيق سب المقدمة ليه؟ (رن ١٧ ساب المقدمة وcrash فاضي)
        try:
            _rc, resumed, _ = Q.sh("adb shell dumpsys activity activities | grep -m3 mResumedActivity")
            lines.append("")
            lines.append("### mResumedActivity في آخر الرن")
            lines.append("```")
            lines.extend([x for x in (resumed or "فاضي").splitlines() if x.strip()][:5])
            lines.append("```")
            _rc, tail, _ = Q.sh("adb logcat -d -t 20")
            lines.append("### آخر ٢٠ سطر من logcat")
            lines.append("```")
            lines.extend((tail or "فاضي").splitlines()[-20:])
            lines.append("```")
            Q.note("تشخيص آخر الرن: اتسجّل")
        except Exception as exc:  # noqa: BLE001
            Q.note("تشخيص آخر الرن ما اشتغلش: %s" % exc)

        crash = crash_log()
        if crash:
            lines.append("")
            lines.append("### crash buffer")
            lines.append("```")
            lines.extend(crash.splitlines()[-60:])
            lines.append("```")
            Q.note("crash buffer: %d سطر" % len(crash.splitlines()))
        else:
            lines.append("")
            lines.append("### crash buffer: فاضي")
            Q.note("crash buffer: فاضي — مفيش كراش")
        if DIAG:
            lines.append("")
            lines.append("### تشخيص")
            for d in DIAG:
                lines.append("- " + d.replace("|", "/"))
        p = os.path.join(Q.OUT, "screens_report%s.txt"
                         % (("_b%d" % args.batch) if args.batches > 1 else ""))
        with open(p, "w", encoding="utf-8") as f:
            f.write("\n".join(lines) + "\n")
        Q.note("التقرير: %s" % p)
        for line in lines:
            Q.note(line)
        if dialog_gate or missing_routes or STALL[0] is not None:
            if STALL[0] is not None:
                Q.note("فشل: الهارنس وقف على %s — الشاشة: %s"
                       % (STALL[0][0], STALL[0][1]))
            Q.note("فشل: %d من %d صورة مش صالحة — BAD أو DUPLICATE (%s)"
                   % (len(dialogs), len(rows), ", ".join(r[0] for r in dialogs[:12])))
            exit_code = 1
            if missing_routes:
                Q.note("فشل: %d مسار من %d مش متسجل (%s)" % (len(missing_routes), len(expected_routes), ", ".join(missing_routes[:12])))

        # بوّابة الفشل: أي صف مش OK بيفشّل الرن — مش بس BAD/DUPLICATE/STALL.
        # كان FAIL وCRASH وNOT_OPEN وEMPTY بيعدّوا والرن يقول «ناجح».
        # الاستثناء الوحيد: SKIP وSKIP_SERVER (شروط بيئة مش عيب شاشة).
        # STUCK بيفشّل الرن زي أي فشل تاني.
        non_ok = [r for r in rows if r[1] not in ("OK", "SKIP", "SKIP_SERVER")]
        if non_ok:
            Q.note("فشل: %d صف مش OK (%s)"
                   % (len(non_ok), ", ".join("%s=%s" % (r[0], r[1]) for r in non_ok[:15])))
            exit_code = 1
        if missing_routes:
            Q.note("فشل: %d مسار مالوش لقطة (%s)"
                   % (len(missing_routes), ", ".join(missing_routes[:15])))
            exit_code = 1
    return exit_code


if __name__ == "__main__":
    sys.exit(main())

# تشغيل رن الصور على كوميت 1003 + دفعة 07+08 (بعد إصلاح login_methods).

# تشغيل رن الصور بعد رجوع اللوجو وإصلاح الـimports.

# رن الصور على التجميعة النهائية (22-24 + صور الجولة + الهارنس المصحح).

# رن الصور بعد إصلاح `},.semantics` (BATCH-22/23/24).

# رن الصور بعد إصلاح الفاصلة وPdfToImages.

# تشغيل رن الصور — الكومپايل عدّى في build-check 52928658799.

# ملاحظة (CI): الراوتس home / ai / exam_simulator / plans / challenge_rooms
# هي اللي بتغذّي صور الجولة في app/src/main/assets/tour/ —
# اللقطة بتطلع بعرض ١٠٨٠ من محاكي Nexus 5X، وبتتقص مربع ١٠٨٠×١٠٨٠.
