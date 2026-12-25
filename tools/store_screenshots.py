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


def on_login_screen():
    nodes = qb.dump_ui()
    return qb.find(nodes, "تسجيل الدخول", "اسم المستخدم أو البريد", "كلمة المرور") is not None


def login_robust(email, pw):
    """تسجيل دخول مضمون، ولو فشل بيسيب دليل (صورة + UI dump) بدل ما يعدّي بصمت."""
    qb.login(email, pw)
    for _ in range(3):
        if not on_login_screen():
            return True
        qb.hide_keyboard()
        time.sleep(1.0)
        nodes = qb.dump_ui()
        button = None
        for n in nodes:
            if "Button" in n.get("cls", "") and qb.find([n], "تسجيل الدخول", "دخول"):
                button = n
                break
        if button is not None:
            qb.sh("adb shell input tap %d %d" % (button["cx"], button["cy"]))
        else:
            qb.tap_text("تسجيل الدخول", "دخول", wait=3)
        time.sleep(4.5)
        qb.complete_profile_if_asked()

    if on_login_screen():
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

    qb.sh("adb shell pm clear %s" % qb.PKG)
    time.sleep(2.5)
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
