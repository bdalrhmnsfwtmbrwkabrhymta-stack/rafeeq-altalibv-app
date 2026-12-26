#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
tts_check.py — فحص صوت السيرفر من داخل جلسة مسجّلة على المحاكي.

بيعمل حساب تجريبي، بيسجّل دخول بيه في التطبيق، بيفتح شاشة «الصوت»، بيختار
«صوت السيرفر»، بيدوس «جرّب»، وبعدها بيسحب لوج ServerSpeech + لقطة شاشة.
الهدف: نعرف بالدليل إن التطبيق طلب `/tts` فعلًا (tts ok) ولا رجع لصوت الجهاز
(tts http=… أو no session token).

الاستخدام:
    python3 tools/tts_check.py --out features-shots
"""
import argparse
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import qa_batches as qb  # noqa: E402

ACTIVITY = "com.example.MainActivity"


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", default="features-shots")
    args = parser.parse_args()
    os.makedirs(args.out, exist_ok=True)
    os.makedirs("qa-batches", exist_ok=True)

    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    api_key = qb.load_api_key(root)
    stamp = time.strftime("%H%M%S")
    email = "qa.sup.%s@example.com" % stamp
    password = "Qa!%s" % stamp

    signup_ok = False
    try:
        qb.sign_up(api_key, email, password)
        signup_ok = True
    except Exception as exc:  # noqa: BLE001
        print("sign_up failed: %s" % exc)

    # بنمسح بيانات التطبيق ونبدأ من الأول عشان شاشة تسجيل الدخول تظهر
    # (الرحلة اللي قبلنا بتدخل «وضع الضيف» ومفيش منها خروج للحساب).
    wiped = False
    try:
        qb.sh("adb shell pm clear %s" % qb.PKG)
        wiped = True
        time.sleep(2.0)
        qb.app_start()
        time.sleep(3.0)
    except Exception as exc:  # noqa: BLE001
        print("reset failed: %s" % exc)

    logged_in = False
    try:
        logged_in = qb.login(email, password)
    except Exception as exc:  # noqa: BLE001
        print("login failed: %s" % exc)
    print("SIGNUP=%s RESET=%s LOGIN=%s email=%s" % (signup_ok, wiped, logged_in, email))

    # شاشة «استكمال بيانات الحساب» بتمنع أي تنقل — بنكملها بنفسنا
    profile_done = False
    try:
        if qb.find(qb.dump_ui(), "استكمال بيانات الحساب", "تأكيد والمتابعة"):
            fields = sorted([n for n in qb.dump_ui() if "EditText" in n["cls"]], key=lambda n: n["cy"])
            for idx, value in enumerate(["QA Student", "01000000000"][: len(fields)]):
                qb.sh("adb shell input tap %d %d" % (fields[idx]["cx"], fields[idx]["cy"]))
                time.sleep(0.8)
                qb.type_text(value)
                time.sleep(0.6)
                qb.hide_keyboard()
            qb.tap_when("تأكيد والمتابعة", timeout=12, wait=4)
            profile_done = not bool(qb.find(qb.dump_ui(), "استكمال بيانات الحساب"))
    except Exception as exc:  # noqa: BLE001
        print("profile completion failed: %s" % exc)
    print("PROFILE_DONE=%s" % profile_done)

    # بعد الدخول فيه شيتات إعداد بتغطي الشاشة — بنقفلها
    try:
        qb.dismiss_setup_sheets()
    except Exception as exc:  # noqa: BLE001
        print("dismiss sheets: %s" % exc)

    # بنفضّي اللوج عشان اللي نقراه يبقى من المحاولة دي بس
    qb.sh("adb logcat -c")

    qb.sh("adb shell am start -n %s/%s -e NAVIGATE_TO app_sound" % (qb.PKG, ACTIVITY))
    time.sleep(3.5)
    on_sound = qb.wait_for("الصوت", "صوت الشرح", timeout=20)
    qb.sh(
        "adb shell screencap -p /sdcard/tts_after_login.png && "
        "adb pull /sdcard/tts_after_login.png %s/15_tts_after_login.png" % args.out
    )
    print("sound screen: %s" % on_sound)
    picked = qb.tap_text("صوت السيرفر", wait=1.5, optional=True)
    tried = qb.tap_text("جرّب", wait=2.0, optional=True)
    print("picked server voice=%s tapped try=%s" % (picked, tried))
    time.sleep(9.0)

    qb.sh("timeout 25 adb logcat -d -s ServerSpeech:I > %s/tts_signed_log.txt 2>&1" % args.out)
    qb.sh(
        "adb shell screencap -p /sdcard/tts_signed.png && "
        "adb pull /sdcard/tts_signed.png %s/14_tts_signed.png" % args.out
    )

    lines = []
    log_path = os.path.join(args.out, "tts_signed_log.txt")
    if os.path.exists(log_path):
        with open(log_path, encoding="utf-8", errors="replace") as fh:
            lines = [l.strip() for l in fh if "ServerSpeech" in l][-8:]

    with open(os.path.join(args.out, "tts_check.txt"), "w", encoding="utf-8") as fh:
        fh.write("SIGNUP=%s RESET=%s LOGIN=%s email=%s\n" % (signup_ok, wiped, logged_in, email))
        fh.write("PROFILE_DONE=%s\n" % profile_done)
        fh.write("SOUND_SCREEN=%s PICKED_SERVER=%s TAPPED_TRY=%s\n" % (on_sound, picked, tried))
        fh.write("\n".join(lines) + "\n")

    print("\n".join(lines))
    return 0


if __name__ == "__main__":
    sys.exit(main())
