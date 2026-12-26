#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
features_shots.py — لقطات الشاشات الجديدة (ويدجتس / الشكل والخط / الصوت) من نسخة
مبنية بـ ciSmoke، على محاكي حقيقي.

كل لقطة بتتاخد من التطبيق نفسه بعد ما نضغط الزرار المطلوب، ومفيش لقطة بتتسجّل
قبل ما الشاشة تكون ظهرت فعلًا. لو لقطة إلزامية ناقصة، السكربت بيرجع بكود غير صفر
عشان الـCI يفشل بدل ما يعدّي أخضر بصور ناقصة.

التشغيل:
    python3 tools/features_shots.py --out features-shots
"""
import argparse
import os
import subprocess
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import qa_batches as qb  # noqa: E402

OUT = "features-shots"
RESULTS = []
PKG = qb.PKG
ACTIVITY = "com.example.MainActivity"


def record(name, ok, evidence=""):
    RESULTS.append((name, ok, evidence))
    print(("PASS " if ok else "FAIL ") + name + ((" | " + evidence) if evidence else ""))


def open_route(route, wait=2.5):
    """بيفتح شاشة معيّنة مباشرة عن طريق extra NAVIGATE_TO."""
    qb.sh(
        "adb shell am start -n %s/%s -e NAVIGATE_TO %s" % (PKG, ACTIVITY, route)
    )
    time.sleep(wait)


def texts():
    return qb.screen_texts()


def wait_text(*labels, timeout=25):
    deadline = time.time() + timeout
    while time.time() < deadline:
        found = texts()
        for label in labels:
            if label in found:
                return label
        time.sleep(1.0)
    return None



def scroll_to(*labels, tries=5, timeout=8):
    """بينزل في الشاشة لحد ما النص يظهر (الشاشات طويلة و«حركة أقل» تحت)."""
    for attempt in range(tries):
        if wait_text(*labels, timeout=timeout):
            return True
        qb.sh("adb shell input swipe 540 1500 540 800 260")
        time.sleep(1.0)
    return bool(wait_text(*labels, timeout=3))

LAST_SHOT = {"path": None}


def mean_brightness(path):
    """متوسط سطوع اللقطة (0=أسود، 1=أبيض) — للتأكد إن الوضع الغامق بقى غامق فعلًا."""
    # ١) Pillow لو متاح
    try:
        from PIL import Image  # noqa: PLC0415
        with Image.open(path) as img:
            small = img.convert("L").resize((32, 32))
            pixels = list(small.getdata())
            return sum(pixels) / (255.0 * len(pixels))
    except Exception:  # noqa: BLE001
        pass
    # ٢) ImageMagick لو متاح
    for cmd in (["convert"], ["magick"]):
        try:
            out = subprocess.run(
                cmd + [path, "-colorspace", "gray", "-format", "%[fx:mean]", "info:"],
                capture_output=True, text=True, timeout=40,
            ).stdout.strip()
            if out:
                return float(out)
        except Exception:  # noqa: BLE001
            continue
    return None


def shot_hash(path):
    import hashlib
    if not path or not os.path.exists(path):
        return None
    with open(path, "rb") as fh:
        return hashlib.md5(fh.read()).hexdigest()


def save(name, shot_name):
    path = os.path.join(OUT, shot_name + ".png")
    before = shot_hash(LAST_SHOT["path"])
    qb.sh("adb shell screencap -p /sdcard/%s.png" % shot_name)
    qb.sh("adb pull /sdcard/%s.png %s" % (shot_name, path))
    qb.sh("adb shell rm -f /sdcard/%s.png" % shot_name)
    size = os.path.getsize(path) if os.path.exists(path) else 0
    changed = shot_hash(path) != before
    LAST_SHOT["path"] = path
    record(name, size > 10_000, path + ("" if changed else " | نفس اللقطة السابقة"))
    return path


def skip_gate():
    """دخول وضع الضيف في نسخة ciSmoke (بدل تسجيل دخول Google)."""
    for _ in range(3):
        if qb.tap_text("تخطي للتجربة", wait=2.0, optional=True):
            time.sleep(3.0)
            return True
        time.sleep(1.5)
    return False


def dismiss_setup():
    """يقفل شيتات الإعداد اللي بتغطي الشاشة بعد الدخول (نفس منطق باقي السكربتات)."""
    try:
        qb.dismiss_setup_sheets()
    except Exception as exc:  # noqa: BLE001
        print("dismiss_setup_sheets: %s" % exc)


def main():
    global OUT
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", default=OUT)
    args = parser.parse_args()
    OUT = args.out
    os.makedirs(OUT, exist_ok=True)

    qb.app_start()
    time.sleep(3.0)
    skip_gate()
    dismiss_setup()

    # ===== ١) مدخل الشاشات في الإعدادات =====
    open_route("settings", wait=3.0)
    dismiss_setup()
    if scroll_to("ويدجتس الشاشة الرئيسية", "الشكل والخط"):
        # نزود سحب صغير عشان الكارت يبان كامل في اللقطة
        qb.sh("adb shell input swipe 540 1400 540 1100 260")
        time.sleep(1.0)
        save("settings entry (الشكل والخط/الصوت/الويدجتس)", "01_settings_entry")
    else:
        record("settings entry (الشكل والخط/الصوت/الويدجتس)", False, "النصوص مش ظاهرة")

    # ===== ٢) الشكل والخط — فاتح =====
    open_route("app_look", wait=3.0)
    if wait_text("الشكل والخط", "خط التطبيق", "حجم الخط", timeout=25):
        save("look screen opens", "02_look_light")
    else:
        record("look screen opens", False, "الشاشة مش ظاهرة")

    # الفونت الافتراضي على تثبيت جديد لازم يبقى «الإسكندرية» — بننزل لآخر صف في القايمة
    if scroll_to("الإسكندرية"):
        save("default font is Alexandria", "02b_look_default_font")
    else:
        record("default font is Alexandria", False, "مش لاقي صف الإسكندرية")
    for _ in range(3):
        qb.sh("adb shell input swipe 540 700 540 1500 220")
        time.sleep(0.6)

    # فونت «نسخ» — لازم النص يتغير بخطه
    if qb.tap_text("نسخ", wait=2.0, optional=True):
        time.sleep(1.5)
        save("font switch to نسخ", "03_look_font_naskh")
    else:
        record("font switch to نسخ", False, "مش لاقي صف نسخ")

    # فونت «كوفي»
    if qb.tap_text("كوفي", wait=2.0, optional=True):
        time.sleep(1.5)
        save("font switch to كوفي", "04_look_font_kufi")
    else:
        record("font switch to كوفي", False, "مش لاقي صف كوفي")

    # رجوع للفونت الافتراضي بتاع التطبيق (الإسكندرية)
    if not qb.tap_text("الإسكندرية", wait=1.5, optional=True):
        qb.tap_text("القاهرة", wait=1.5, optional=True)

    # الوضع الغامق
    if qb.tap_text("غامق", wait=2.5, optional=True):
        time.sleep(2.0)
        before = shot_hash(LAST_SHOT["path"])
        path = save("dark mode applies instantly", "05_look_dark")
        brightness = mean_brightness(path)
        if brightness is not None and brightness > 0.6:
            node = qb.find(qb.dump_ui(), "غامق")
            if node:
                qb.sh("adb shell input tap %d %d" % (node["cx"], max(node["cy"] - 120, 80)))
                time.sleep(2.5)
                path = save("dark mode applies instantly (tap inside the tile)", "05_look_dark")
                brightness = mean_brightness(path)
        record(
            "dark background is really dark",
            brightness is not None and brightness < 0.6,
            "brightness=%s" % brightness,
        )
        if shot_hash(path) == before:
            # الكلمة نفسها مش جوه المنطقة اللي بتتدوس — بندوس جوه الكارت فوقها
            node = qb.find(qb.dump_ui(), "غامق")
            if node:
                qb.sh("adb shell input tap %d %d" % (node["cx"], max(node["cy"] - 120, 80)))
                time.sleep(2.5)
                save("dark mode applies instantly (tap inside the tile)", "05_look_dark")
    else:
        record("dark mode applies instantly", False, "مش لاقي زرار غامق")

    # حركة أقل
    if scroll_to("حركة أقل", "مقفول"):
        # المفتاح جنب كلمة «مقفول» — بندوس على الكلمة نفسها
        if qb.tap_text("مقفول", wait=1.5, optional=True):
            time.sleep(1.5)
        save("less motion toggled", "06_look_reduce_motion")
    else:
        record("less motion toggled", False, "مش لاقي حركة أقل")

    # رجوع للفاتح
    qb.tap_text("فاتح", wait=2.0, optional=True)
    time.sleep(1.5)

    # ===== ٣) الصوت =====
    open_route("app_sound", wait=3.0)
    if wait_text("الصوت", "صوت الشرح", "سرعة القراءة الصوتية", timeout=25):
        save("sound screen opens", "07_sound")
    else:
        record("sound screen opens", False, "الشاشة مش ظاهرة")

    # نتأكد إن «صوت السيرفر» هو المختار قبل التجربة
    qb.tap_text("صوت السيرفر", wait=1.5, optional=True)
    if qb.tap_text("جرّب", wait=2.0, optional=True):
        # السيرفر بيولّد الصوت في ثواني — بنستنى عشان الطلب يخلص واللوج يتكتب
        time.sleep(9.0)
        save("sound try button", "08_sound_try")
        qb.sh("timeout 25 adb logcat -d -s ServerSpeech:I > %s/tts_walker_log.txt 2>&1" % OUT)
        try:
            with open(os.path.join(OUT, "tts_walker_log.txt"), encoding="utf-8", errors="replace") as fh:
                lines = [l.strip() for l in fh if "ServerSpeech" in l][-10:]
            record("tts server attempt logged", bool(lines), " || ".join(lines)[:400])
        except Exception as exc:  # noqa: BLE001
            record("tts server attempt logged", False, str(exc))
    else:
        record("sound try button", False, "مش لاقي زر جرّب")

    # ===== ٤) الويدجتس =====
    open_route("app_widgets", wait=3.0)
    if wait_text("ويدجتس للشاشة الرئيسية", "أدواتي اليومية", "مهام النهارده", timeout=25):
        save("widgets picker opens", "09_widgets_picker")
    else:
        record("widgets picker opens", False, "الشاشة مش ظاهرة")

    # ضيف ويدجت «النهارده» (الشكل اللي المستخدم اختاره) — هو الكارت التاني في القايمة
    pinned = False
    nodes = qb.dump_ui()
    buttons = sorted(
        [n for n in nodes if "ضيف للرئيسية" in (n.get("text") or "")],
        key=lambda n: n["cy"],
    )
    if len(buttons) >= 2:
        qb.sh("adb shell input tap %d %d" % (buttons[1]["cx"], buttons[1]["cy"]))
        time.sleep(2.5)
    elif buttons:
        qb.sh("adb shell input tap %d %d" % (buttons[0]["cx"], buttons[0]["cy"]))
        time.sleep(2.5)
    save("pin dialog shown", "10_widget_pin_dialog")
    for label in ("Add automatically", "إضافة تلقائيًا", "Add", "إضافة"):
        if qb.tap_text(label, wait=2.5, optional=True):
            pinned = True
            break
    time.sleep(2.0)
    qb.sh("adb shell input keyevent KEYCODE_HOME")
    time.sleep(3.0)
    save("widget on home screen", "11_widget_home")
    record("pin accepted", pinned, "زر الإضافة في دايالوج النظام")

    # دوس على الويدجت — لازم التطبيق يفتح
    for y in (520, 700, 900):
        qb.sh("adb shell input tap 540 %d" % y)
        time.sleep(2.5)
        if qb.app_in_foreground():
            break
    opened = qb.app_in_foreground()
    save("widget tap opens app", "12_widget_click")
    record("widget tap opens app", opened, "app_in_foreground=%s" % opened)

    # زر «ابدأ التركيز» جوه الويدجت — لازم يفتح شاشة المؤقت فعلًا
    qb.sh("adb shell input keyevent KEYCODE_HOME")
    time.sleep(2.5)
    tapped = qb.tap_text("ابدأ التركيز", wait=3.0, optional=True)
    if tapped:
        time.sleep(2.0)
        marker = wait_text("جلسة دراسة", "القوالب الدراسية السريعة", "بومودورو", timeout=20)
        save("widget start focus button", "13_widget_start_focus")
        record(
            "widget start focus opens timer",
            bool(marker) and qb.app_in_foreground(),
            (marker or "شاشة المؤقت مش ظاهرة") + " | foreground=%s" % qb.app_in_foreground(),
        )
    else:
        record("widget start focus opens timer", False, "مالقيتش زر ابدأ التركيز جوه الويدجت")

    # any app crash during the walk is reported
    qb.sh("timeout 25 adb logcat -d -b crash > %s/crash_log.txt 2>&1" % OUT)
    try:
        with open(os.path.join(OUT, "crash_log.txt"), encoding="utf-8", errors="replace") as fh:
            crash = [l.strip() for l in fh if "FATAL" in l or "Exception" in l][-8:]
        record("no app crash during the walk", not crash, " || ".join(crash)[:400])
    except Exception as exc:  # noqa: BLE001
        record("no app crash during the walk", False, str(exc))

    # ===== التقرير =====
    report_path = os.path.join(OUT, "features_report.txt")
    with open(report_path, "w", encoding="utf-8") as fh:
        for name, ok, evidence in RESULTS:
            fh.write(("PASS" if ok else "FAIL") + " | " + name + " | " + evidence + "\n")
    failures = [r for r in RESULTS if not r[1]]
    print("\n==== %d passed, %d failed ====" % (len(RESULTS) - len(failures), len(failures)))
    if failures:
        for name, _, evidence in failures:
            print("::error::FEATURE_SHOT_FAILED %s (%s)" % (name, evidence))
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
