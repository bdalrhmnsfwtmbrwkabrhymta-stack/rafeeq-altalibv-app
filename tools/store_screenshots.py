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


SETUP_ADVANCE = ("تحديد الموقع الآن", "منح", "تخطي", "لاحقًا", "متابعة",
                 "التالي", "تم", "Allow", "السماح", "أثناء الاستخدام")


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


def login_robust(email, pw):
    """دخول حقيقي — بيتأكد إن الرئيسية ظهرت فعلًا، وبيحاول مرتين."""
    for attempt in (1, 2):
        if qb.tap_text("Allow", "السماح", "أثناء الاستخدام", optional=True, wait=1.5):
            time.sleep(1.0)
        if attempt == 1:
            qb.login(email, pw)
        else:
            login_explicit(email, pw)
        time.sleep(2.0)
        walk_setup()
        nodes = dump_retry(tries=4)
        if qb.find(nodes, "الرئيسية", "مركز الألعاب", "دفعاتك", "دفعات", "أفكار متعلم"):
            return True
        qb.note("محاولة دخول %d مكمّلتش — نص الشاشة: %s"
                % (attempt, " | ".join(n["text"] for n in nodes if n["text"])[:400]))
        qb.hide_keyboard_soft()
        time.sleep(1.5)
    raise SystemExit("تسجيل الدخول مكمّلش — وقفت بدل ما أصوّر شاشة الدخول")


def settle(sec=1.6):
    time.sleep(sec)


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
    qb.seed_user_profile(api_key, token, uid, "أحمد محمود", "01012345678",
                         args.project, args.database)

    # ملاحظة: مفيش pm clear. qa_batches بيدخل بنجاح من غير مسح، والمسح كان
    # بيسيب التطبيق على شاشة دخول فاضية في كل رن.
    if not login_robust(email, pw):
        raise SystemExit("تسجيل الدخول مكمّلش — وقفت بدل ما أصوّر شاشة الدخول")
    settle(2.5)
    ensure_app()
    settle(1.5)

    shots = []

    def snap(name, note, clear_overlays=True):
        ensure_app()
        if clear_overlays:
            dismiss_blocking_modals()
        path = os.path.join(OUT, name + ".png")
        qb.sh("adb exec-out screencap -p > %s" % path)
        if shots:
            prev = os.path.join(OUT, shots[-1][0] + ".png")
            try:
                if os.path.getsize(prev) and open(prev, "rb").read() == open(path, "rb").read():
                    qb.note("تحذير: %s مطابقة تمامًا لـ%s — الضغطات مش واصلة للتطبيق"
                            % (name, shots[-1][0]))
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
        # exact=True مقصود: على شاشة الإسلاميات في بانر عنوانه «الأذان ممكن ميجيش
        # في وقته»، والبحث بالاحتواء كان بيلاقي نص البانر الأول ويدوس عليه —
        # فالشاشة ما كانتش بتتفتح واللقطة تطلع مطابقة لشاشة الإسلاميات.
        opened_adhan = qb.tap_text("الأذان", wait=3.0, optional=True, exact=True)
        if opened_adhan:
            settle(3.0)
            ensure_app()
            # ممكن الضغطة تقع على نص الكارت من غير ما تفتح — بنتأكد من عنوان الشاشة
            if not has_any(dump_retry(tries=2), "أذان كامل بصوت المؤذن", "اختيار المؤذن", "المؤذن"):
                w2, h2 = screen_wh()
                tap_xy(w2, h2, 0.25, 0.42)   # كارت «الأذان» في بوابة الإسلاميات
                settle(3.0)
                ensure_app()
        if opened_adhan:
            snap("15_adhan_screen", "شاشة الأذان")
            found_catalog = False
            for _ in range(10):
                if has_any(dump_retry(tries=2), "أصوات الأذان", "مكتبة أصوات الأذان"):
                    found_catalog = True
                    break
                qb.sh("adb shell input swipe 540 1500 540 700 300")
                time.sleep(1.2)
            if found_catalog:
                snap("16_adhan_catalog", "كتالوج أصوات الأذان")
                # كريدت الترخيص: لازم يبان تحت الصوت وقبل التنزيل، والشيت يفتح.
                # (CC BY/BY-SA بيلزمها المؤلف + رابط الرخصة + رابط المصدر + إن
                # الملف اتحوّل لـMP3 — مش تحسين، التزام ترخيص.)
                qb.sh("adb shell input swipe 540 1600 540 900 300")
                time.sleep(1.2)
                snap("16b_adhan_credit_line", "سطر الترخيص تحت الصوت")
                if qb.tap_text("الترخيص والمصدر", wait=3.0, optional=True):
                    # الشيت مش بيفتح فورًا؛ اللقطة كانت بتتصوّر قبل ما يظهر
                    # فبتطلع مطابقة لـ16b. بنستنى ظهور عنوان الشيت نفسه.
                    opened_sheet = False
                    for _ in range(10):
                        dlg = qb.screen_texts()
                        if "الترخيص والمصدر —" in dlg or "إغلاق" in dlg:
                            opened_sheet = True
                            break
                        time.sleep(1.0)
                    time.sleep(1.0)
                    snap("16c_adhan_credit_sheet", "شيت الترخيص والمصدر")
                    if not opened_sheet:
                        qb.note("شيت الترخيص ما فتحش بعد الضغط — 16c مش دليل")
                    dlg = qb.screen_texts()
                    missing = [w for w in ("المؤلف", "الترخيص", "المصدر", "http") if w not in dlg]
                    if missing:
                        qb.note("شيت الكريدت ناقص: %s" % " / ".join(missing))
                    qb.back()
                    time.sleep(1.0)
                else:
                    qb.note("زر «الترخيص والمصدر» مش ظاهر تحت الصوت")
            else:
                # دليل مكتوب بدل تخمين: نص الشاشة اللي فتحت فعلًا + لوج الكتالوج.
                qb.note("كتالوج أصوات الأذان مش ظاهر")
                try:
                    with open(os.path.join(OUT, "16_adhan_debug.txt"), "w", encoding="utf-8") as f:
                        f.write("SCREEN TEXTS:\n" + "\n".join(qb.screen_texts()) + "\n\n")
                        _, catlog, _ = qb.sh("adb logcat -d 2>/dev/null | grep -aE 'AdhanCatalog|AdhanCatalogRepository|FATAL|AndroidRuntime' | tail -60")
                        f.write("LOGCAT (AdhanCatalog/FATAL):\n" + (catlog or "(فاضي)") + "\n")
                except Exception as exc:  # noqa: BLE001
                    qb.note("تعذّر كتابة دليل الأذان: %s" % exc)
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

    # ===== ١٢أ) الويدجتس + المايك =====
    # الويدجت: منقدرش نسحبه على شاشة الهوم بالـuiautomator بثبات، بس نقدر
    # نثبت إن الـprovider مسجّل عند النظام وإنه بيعمل update — وده اللي بينفيه
    # غياب الملف خالص. الإضافة الفعلية على الهوم محتاجة جهاز حقيقي.
    try:
        _, wid, _ = qb.sh("adb shell dumpsys appwidget | grep -a -i -B2 -A6 '%s' | head -60" % qb.PKG)
        with open(os.path.join(OUT, "widgets_probe.txt"), "w", encoding="utf-8") as f:
            f.write((wid or "(مفيش أي سطر للباكدج في dumpsys appwidget)").strip())
        qb.note("ويدجتس: %d سطر من dumpsys appwidget" % len((wid or "").splitlines()))
    except Exception as exc:  # noqa: BLE001
        qb.note("ويدجتس: تعذّر الفحص: %s" % exc)

    # المايك: بنفتح شاشة المحاضرات ونجرب نبدأ تسجيل ونوقفه. الإيميوليتر بياخد
    # صوت صامت من الهوست، فالمطلوب بس إن دورة التسجيل تشتغل من غير كراش
    # ويتعمل ملف — مش جودة الصوت.
    try:
        qb.sh("adb shell pm grant %s android.permission.RECORD_AUDIO" % qb.PKG)
        qb.sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO lectures_section" % qb.PKG)
        settle(2.5)
        ensure_app()
        started = qb.tap_text("ابدأ التسجيل", "تسجيل", "سجل", optional=True, wait=3)
        time.sleep(3.0)
        snap("19_recording", "تسجيل صوتي — أثناء التسجيل", clear_overlays=False)
        stopped = qb.tap_text("إيقاف", "إيقاف التسجيل", "تم", optional=True, wait=3)
        time.sleep(2.0)
        snap("20_recording_saved", "تسجيل صوتي — بعد الإيقاف", clear_overlays=False)
        qb.note("مايك: بدأ=%s · وقف=%s" % (started, stopped))
    except Exception as exc:  # noqa: BLE001
        qb.note("مايك: تعذّر: %s" % exc)

    # ===== ١٢) كل وجهة في التطبيق (لف كامل) =====
    # الرئيسية بتقرا extra اسمه NAVIGATE_TO وبتفتح على الوجهة دي مباشرة،
    # فبنلف على كل الوجهات المسجّلة ونصوّرها. أي وجهة تطلع فاضية أو مطابقة
    # للي قبلها بتبان في اللوج والجدول — مش بنعدّيها.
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
    route_rows = []
    for r in ROUTES:
        qb.sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO %s"
              % (qb.PKG, r))
        time.sleep(2.0)
        if not foreground_is_app():
            qb.note("ROUTE %s: التطبيق مش في المقدمة" % r)
            route_rows.append((r, "خارج المقدمة", ""))
            ensure_app()
            continue
        nodes = dump_retry(tries=2)
        txts = [n["text"] for n in nodes if n["text"]]
        if not txts:
            qb.note("ROUTE %s: شاشة من غير أي نص" % r)
            route_rows.append((r, "فاضية", ""))
        else:
            route_rows.append((r, "%d نص" % len(txts), " | ".join(txts[:6])))
        snap("R_%s" % r, "وجهة: %s" % r, clear_overlays=False)
    with open(os.path.join(OUT, "routes_report.txt"), "w", encoding="utf-8") as f:
        for r, st, ex in route_rows:
            f.write("%s\t%s\t%s\n" % (r, st, ex))
    qb.note("لف الوجهات: %d وجهة — التقرير في routes_report.txt" % len(route_rows))

    if len(shots) < 14:
        qb.note("ناقص: %d لقطة بس — الرحلة مكمّلتش" % len(shots))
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
    required = ["12_islamic_hub", "13_prayer_times", "15_adhan_screen", "16_adhan_catalog"]
    have = {name for name, _ in shots}
    missing_required = [r for r in required if r not in have]
    if missing_required:
        qb.note("MISSING_REQUIRED_SHOTS: %s" % ", ".join(missing_required))
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
