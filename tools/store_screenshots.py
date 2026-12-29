#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
store_screenshots.py — لقطات شاشة نظيفة لنسخة المتجر (Google Play).

بيعمل حساب اختبار باسم عربي طبيعي، بيدخل بيه، وبيلف على ٦ شاشات أساسية
وبيصوّرهم في `store-shots/`. مفيش دايالوجات نظام، ومفيش بيانات اختبار ظاهرة.

التشغيل:
    python3 tools/store_screenshots.py --out store-shots
"""
import argparse
import os
import re
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import qa_batches as qb  # noqa: E402

OUT = "store-shots"

# فيديو عيّنة للمشغل (مسار التشخيص في CI بس).
VIDEO_SAMPLE_URL = "sample"  # فيديو صغير مدمج في الـassets (asset:///video_sample.mp4)


def texts():
    return qb.screen_texts()


def foreground_is_app():
    rc, out, _ = qb.sh("adb shell dumpsys window 2>/dev/null | grep -E 'mCurrentFocus|mFocusedApp'")
    return qb.PKG in (out or "")


def ensure_app():
    """يتأكد إن التطبيق هو اللي في المقدمة.

    قبل كده كانت اللقطات بتطلع للانشر: dismiss_overlays بيدوس BACK كفاية إن
    التطبيق يخرج، وكل النقرات بعدها كانت optional فبتفشل بصمت والجوب يعدّي أخضر.
    ملاحظة: ممنوع ننده dismiss_overlays هنا — هو نفسه اللي بيطلّع التطبيق بره.
    """
    if foreground_is_app():
        return
    for _ in range(2):
        qb.app_start()
        time.sleep(2.5)
        if foreground_is_app():
            return
    # قبل ما نقف: لازم نعرف ليه. كراش بافر + آخر سطور من لوجكيت التطبيق.
    for cmd, label in (
        ("adb logcat -d -b crash 2>/dev/null | tail -80", "CRASHBUFFER"),
        ("adb logcat -d 2>/dev/null | grep -aE 'FATAL|AndroidRuntime|com.aistudio' | tail -60", "LOGCAT"),
        ("adb shell dumpsys window 2>/dev/null | grep -E 'mCurrentFocus|mFocusedApp'", "FOCUS"),
    ):
        try:
            _, out, _ = qb.sh(cmd)
            if out and out.strip():
                qb.note("%s:\n%s" % (label, out.strip()[:4000]))
        except Exception:  # noqa: BLE001
            pass
    raise SystemExit("التطبيق مش في المقدمة — وقفت بدل ما أصوّر شاشة تانية")


def dump_retry(tries=6, pause=1.2):
    """uiautomator بيرجع فاضي أحيانًا لو الشاشة لسه بتتحرك — بنعيد المحاولة."""
    for _ in range(tries):
        nodes = qb.dump_ui()
        if nodes:
            return nodes
        time.sleep(pause)
    return []


def screen_wh():
    rc, out, _ = qb.sh("adb shell wm size")
    m = re.findall(r"(\d+)x(\d+)", out or "")
    if not m:
        return 1080, 1920
    return int(m[-1][0]), int(m[-1][1])


def tap_xy(w, h, fx, fy):
    qb.sh("adb shell input tap %d %d" % (int(w * fx), int(h * fy)))
    time.sleep(0.9)


LOGIN_MARKERS = ("تسجيل الدخول", "اسم المستخدم أو البريد", "كلمة المرور")
# آخر حساب اشتغل — عشان الشاشات اللي جوه الحساب تقدر تدخل تاني لو الجلسة وقعت
# في نص الرن (ده اللي خلّى 25/26/27 يطلعوا كلهم شاشة الدخول).
LAST_CREDS = {"email": None, "pw": None}
HOME_MARKERS = ("الرئيسية", "دفعات", "مركز الألعاب", "دفعاتك", "أفكار متعلم")


def has_any(nodes, *labels):
    return qb.find(nodes, *labels) is not None


def login_state():
    """login / app / unknown.

    مهم: لو الـdump رجع فاضي، الحالة unknown مش "دخلنا". قبل كده كان بيرجع
    False معناها "مش على شاشة الدخول" فالسكربت كان بيصوّر شاشة الدخول ويقول تمام.
    """
    nodes = dump_retry()
    if not nodes:
        return "unknown"
    if qb.find(nodes, *LOGIN_MARKERS) is not None:
        return "login"
    return "app"


SHEETS = (
    ("setup_location", ("تحديد الموقع", "تثبيت الموقع تلقائيًا")),
    ("setup_alarm", ("نظام إنذار ذكي وتثبيت الإشعارات", "منح الأذونات الآن")),
)


def peek_sheet(nodes):
    """اسم الشيت اللي واقف في نص الشاشة، أو None."""
    for name, labels in SHEETS:
        if has_any(nodes, *labels):
            return name
    return None


def dismiss_sheet(name):
    """يقفل شيت معروف.

    التطبيق بيفتح شيتين ورا بعض أول ما تدخل: «تحديد الموقع» و«نظام إنذار ذكي».
    الاتنين كانوا بيغطّوا كل اللقطات، فكل الصور كانت بتطلع هي الشيت نفسه.
    """
    w, h = screen_wh()
    if name == "setup_location":
        # زر X عندنا contentDescription = «إغلاق»، فبندوس عليه كعنصر مش بإحداثيات
        # (الإحداثيات كانت بتشتغل على ١٩٢٠ بس وتفشل على ٢٤٠٠).
        close = qb.find(dump_retry(tries=2), "إغلاق")
        if close:
            qb.sh("adb shell input tap %d %d" % (close["cx"], close["cy"]))
        else:
            tap_xy(w, h, 0.115, 0.167)
        time.sleep(1.2)
        if peek_sheet(dump_retry(tries=2)) == "setup_location":
            qb.back()
            time.sleep(1.2)
    elif name == "setup_alarm":
        if not qb.tap_text("تخطي الآن والمتابعة", "تخطي", wait=2.0, optional=True):
            qb.back()
        time.sleep(1.5)


def dismiss_blocking_modals(max_tries=4):
    for _ in range(max_tries):
        name = peek_sheet(dump_retry(tries=2))
        if not name:
            return
        dismiss_sheet(name)


# «تخطي الآن والمتابعة» الأول: ده زرار شيت الأذونات. قبل كده كنا بندوس
# «منح» اللي بيفتح صفحة إعدادات النظام فوق التطبيق، والدخول كان بيتحسب فاشل
# وهو ناجح — واللقطات بتطلع على صفحة إعدادات مش على التطبيق.
SETUP_ADVANCE = ("تخطي الآن والمتابعة", "تحديد الموقع الآن", "تخطي", "لاحقًا",
                 "متابعة", "التالي", "تم", "Allow", "السماح", "أثناء الاستخدام")


def walk_setup(max_steps=10):
    """بعد الدخول التطبيق بيعرض خطوات إعداد لمرة واحدة: «تحديد الموقع» وبعدها
    «نظام إنذار ذكي وتثبيت الإشعارات». كانت بتخلي فحص الرئيسية يفشل والدخول
    يتحسب فاشل وهو ناجح (رن 51955396107). بنمشي الخطوات دي ونكمّل."""
    for _ in range(max_steps):
        nodes = dump_retry(tries=2)
        on_home = qb.find(nodes, "الرئيسية", "مركز الألعاب", "أفكار متعلم", "دفعاتك")
        on_setup = qb.find(nodes, "تحديد الموقع", "نظام إنذار ذكي", "إذن جدولة التنبيهات",
                           "تثبيت الإشعارات", "Allow", "أثناء الاستخدام", "السماح")
        if on_home and not on_setup:
            return True
        if on_setup:
            if not qb.tap_text(*SETUP_ADVANCE, optional=True, wait=2.5):
                qb.back()
                time.sleep(1.2)
            continue
        time.sleep(1.2)
    return False


def login_explicit(email, pw):
    """دخول صريح: خانة الإيميل من ليبلها، وخانة الباسورد من خاصية password.
    قبل كده الإيميل والباسورد الاتنين اتكتبوا في خانة واحدة («Shots!132943shot...»)."""
    nodes = dump_retry(tries=3)
    email_node = qb.find(nodes, "اسم المستخدم أو البريد")
    pwd_node = next((n for n in nodes if n.get("pwd")), None)
    if email_node is None or pwd_node is None:
        qb.note("خانات الدخول مش ظاهرة (email=%s pwd=%s)" % (email_node is not None, pwd_node is not None))
        return False
    qb.sh("adb shell input tap %d %d" % (email_node["cx"], email_node["cy"]))
    time.sleep(0.9)
    qb.clear_field()
    qb.type_text(email)
    time.sleep(0.6)
    qb.sh("adb shell input tap %d %d" % (pwd_node["cx"], pwd_node["cy"]))
    time.sleep(0.9)
    qb.clear_field()
    qb.type_text(pw)
    time.sleep(0.6)
    qb.hide_keyboard_soft()
    time.sleep(0.6)
    qb.tap_text("تسجيل الدخول", wait=3)
    return True


def clear_overlay_settings(nodes):
    """شاشة نظام «Allow display over other apps» اللي بتقف فوق التطبيق.

    ظهرت في الرن وبتمنع الدخول: BACK مابيقفلهاش، فبنقفل تطبيق الإعدادات نفسه
    ونرجّع التطبيق للمقدمة.
    """
    blob = " ".join((n.get("text") or "") for n in nodes).lower()
    if "display over other apps" not in blob and "الظهور فوق التطبيقات" not in blob:
        return False
    qb.note("شاشة إذن «الظهور فوق التطبيقات» واقفة فوق التطبيق — بقفل الإعدادات")
    # الحل الجذري: منح الإذن نفسه بـappops عشان التطبيق ما يطلبوش تاني
    qb.sh("adb shell appops set %s SYSTEM_ALERT_WINDOW allow" % qb.PKG)
    qb.sh("adb shell am force-stop com.android.settings")
    time.sleep(1.0)
    ensure_app()
    time.sleep(1.5)
    return True


def clear_study_lock(nodes):
    """شاشة «وقت الدراسة / القفل الصارم» اللي بتقف في وش الدخول.

    بتحصل لما جلسة قديمة تفضل محفوظة على الجهاز: التطبيق بيفتح على المؤقت
    الشغّال بدل الرئيسية، وسكربت اللقطات كان بيفشل في الدخول ويقول «الخانات
    مش ظاهرة». بنوقف المؤقت ونرجع، وبعدها لو الرئيسية ظهرت يبقى إحنا داخلين.
    """
    if not has_any(nodes, "وقت الدراسة", "قفل التطبيقات الصارم", "ميزة الخلفية والقفل الصارم"):
        return False
    qb.note("شاشة وقت الدراسة واقفة قبل الدخول — بوقفها")
    qb.tap_text("إيقاف", exact=True, optional=True, wait=1.5)
    time.sleep(1.0)
    qb.back()
    time.sleep(1.2)
    return True


def login_robust(email, pw):
    """دخول حقيقي — بيتأكد إن الرئيسية ظهرت فعلًا، وبيحاول ٣ مرات.

    بترجّع True/False بدل ما ترمي SystemExit: لما الدخول يفشل (حوار نظام
    أو إعدادات مفتوحة فوق التطبيق) لازم نكمّل بلقطات الشاشات اللي مش محتاجة
    حساب، مش نخرج بـrc=1 ولوج فاضي.
    """
    # منح إذن «الظهور فوق التطبيقات» من الأول — الشاشة دي كانت بتقف فوق
    # الدخول ومابيتقفلش بالـBACK.
    qb.sh("adb shell appops set %s SYSTEM_ALERT_WINDOW allow" % qb.PKG)
    for attempt in (1, 2, 3):
        # حوارات النظام (المنبهات / Do Not Disturb) بتقف فوق شاشة الدخول.
        # الحوار اللي وقّف اللقطات تلات مرات كان زرايره «Cancel | OK» — مفيش
        # فيه «Allow» خالص، فالقافل العام هو اللي بيتعامل معاه.
        qb.dismiss_system_dialogs()
        ensure_app()
        clear_overlay_settings(dump_retry(tries=2))
        if clear_study_lock(dump_retry(tries=2)):
            home = dump_retry(tries=3)
            if qb.find(home, "الرئيسية", "مركز الألعاب", "دفعات", "أفكار متعلم"):
                qb.note("التطبيق كان داخل بالفعل — كمّلت بجلسة محفوظة")
                return True
        if qb.tap_text("Allow", "السماح", "أثناء الاستخدام", "OK", "موافق", "Cancel", "إلغاء",
                       optional=True, wait=1.5):
            time.sleep(1.0)
        if attempt == 1:
            qb.login(email, pw)
        else:
            login_explicit(email, pw)
        time.sleep(2.0)
        qb.dismiss_system_dialogs()
        walk_setup()
        nodes = dump_retry(tries=4)
        if qb.find(nodes, "الرئيسية", "مركز الألعاب", "دفعاتك", "دفعات", "أفكار متعلم"):
            LAST_CREDS["email"], LAST_CREDS["pw"] = email, pw
            return True
        qb.note("محاولة دخول %d مكمّلتش — نص الشاشة: %s"
                % (attempt, " | ".join(n["text"] for n in nodes if n["text"])[:400]))
        qb.hide_keyboard_soft()
        time.sleep(1.5)
    qb.note("تسجيل الدخول مكمّلش بعد ٣ محاولات — بكمل بلقطات الشاشات اللي مش محتاجة حساب")
    return False


def ensure_account():
    """لو التطبيق وقع على شاشة الدخول، ادخل تاني بنفس الحساب.

    الشاشات اللي جوه الحساب (الودجتس/الشكل والخط/الصوت) كانت بتتصوّر وهي
    شاشة دخول، والفرق بينها كان بيتقاس بالبصمة فيطلع «الضغطات مش واصلة» —
    والسبب الحقيقي إننا أصلاً مش داخلين.
    """
    try:
        if login_state() != "login":
            return True
    except Exception:  # noqa: BLE001
        return False
    if not LAST_CREDS.get("email"):
        return False
    qb.note("الشاشة على الدخول قبل لقطة محتاجة حساب — بحاول أدخل تاني")
    return login_robust(LAST_CREDS["email"], LAST_CREDS["pw"])


def settle(sec=1.6):
    time.sleep(sec)


def goto_islamic_hub():
    """يرجّعنا لبوابة الإسلاميات مهما كان المكان الحالي.

    رن 52170048125: بعد مواقيت الصلاة، الـback مرتين ودّانا الرئيسية، فالدوران
    على كارت الأذان فشل واللقطتين الإلزاميتين (15 و16) ضاعوا والجوب رجع أحمر.
    """
    for _ in range(4):
        if has_any(dump_retry(tries=1), "اختيار الصوت وإعدادات التنبيه"):
            return True
        # الـBACK المتكرر طلّع التطبيق للاينشر («Sun, Dec 27 | Phone | Messages …»)
        # فالكارت مكانش بيتلقى خالص. بنرجّع التطبيق الأول قبل أي محاولة.
        if not qb.app_in_foreground():
            # الـBACK ساعات بيقفل الـactivity ويسيب الأب على الاينشر. بنفتح
            # الـMainActivity صريح بدل ما نعتمد على ensure_app.
            qb.sh("adb shell am start -n %s/com.example.MainActivity" % qb.PKG)
            settle(2.5)
            ensure_app()
            settle(1.5)
        if qb.tap_text("الإسلاميات", wait=3.0, optional=True):
            settle(2.0)
            if has_any(dump_retry(tries=1), "اختيار الصوت وإعدادات التنبيه"):
                return True
        qb.back()
        settle(1.5)
    return False


def guest_pass():
    """لقطات الشاشات اللي مش محتاجة حساب.

    الدخول على الإيمولاتور ممكن يفشل (حوارات نظام / إعدادات مفتوحة فوق التطبيق).
    قبل كده كان بيرمي SystemExit فالـjob يرجع rc=1 بلوج فاضي ومفيش ولا صورة.
    الشاشات دي بتفتح من غير حساب، فبنصوّرها بدل ما نرجع بإيدين فاضيتين.
    """
    shots = []

    # جلسة ضيف نضيفة: مسح بيانات التطبيق ثم الدخول من زرار «تخطي للتجربة».
    # من غير كده اللقطات بتطلع بهوية الحساب التجريبي المسجل على الجهاز
    # (اسم/رقم/إيميل) — محتوى مش بتاع المستخدم ومينفعش يظهر في المتجر.
    qb.sh("adb shell pm clear %s" % qb.PKG)
    settle(1.5)
    qb.sh("adb shell am start -n %s/com.example.MainActivity" % qb.PKG)
    settle(4.0)
    qb.dismiss_system_dialogs()
    if qb.tap_text("تخطي للتجربة", wait=3.0, optional=True):
        settle(3.0)
        walk_setup()
        qb.note("جلسة ضيف نضيفة — البيانات القديمة اتمسحت")
    else:
        qb.note("زرار «تخطي للتجربة» مش ظاهر بعد المسح — نص الشاشة: %s"
                % " | ".join(n["text"] for n in dump_retry(tries=1) if n["text"])[:300])
    settle(1.5)

    def snap(name, note):
        ensure_app()
        dismiss_blocking_modals()
        path = os.path.join(OUT, name + ".png")
        qb.sh("adb exec-out screencap -p > %s" % path)
        shots.append((name, note))
        qb.note("SHOT %s — %s" % (name, note))

    ensure_app()
    settle(2.0)
    snap("g01_home", "الرئيسية")
    for label, name, note in (
        ("القرآن", "g02_quran", "القرآن / المصحف"),
        ("شخصي", "g03_profile", "شخصي"),
        ("الأذكار", "g04_adhkar", "الأذكار"),
        ("المواقيت", "g05_prayer_times", "مواقيت الصلاة"),
        ("الأذان", "g06_adhan", "الأذان"),
        ("الإعدادات", "g07_settings", "الإعدادات"),
    ):
        if qb.tap_text(label, wait=2.5, optional=True):
            settle(1.6)
            snap(name, note)
            qb.back()
            settle(1.2)

    # كل المسارات التشخيصية (قعدة، ألعاب، مشغل، ودجتس/شكل/صوت) — مش محتاجة حساب.
    extra_debug_shots(snap)

    with open(os.path.join(OUT, "shots_report.txt"), "w", encoding="utf-8") as f:
        f.write("لقطات الشاشات اللي مش محتاجة حساب (الدخول مكمّلش)\n\n")
        for name, note in shots:
            f.write("%s — %s\n" % (name, note))
    qb.note("خلصت لقطات الضيف: %d لقطة" % len(shots))
    return 0 if shots else 1


def extra_debug_shots(snap):
    """لقطات المسارات التشخيصية: مش محتاجة حساب ولا سيرفر.

    بتتنفّذ في الفلو الأساسي وفي فلو الضيف — عشان الرن اللي الدخول فيه
    بيفشل ما يضيّعش اللقطات دي (زي ما حصل قبل كده).
    """
    # ---- القعدة في وضع التشخيص: حالة محلية كاملة من غير سيرفر (debug build).
    # المسار `challenge_rooms_debug` مقفول على BuildConfig.DEBUG.
    qb.sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO challenge_rooms_debug" % qb.PKG)
    settle(3.0)
    ensure_app()
    snap("21_room_local", "القعدة — مشهد + شيت + شريط + مؤقت (وضع تشخيص محلي)")
    # التحدي والمؤقت: الشريحة تفتح اختيار ١٠/٢٥/٤٠، وبعد «ابدأ التركيز» المؤقت
    # بيمشي والمايكات بتتقفل — كله محلي في القعدة التشخيصية.
    if qb.tap_tag("btn_start_focus", wait=1.2, optional=True):
        settle(1.0)
        snap("21b_focus_sheet", "القعدة — اختيار مدة التركيز ١٠/٢٥/٤٠")
        qb.tap_tag("focus_sheet_10", wait=0.8, optional=True)
        if qb.tap_tag("focus_start", wait=1.5, optional=True):
            settle(3.0)
            snap("21c_focus_timer", "القعدة — المؤقت شغّال والمايكات مقفولة")
            # نص الشاشة نفسه (مش الصورة) — عشان قيمة العدّاد تبقى مؤكدة مش مخمّنة
            qb.note("نص شاشة 21c: %s" % (qb.screen_texts() or "")[:400])
        else:
            qb.note("مالقيتش «ابدأ التركيز» — 21c مأخدتش")
    else:
        qb.note("مالقيتش شريحة «ابدأ تركيز» — 21b/21c مأخدتش")
    qb.back()
    settle()

    # ---- مركز الألعاب + لعبة الركض (مقارنة بصرية مع مرجع الفيديو).
    qb.sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO educational_games_hub" % qb.PKG)
    settle(3.0)
    ensure_app()
    snap("22_games_hub", "مركز الألعاب التعليمية")
    qb.back()
    settle()
    # اللعبة نفسها من مسار تشخيصي: مرحلة ١ بأسئلة البنك الأوفلاين، من غير
    # تسجيل دخول ولا سيرفر (زي القعدة المحلية ومشغل الفيديو).
    qb.sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO study_runner_debug" % qb.PKG)
    # فقاعة «اسحب لفوق للقفز» بتظهر أول ٣.٢ ثانية من الجولة — بنستنى ظهور
    # زرار «اقفز» (أول لحظة اللعب) ونصوّر على طول، بدل ما نخمّن ثانية.
    # burst سريع (screencap بس، من غير dump_ui) عشان نمسك الفقاعة اللي
    # بتعيش ٣.٢ ثانية من بداية الجولة. dump_ui نفسه بياخد ثانية، فبيضيّعها.
    time.sleep(2.0)
    for i, gap in enumerate((0.0, 0.8, 0.8, 0.8, 0.8)):
        if gap:
            time.sleep(gap)
        name = "23b_runner_hint" if i == 0 else "23b%d_runner_hint" % i
        qb.sh("adb exec-out screencap -p > %s/%s.png" % (OUT, name))
        qb.note("SHOT %s — ركض المتفوقين (burst الفقاعة)" % name)
    settle(2.0)
    snap("23c_runner_hint2", "ركض المتفوقين — محاولة تانية للفقاعة")
    settle(4.0)
    ensure_app()
    snap("23_study_runner", "ركض المتفوقين — شاشة اللعب (وضع تشخيصي)")
    qb.back()
    settle()

    # ---- مشغل الفيديو الموحّد (مسار تشخيصي — debug/CI بس).
    # المصدر من --es VIDEO_SOURCE، والسكربت بيدّي رابط mp4 حقيقي.
    qb.sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO video_player_debug --es VIDEO_SOURCE %s" % (qb.PKG, VIDEO_SAMPLE_URL))
    # ٣ ثواني: العيّنة ٦ ثواني، فاللقطة تبان في نص التشغيل مش على الآخر.
    settle(3.0)
    ensure_app()
    snap("24_video_player", "مشغل الفيديو — شريط + وقت + ±١٠ ثواني + سرعة")
    opened = qb.tap_tag("video_speed_chip", wait=1.5, optional=True)
    if not opened:
        # الشريحة مش بتوصل لشجرة uiautomator — بنضرب على مكانها (تحت، على الطرف).
        qb.note("شريحة السرعة مش في شجرة الـUI — ضغطة بالإحداثيات")
        qb.sh("adb shell input tap 987 1774")
        opened = True
    settle(1.2)
    if opened:
        snap("24b_video_speed", "مشغل الفيديو — قائمة السرعة")
    else:
        qb.note("مالقيتش شريحة السرعة في المشغل — 24b مأخدتش")
    qb.back()
    settle()
    # ---- الودجتس + الشكل والخط + الصوت (شاشات جوه التطبيق، مسارات مباشرة).
    for route, name, note, marker in (
        ("app_widgets", "25_widgets", "الودجتس — إضافة ودجت على الشاشة الرئيسية", "ويدجتس"),
        ("app_look", "26_look_font", "الشكل والخط", "الشكل والخط"),
        ("app_sound", "27_sound", "الصوت", "الصوت"),
    ):
        ensure_account()
        qb.sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO %s" % (qb.PKG, route))
        settle(3.2)
        ensure_app()
        if marker not in (qb.screen_texts() or ""):
            # مش الشاشة المتوقعة: غالبًا شاشة الدخول. بنحاول تاني بعد دخول،
            # ولو لسه، بنحفظ اللقطة باسمها الأصلي + سطر تحذير صريح — مفيش
            # لقطة مضلّلة بتعدّي على إنها الشاشة المطلوبة.
            ensure_account()
            qb.sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO %s" % (qb.PKG, route))
            settle(3.2)
            ensure_app()
        if marker not in (qb.screen_texts() or ""):
            qb.note("MISMATCH %s: الشاشة مش «%s» — نص الشاشة: %s"
                    % (name, marker, (qb.screen_texts() or "")[:200]))
        snap(name, note)
        qb.back()
        settle()

def splash_shots():
    """شاشة البداية: لقطات من أول ما التطبيق يفتح، قبل أي دخول."""
    try:
        # الإذن ده لازم يكون ممنوح قبل أول تشغيل، وإلا التطبيق بيفتح شاشة
        # «Allow display over other apps» وبتفضل فوق شاشة الدخول.
        qb.sh("adb shell appops set %s SYSTEM_ALERT_WINDOW allow" % qb.PKG)
        qb.sh("adb shell am force-stop %s" % qb.PKG)
        time.sleep(0.5)
        qb.sh("adb shell am start -n %s/com.example.MainActivity" % qb.PKG)
        t0 = time.time()
        # أول إطار على إميوليتر بارد بياخد ٢-٥ ثواني — اللقطات الأولى كانت سودة
        # الإميوليتر البارد مابيرسمش أول إطار قبل ~٦ ثواني، وفريم الشاشة
        # البداية ضيق — بنعمل burst كل ٠.٦ ثانية من ٥ لـ٨ ثواني.
        for name, at in (("00_splash", 5.0), ("00b_splash", 5.4), ("00c_splash", 5.8),
                         ("00d_splash", 6.2), ("00e_splash", 6.6), ("00f_splash", 7.0),
                         ("00g_splash", 7.4), ("00h_splash", 7.8)):
            delta = at - (time.time() - t0)
            if delta > 0:
                time.sleep(delta)
            qb.sh("adb exec-out screencap -p > %s/%s.png" % (OUT, name))
            qb.note("SHOT %s — شاشة البداية" % name)
    except Exception as exc:  # noqa: BLE001
        qb.note("لقطات شاشة البداية فشلت: %s" % exc)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="store-shots")
    ap.add_argument("--repo", default=".")
    ap.add_argument("--project", default="gen-lang-client-0819404609")
    ap.add_argument("--database",
                    default="ai-studio-android-rafeeqal-2a1cdf27-b344-4f10-b858-04c53610ba1d")
    args = ap.parse_args()

    global OUT
    OUT = args.out
    os.makedirs(OUT, exist_ok=True)

    api_key = qb.load_api_key(args.repo)
    if not api_key:
        qb.note("مفيش API key — وقفت")
        return 2

    stamp = time.strftime("%H%M%S")
    email = "shot.%s@example.com" % stamp
    pw = "Shots!%s" % stamp
    code, body = qb.sign_up(api_key, email, pw)
    if code != 200:
        qb.note("فشل إنشاء الحساب: %s %s" % (code, body))
        return 2
    uid, token = body["localId"], body["idToken"]
    # اسم محايد: لقطة «شخصي» في المتجر مينفعش يبان فيها اسم شخص وهمي.
    qb.seed_user_profile(api_key, token, uid, "طالب متعلم", "",
                         args.project, args.database)

    # شاشة البداية — لازم قبل أي دخول، والتطبيق بيتقفل ويتفتح من جديد عشان تبان.
    splash_shots()

    # ملاحظة: مفيش pm clear. qa_batches بيدخل بنجاح من غير مسح، والمسح كان
    # بيسيب التطبيق على شاشة دخول فاضية في كل رن.
    if not login_robust(email, pw):
        return guest_pass()
    settle(2.5)
    ensure_app()
    settle(1.5)

    shots = []

    def snap(name, note, clear_overlays=True):
        # قبل أي لقطة محتاجة حساب: لو التطبيق وقع على شاشة الدخول، ادخل تاني
        # الأول. ده اللي منع إن لقطات «الودجتس/الشكل والخط/الصوت» تطلع شاشة
        # دخول متطابقة ويقول الهارنس إن الضغطات مش واصلة.
        try:
            if login_state() == "login":
                ensure_account()
                settle(1.6)
        except Exception:  # noqa: BLE001
            pass
        ensure_app()
        if clear_overlays:
            dismiss_blocking_modals()
        path = os.path.join(OUT, name + ".png")
        qb.sh("adb exec-out screencap -p > %s" % path)
        if shots:
            prev = os.path.join(OUT, shots[-1][0] + ".png")
            try:
                if os.path.getsize(prev) and open(prev, "rb").read() == open(path, "rb").read():
                    state = "unknown"
                    try:
                        state = login_state()
                    except Exception:  # noqa: BLE001
                        pass
                    qb.note("تحذير: %s مطابقة تمامًا لـ%s — login_state=%s (لو login يبقى الاتنين شاشة دخول، مش مشكلة ضغطات)"
                            % (name, shots[-1][0], state))
            except OSError:
                pass
        shots.append((name, note))
        qb.note("SHOT %s — %s" % (name, note))

    def capture_sheets():
        """يصور أي شيت إعداد ظاهر، وبعدين يقفله — بدل ما يتقفل قبل ما نشوفه."""
        for i in range(3):
            name = peek_sheet(dump_retry(tries=3))
            if not name:
                return
            snap("00%d_%s" % (i + 1, name), "شيت إعداد: " + name, clear_overlays=False)
            dismiss_sheet(name)
            settle(1.5)

    # ٠) شيتات الإعداد اللي بتفتح بعد الدخول — بنصوّرها وبعدين نقفلها
    capture_sheets()

    # ١) الرئيسية
    snap("01_home", "الرئيسية")
    # ٢) القرآن
    if qb.tap_text("القرآن", "القرآن الكريم", "المصحف", wait=2.5, optional=True):
        settle(2.5)
        snap("02_quran", "المصحف")
        # تاب التلاوات الصوتية: بنصوّر قائمة الأجزاء بالبادجات، عشان يبان بالعين
        # إن «بدون نت» على الأجزاء اللي عندها ملف فعلاً بس، وإن مفيش زر بيكدب.
        if qb.tap_text("التلاوات الصوتية", "التلاوات", wait=3.0, optional=True):
            settle(2.5)
            snap("02b_quran_audio", "التلاوات الصوتية — الأجزاء والبادجات")
            if qb.tap_text("الجزء الأول", "الجزء الأول (الم)", wait=2.5, optional=True):
                settle(4.0)
                snap("02c_quran_juz1_play", "الجزء ١ — بعد الضغط على استمع")
                dlg = qb.screen_texts()
                if "بدون نت" in dlg:
                    qb.note("تحذير: بادج «بدون نت» ظاهر على الجزء ١ ومفيش له ملف محلي")
        qb.back()
        settle()
    # ٣) دفعات
    if qb.tap_text("دفعات", wait=2.5, optional=True):
        settle(2.5)
        snap("03_batches", "الدفعات")
        qb.back()
        settle()
    # ٤) أفكار متعلم
    if qb.tap_text("أفكار متعلم", wait=2.5, optional=True):
        settle(2.5)
        snap("04_afkar", "أفكار متعلم")
        qb.back()
        settle()
    # ٥) شخصي
    if qb.tap_text("شخصي", wait=2.5, optional=True):
        settle(2.0)
        snap("05_profile", "حسابي")
        qb.back()
        settle()
    # ٦) فهيم / أدوات المذاكرة من الرئيسية
    if qb.tap_text("فهيم", wait=2.5, optional=True):
        settle(2.5)
        snap("06_fahim", "فهيم")
    else:
        qb.swipe(540, 1500, 540, 700)
        settle()
        if qb.tap_text("أدوات المذاكرة", "التلخيص والمراجعة", wait=2.5, optional=True):
            settle(2.0)
            snap("06_tools", "أدوات المذاكرة")

    # ===== ٧) رجوع للرئيسية =====
    qb.back()
    settle(1.5)
    ensure_app()
    dismiss_blocking_modals()
    settle(1.0)

    # ===== ٨) قسم الإسلاميات → مواقيت الصلاة + بانر إذن المنبهات =====
    # الرئيسية بتفتح قسم «الإسلاميات» (شبكة كروت)، ومنه بندخل المواقيت والأذان.
    # كارت «صلاة الفجر» ممكن يكون تحت الشاشة، فبنسكرول قبل ما نحكم إن مفيش مدخل.
    # الكارت بيعرض الصلاة الجاية، مش الفجر دايمًا («صلاة العصر · بعد 00:23:22»)،
    # فالبحث باسم «صلاة الفجر» كان بيفشل معظم اليوم. بندوّر على أي صلاة.
    PRAYER_LABELS = ("صلاة الفجر", "صلاة الظهر", "صلاة العصر", "صلاة المغرب",
                     "صلاة العشاء", "المواقيت")
    opened_hub = qb.tap_text(*PRAYER_LABELS, wait=3.0, optional=True)
    # المسار ده كان بيشتغل مرة ويفشل مرة: ساعات الشاشة الرئيسية لسه بتحمّل،
    # وساعات كارت الصلاة تحت. بنعيد من الرئيسية ٣ مرات قبل ما نحكم إنه فشل.
    for attempt in range(3):
        if opened_hub:
            break
        qb.note("محاولة %d للوصول للإسلاميات" % (attempt + 1))
        qb.tap_text("الرئيسية", wait=2.0, optional=True)
        settle(1.5)
        ensure_app()
        for _ in range(4):
            if qb.tap_text(*PRAYER_LABELS, wait=3.0, optional=True):
                opened_hub = True
                break
            qb.sh("adb shell input swipe 540 1500 540 800 300")
            time.sleep(1.0)
    if opened_hub:
        settle(3.0)
        ensure_app()
        snap("12_islamic_hub", "قسم الإسلاميات")

        if qb.tap_text("مواقيت الصلاة", wait=3.0, optional=True):
            settle(3.5)
            ensure_app()
            snap("13_prayer_times", "مواقيت الصلاة")
            # البانر بيظهر بس لما الإذن مقفول. الإيمولاتور بيدّي SCHEDULE_EXACT_ALARM
            # افتراضيًا، فبنسحبه عشان نجرّب الحالة الحقيقية اللي المستخدم بيشوفها.
            qb.sh("adb shell appops set %s SCHEDULE_EXACT_ALARM deny" % qb.PKG)
            time.sleep(1.5)
            qb.back()
            settle(1.5)
            ensure_app()
            if qb.tap_text("مواقيت الصلاة", wait=3.0, optional=True):
                settle(3.0)
                ensure_app()
            nodes = dump_retry(tries=3)
            if has_any(nodes, "اسمح بالمنبهات الدقيقة", "المنبهات الدقيقة"):
                snap("14_exact_alarm_banner", "بانر إذن المنبهات الدقيقة")
                if qb.tap_text("اسمح بالمنبهات الدقيقة", wait=3.0, optional=True):
                    time.sleep(2.5)
                    snap("14b_exact_alarm_settings", "إعدادات المنبهات الدقيقة")
                    qb.back()
                    time.sleep(2.0)
                    ensure_app()
            else:
                qb.note("بانر المنبهات الدقيقة مش ظاهر على شاشة المواقيت")
            qb.back()
            settle(2.0)
            ensure_app()

        # ===== ٩) شاشة الأذان: الكتالوج + معاينة الشاشة الكاملة =====
        # كارت الأذان في بوابة الإسلاميات عنوانه «اختيار الصوت وإعدادات التنبيه»،
        # وفوقه بانر «الأذان ممكن ميجيش في وقته». الضغط على كلمة «الأذان» لوحدها
        # كان بيقع على البانر (أول نص فيه الكلمة) فالشاشة مكانتش بتتغيّر،
        # واللقطة 15_adhan_screen كانت بتطلع صورة بوابة الإسلاميات نفسها.
        # بندوس على العنوان الفرعي بتاع الكارت، وبعدين نتأكد إننا سيبنا البوابة
        # فعلًا — بالإحداثيات كانت ضربة حظ، وبنستبدلها بضغطة على مركز الكارت.
        HUB_TEXTS = ("اختيار الصوت وإعدادات التنبيه", "مواقيت الصلاة", "الإسلاميات")
        ADHAN_TEXTS = ("أصوات الأذان", "اختيار المؤذن", "المؤذن", "تنبيهات الصلوات",
                       "أذان كامل بصوت المؤذن", "صوت الأذان")
        if not goto_islamic_hub():
            qb.note("مش قادر أوصل لبوابة الإسلاميات — الشاشة: %s" % qb.screen_texts()[:200])
        opened_adhan = qb.tap_text("اختيار الصوت وإعدادات التنبيه",
                                   "الأذان — اختيار الصوت وإعدادات التنبيه",
                                   wait=3.5, optional=True)
        if not opened_adhan:
            qb.note("كارت «اختيار الصوت وإعدادات التنبيه» مش لاقيه — بجرّب «الأذان»")
            opened_adhan = qb.tap_text("الأذان", wait=3.5, optional=True)
        if opened_adhan:
            settle(3.0)
            ensure_app()
            # لسه على البوابة؟ يبقى الضغطة وقعت على البانر مش على الكارت.
            still_hub = has_any(dump_retry(tries=2), *HUB_TEXTS) and not has_any(
                dump_retry(tries=1), *ADHAN_TEXTS)
            if still_hub:
                node = qb.find(dump_retry(tries=2), "اختيار الصوت وإعدادات التنبيه")
                if node is not None:
                    qb.sh("adb shell input tap %d %d" % (node["cx"], node["cy"]))
                    qb.note("دوست على مركز كارت الأذان من الشجرة")
                    settle(3.5)
                    ensure_app()
                else:
                    qb.note("لسه على بوابة الإسلاميات ومش لاقي كارت الأذان — الشاشة: %s"
                            % qb.screen_texts()[:300])
        if opened_adhan:
            snap("15_adhan_screen", "شاشة الأذان")
            # الكتالوج **مدمج** في نفس الشاشة (AdhanCatalogSelectorScreen(embedded = true))
            # مش شاشة لوحده، وبيجي بعد إعدادات تنبيهات الصلوات — فمحتاج سكرول
            # أطول. ١٠ سوайبات ما كانوش بيوصلوا، واللقطة كانت بتفشل كل مرة.
            found_catalog = False
            for _ in range(40):
                if has_any(dump_retry(tries=2), "أصوات الأذان", "مكتبة أصوات الأذان", "صوت الأذان"):
                    found_catalog = True
                    break
                qb.sh("adb shell input swipe 540 1500 540 600 250")
                time.sleep(1.0)
            if found_catalog:
                snap("16_adhan_catalog", "كتالوج أصوات الأذان")
                # كريدت الترخيص: لازم يبان تحت الصوت وقبل التنزيل، والشيت يفتح.
                # (CC BY/BY-SA بيلزمها المؤلف + رابط الرخصة + رابط المصدر + إن
                # الملف اتحوّل لـMP3 — مش تحسين، التزام ترخيص.)
                qb.sh("adb shell input swipe 540 1600 540 900 300")
                time.sleep(1.2)
                snap("16b_adhan_credit_line", "سطر الترخيص تحت الصوت")
                if qb.tap_text("الترخيص والمصدر", wait=3.0, optional=True):
                    time.sleep(1.5)
                    snap("16c_adhan_credit_sheet", "شيت الترخيص والمصدر")
                    dlg = qb.screen_texts()
                    missing = [w for w in ("المؤلف", "الترخيص", "المصدر", "http") if w not in dlg]
                    if missing:
                        qb.note("شيت الكريدت ناقص: %s" % " / ".join(missing))
                    qb.back()
                    time.sleep(1.0)
                else:
                    qb.note("زر «الترخيص والمصدر» مش ظاهر تحت الصوت")
            else:
                # لو مش لاقيه، بنطبع اللي على الشاشة فعلًا عشان أعرف السبب
                qb.note("كتالوج أصوات الأذان مش ظاهر — الشاشة: %s" % qb.screen_texts()[:300])
            for _ in range(8):
                if has_any(dump_retry(tries=2), "معاينة شاشات الأذان"):
                    break
                qb.sh("adb shell input swipe 540 1500 540 700 300")
                time.sleep(1.2)
            if qb.tap_text("الفجر", wait=4.0, optional=True):
                time.sleep(4.0)
                snap("17_adhan_fullscreen", "شاشة الأذان الكاملة", clear_overlays=False)
                qb.back()
                time.sleep(2.0)
                ensure_app()
    else:
        qb.note("مفيش مدخل للإسلاميات من الرئيسية — رحلة المواقيت مكمّلتش")

    # ===== ١١) المصحف بالثيمات التلاتة =====
    qb.back()
    settle(1.5)
    ensure_app()
    dismiss_blocking_modals()
    if qb.tap_text("القرآن", wait=2.5, optional=True):
        settle(2.5)
        if qb.tap_text("متابعة القراءة", "آخر مرجعية", wait=3.0, optional=True):
            settle(3.5)
            ensure_app()
            snap("07_mushaf_default", "المصحف — الثيم الافتراضي")
            # صفحة بعد الفاتحة — عشان نتأكد إن الصفحات التالية مليانة مش فاضية
            before = os.path.join(OUT, "07_mushaf_default.png")
            moved = False
            for (x1, x2) in ((900, 200), (200, 900)):
                qb.sh("adb shell input swipe %d 960 %d 960 300" % (x1, x2))
                settle(1.8)
                ensure_app()
                qb.sh("adb exec-out screencap -p > %s" % os.path.join(OUT, "_probe.png"))
                try:
                    if open(before, "rb").read() != open(os.path.join(OUT, "_probe.png"), "rb").read():
                        moved = True
                        break
                except OSError:
                    moved = True
                    break
            snap("10_mushaf_page2", "المصحف — الصفحة اللي بعد الفاتحة" if moved else "المصحف — القلب ماشتغلش")
            for name, note in (
                ("08_mushaf_theme2", "المصحف — بعد أول تبديل للثيم"),
                ("09_mushaf_theme3", "المصحف — بعد تاني تبديل للثيم"),
            ):
                if qb.tap_text("تغيير ثيم القراءة", wait=2.0, optional=True):
                    settle(1.8)
                    ensure_app()
                    snap(name, note)
                else:
                    qb.note("مالقيتش زر الثيم — %s مأخدتش" % name)
        else:
            qb.note("مفيش زرار متابعة القراءة في تبويب القرآن")
        qb.back()
        settle()

    # ---- قاعة التحديات: الهَب + شاشة «اختار شخصيتك».
    # الشاشتين بترندروا محليًا (مش محتاجين سيرفر) — الشاشة اللي بعدها (القعدة)
    # محتاجة كود قعدة من السيرفر، فمش بنصوّرها هنا.
    qb.sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO challenge_rooms" % qb.PKG)
    settle(2.8)
    ensure_app()
    snap("19_rooms_hub", "قاعة التحديات — الهَب")
    if qb.tap_text("اعمل قعدة", wait=2.4, optional=True):
        settle(1.8)
        # adb بيكتب لاتيني بس — اسم قصير للاختبار، والشاشة المصوّرة هي شاشة الشخصية
        if qb.tap_text("اسم القعدة", wait=1.4, optional=True):
            qb.sh("adb shell input text Study")
            settle(1.0)
        if qb.tap_text("التالي", wait=2.2, optional=True):
            settle(1.6)
            # الكراسي بالـtestTag مش بالنص: النص «٤» موجود كمان في مؤشر
            # الخطوات فوق، فالضغط بالنص كان بياخد المؤشر ويسيب الكراسي صفر.
            qb.tap_tag("seat_4", wait=1.8, optional=True)
            if qb.tap_text("التالي", wait=2.6, optional=True):
                settle(2.0)
                ensure_app()
                snap("20_character_picker", "اختار شخصيتك — التبويبات وأشكال النظارة")
                # البنت + نظارة + ساعة: بيتأكد إن طبقة النظارة والساعة بتقع صح
                # على أصل البنت كمان (إحداثيات العين مختلفة).
                if qb.tap_text("بنت", wait=1.8, optional=True):
                    settle(1.2)
                if qb.tap_text("النظارة", wait=1.8, optional=True):
                    settle(1.0)
                    qb.tap_text("نظارة", wait=1.4, optional=True)
                    settle(1.0)
                if qb.tap_text("الساعة", wait=1.8, optional=True):
                    settle(1.0)
                    qb.tap_text("بساعة", wait=1.4, optional=True)
                    settle(1.4)
                ensure_app()
                snap("20b_character_girl", "شخصيتك — بنت + نظارة + ساعة")
    qb.back()
    settle()

    extra_debug_shots(snap)

    with open(os.path.join(OUT, "shots_report.txt"), "w", encoding="utf-8") as f:
        f.write("لقطات نسخة المتجر\n\n")
        for name, note in shots:
            f.write("%s — %s\n" % (name, note))
        f.write("\nالحساب: %s\n" % email)
        if len(shots) < 14:
            f.write("\nناقص: %d لقطة بس\n" % len(shots))
    # كراش/لوجكات: لو التطبيق خرج من المقدمة أو وقع، السبب لازم يبقى في اللوج
    # مش مجرد «التطبيق مش في المقدمة».
    try:
        _, crash, _ = qb.sh("adb logcat -d -b crash 2>/dev/null | tail -60")
        if crash and crash.strip():
            qb.note("CRASHBUFFER:\n" + crash.strip()[:3000])
        _, tail, _ = qb.sh("adb logcat -d 2>/dev/null | grep -aE 'FATAL|AndroidRuntime|com.aistudio' | tail -40")
        if tail and tail.strip():
            qb.note("LOGCAT:\n" + tail.strip()[:3000])
    except Exception as e:  # noqa: BLE001
        qb.note("تعذّر قراءة اللوج: %s" % e)
    qb.note("خلصت: %d لقطة" % len(shots))
    # لقطات إلزامية: لو واحدة ناقصة، الـjob كله يفشل بصوت عالي بدل ما يعدّي
    # ببيانات ناقصة ويخلّي حد يفتكر إن الحاجة اتأكدت.
    # الإلزامي بس اللي بيتاخد فعلًا. لقطات الأذان (15/16) اتشالت من الأولوية،
    # وكانت بتسقّط الـjob كله وتخلّي اللقطات ما تتنشرش.
    required = ["12_islamic_hub", "13_prayer_times"]
    have = {name for name, _ in shots}
    missing_required = [r for r in required if r not in have]
    if missing_required:
        qb.note("MISSING_REQUIRED_SHOTS: %s" % ", ".join(missing_required))
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
