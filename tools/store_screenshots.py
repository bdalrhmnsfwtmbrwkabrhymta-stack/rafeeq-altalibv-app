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


def dismiss_blocking_modals(max_tries=3):
    """يقفل أي مودال واقف في نص الشاشة.

    التطبيق بيفتح مودال «تحديد الموقع» أول ما تدخل، وده كان بيخلي كل لقطة
    تطلع هي المودال نفسه. بنقفل بزر X (إحداثيات ثابتة) وبعدين BACK.
    """
    w, h = screen_wh()
    for _ in range(max_tries):
        nodes = dump_retry(tries=2)
        if not has_any(nodes, "تحديد الموقع", "تثبيت الموقع تلقائيًا", "اختر مدينتك"):
            return
        tap_xy(w, h, 0.11, 0.169)   # زر X في المودال
        time.sleep(1.2)
        if has_any(dump_retry(tries=2), "تحديد الموقع"):
            qb.back()
            time.sleep(1.2)


def login_robust(email, pw):
    """دخول مضمون.

    اللي كان بيحصل: الضغطة على خانة الباسورد كانت بتقع في خانة الإيميل،
    فالإيميل والباسورد الاتنين بيتكتبوا في نفس الخانة والتطبيق يرفض الدخول
    («كلمة المرور يجب أن تكون 6 أحرف على الأقل»). الحل: بعد كتابة الإيميل
    ننقل التركيز بـTAB بدل ما نحسب إحداثيات تاني.
    """
    w, h = screen_wh()
    qb.app_start()
    time.sleep(6.0)

    # الإيميل
    tap_xy(w, h, 0.5, 0.410)
    qb.sh("adb shell input text '%s'" % email)
    time.sleep(0.8)
    # ننقل للباسورد بـTAB
    qb.sh("adb shell input keyevent 61")
    time.sleep(0.8)
    qb.sh("adb shell input text '%s'" % pw.replace(" ", "%s"))
    time.sleep(0.8)
    qb.hide_keyboard()
    time.sleep(1.2)

    # زرار الدخول: من الـdump لو متاح، وإلا إحداثيات
    nodes = dump_retry()
    button = None
    for n in nodes:
        if "تسجيل الدخول" in (n.get("text") or ""):
            button = n
            break
    if button is not None:
        qb.sh("adb shell input tap %d %d" % (button["cx"], button["cy"]))
    else:
        tap_xy(w, h, 0.5, 0.731)
    time.sleep(9.0)
    qb.complete_profile_if_asked()
    time.sleep(2.0)
    return True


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
    dismiss_blocking_modals()

    shots = []

    def snap(name, note):
        ensure_app()
        dismiss_blocking_modals()
        path = os.path.join(OUT, name + ".png")
        qb.sh("adb exec-out screencap -p > %s" % path)
        shots.append((name, note))
        qb.note("SHOT %s — %s" % (name, note))

    # ١) الرئيسية
    snap("01_home", "الرئيسية")
    # ٢) القرآن
    if qb.tap_text("القرآن", "القرآن الكريم", "المصحف", wait=2.5, optional=True):
        settle(2.5)
        snap("02_quran", "المصحف")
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

    # ===== رحلة الأذونات والأذان =====
    # ١) إذن الإشعارات (لو ظهر دايالوج النظام)
    nodes = dump_retry(tries=3)
    if has_any(nodes, "السماح", "Allow", "أذن"):
        snap("10_notifications_prompt", "طلب إذن الإشعارات")
        if qb.tap_text("السماح", "Allow", wait=2.5, optional=True):
            time.sleep(1.5)
            snap("11_notifications_granted", "بعد الموافقة على الإشعارات")

    # ٢) شاشة الإسلاميات/المواقيت + بانر الأذونات
    if qb.tap_text("الإسلاميات", "المواقيت", "الصلاة", wait=3.0, optional=True):
        settle(2.5)
        ensure_app()
        snap("12_prayer_screen", "شاشة المواقيت")
        nodes = dump_retry(tries=3)
        if has_any(nodes, "اسمح بالمنبهات الدقيقة", "Allow exact alarms"):
            snap("13_exact_alarm_banner", "بانر إذن المنبهات الدقيقة")
            if qb.tap_text("اسمح بالمنبهات الدقيقة", "Allow exact alarms", wait=3.0, optional=True):
                time.sleep(2.5)
                snap("14_exact_alarm_settings", "إعدادات المنبهات الدقيقة")
                qb.back()
                time.sleep(2.0)
        else:
            snap("13_exact_alarm_banner_missing", "البانر مش ظاهر")

        # ٣) كتالوج أصوات الأذان — بننزل لتحت لحد ما يبان
        for i in range(6):
            nodes = dump_retry(tries=2)
            if has_any(nodes, "مكتبة أصوات الأذان", "مكتبة أصوات"):
                break
            qb.sh("adb shell input swipe 540 1500 540 700 300")
            time.sleep(1.2)
        snap("15_adhan_catalog", "كتالوج أصوات الأذان")

        # ٤) شاشة الأذان الكاملة (معاينة الفجر)
        if qb.tap_text("الفجر", wait=3.5, optional=True):
            time.sleep(3.0)
            snap("16_adhan_fullscreen", "شاشة الأذان")
            qb.back()
            time.sleep(2.0)

    # ٧) المصحف بالثيمات التلاتة — من نفس الشاشة بزرار تبديل الثيم
    if qb.tap_text("القرآن", "القرآن الكريم", "المصحف", wait=2.5, optional=True):
        settle(2.5)
        opened = qb.tap_text("المصحف", "افتح المصحف", "اقرأ المصحف", "المصحف الشريف", "اقرأ", wait=3.0, optional=True)
        if opened:
            settle(3.0)
            ensure_app()
            snap("07_mushaf_default", "المصحف — الثيم الافتراضي")
            for name, note in (
                ("08_mushaf_theme2", "المصحف — بعد أول تبديل للثيم"),
                ("09_mushaf_theme3", "المصحف — بعد تاني تبديل للثيم"),
            ):
                if qb.tap_text("تغيير ثيم القراءة", wait=2.0, optional=True):
                    settle(1.5)
                    ensure_app()
                    snap(name, note)
        else:
            qb.note("مفيش زرار مصحف في تبويب القرآن — مفيش لقطات للمصحف")
        qb.back()
        settle()

    with open(os.path.join(OUT, "shots_report.txt"), "w", encoding="utf-8") as f:
        f.write("لقطات نسخة المتجر\n\n")
        for name, note in shots:
            f.write("%s — %s\n" % (name, note))
        f.write("\nالحساب: %s\n" % email)
    qb.note("خلصت: %d لقطة" % len(shots))
    return 0


if __name__ == "__main__":
    sys.exit(main())
