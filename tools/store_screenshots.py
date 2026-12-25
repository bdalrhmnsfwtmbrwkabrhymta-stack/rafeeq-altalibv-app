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


def login_robust(email, pw):
    """تسجيل دخول مضمون.

    qb.login بيعتمد على uiautomator dump، والـdump بيرجع فاضي أحيانًا فبيفشل
    من غير ما يكتب حاجة. هنا بنعيد المحاولة، ولو الشجرة لسه مش متاحة بنستخدم
    إحداثيات الشاشة النسبية لشاشة الدخول.
    """
    w, h = screen_wh()
    for _ in range(4):
        state = login_state()
        if state == "app":
            return True
        if state == "unknown":
            time.sleep(3.0)
            continue

        nodes = dump_retry()
        email_field = next((n for n in nodes if "EditText" in n.get("cls", "") and not n.get("pwd")), None)
        pwd_field = next((n for n in nodes if n.get("pwd")), None)

        if email_field is not None and pwd_field is not None:
            qb.sh("adb shell input tap %d %d" % (email_field["cx"], email_field["cy"]))
            time.sleep(0.7)
            qb.sh("adb shell input text '%s'" % email)
            time.sleep(0.5)
            qb.sh("adb shell input tap %d %d" % (pwd_field["cx"], pwd_field["cy"]))
            time.sleep(0.7)
            qb.sh("adb shell input text '%s'" % pw.replace(" ", "%s"))
            time.sleep(0.5)
        else:
            # شاشة الدخول معروفة الشكل: الإيميل فوق، الباسورد تحت، الزرار تحتهم.
            tap_xy(w, h, 0.5, 0.380)
            qb.sh("adb shell input text '%s'" % email)
            time.sleep(0.6)
            tap_xy(w, h, 0.5, 0.478)
            qb.sh("adb shell input text '%s'" % pw.replace(" ", "%s"))
            time.sleep(0.6)

        qb.hide_keyboard()
        time.sleep(1.0)

        nodes = dump_retry()
        button = None
        for n in nodes:
            if "تسجيل الدخول" in (n.get("text") or ""):
                button = n
                break
        if button is not None:
            qb.sh("adb shell input tap %d %d" % (button["cx"], button["cy"]))
        else:
            tap_xy(w, h, 0.5, 0.649)
        time.sleep(6.0)
        qb.complete_profile_if_asked()

    if login_state() != "app":
        try:
            qb.sh("adb exec-out screencap -p > %s/debug_login.png" % OUT)
            rc, xml, _ = qb.sh("adb shell uiautomator dump /sdcard/dbg.xml >/dev/null 2>&1; adb shell cat /sdcard/dbg.xml")
            with open(os.path.join(OUT, "debug_login.xml"), "w", encoding="utf-8") as f:
                f.write(xml or "")
        except Exception:
            pass
        return False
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

    shots = []

    def snap(name, note):
        ensure_app()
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
