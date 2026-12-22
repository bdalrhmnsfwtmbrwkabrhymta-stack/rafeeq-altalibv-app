#!/usr/bin/env python3
"""مشي وظيفي على قسم «مهام» و«الشنطة»: بيثبت إن المهمة بتتعمل وبتتكمل وبتفضل بعد
إعادة التشغيل، وإن الشنطة فيها تسجيل المحاضرة وملف فهيم والكود كل واحد في تصنيفه.
"""

import argparse
import base64
import os
import subprocess
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from walk_dofaati import (  # noqa: E402
    DEFAULT_PACKAGE,
    dump_xml,
    find,
    launch,
    nodes,
    sh,
    shot,
    tap,
)


PERMISSIONS = (
    "android.permission.CAMERA",
    "android.permission.POST_NOTIFICATIONS",
    "android.permission.ACCESS_FINE_LOCATION",
    "android.permission.ACCESS_COARSE_LOCATION",
    "android.permission.RECORD_AUDIO",
)

PERMISSION_BUTTONS = (
    "أثناء استخدام التطبيق",
    "السماح",
    "موافق",
    "Allow",
    "While using the app",
)


def find_tab(xml, label):
    """التاب في الشريط اللي فوق (مش شيبس القوايم اللي تحت)."""
    for node in nodes(xml):
        if node["label"].strip() == label and node["cy"] < 620:
            return node
    return None


def find_exact(xml, label):
    """بندور على عنصر نصه بالظبط كذا (مش بيحتوي عليه)."""
    for node in nodes(xml):
        if node["label"].strip() == label:
            return node
    return None


def log_labels(log, limit=25):
    xml = dump_xml()
    seen = []
    for line in xml.split('text="'):
        label = line.split('"')[0].strip()
        if label and label not in seen:
            seen.append(label)
        if len(seen) >= limit:
            break
    log("نصوص الشاشة: " + " | ".join(seen))


def grant_permissions(package, log):
    for permission in PERMISSIONS:
        sh("adb shell pm grant %s %s" % (package, permission), timeout=60)
    log("منحت أذونات الجهاز قبل التشغيل")


def ensure_home(package, log, tries=24):
    for _ in range(tries):
        xml_now = dump_xml()
        if "تحديد الموقع" in xml_now:
            city = find_exact(xml_now, "القاهرة") or find_exact(xml_now, "الجيزة")
            if city:
                log("بنختار مدينة القاهرة من الكارت نفسه")
                tap(city["cx"], city["cy"])
                time.sleep(2.5)
                continue
            log("شيت الموقع مفتوح بس مالقيتش كارت المدينة")
            sh("adb shell input keyevent 4", timeout=30)
            time.sleep(1.5)
            continue
        focused = sh("adb shell dumpsys window | grep -E 'mCurrentFocus'", timeout=60)
        if package not in focused:
            dialog = "permission" in focused
            if dialog:
                node = None
                for label in PERMISSION_BUTTONS:
                    node = find(dump_xml(), label)
                    if node:
                        break
                if node:
                    log("بنقفل حوار إذن: " + label)
                    tap(node["cx"], node["cy"])
                    time.sleep(1.2)
                    continue
            launch(package)
            continue
        node = find(xml_now, "تخطي")
        if node:
            log("بندوس: تخطي")
            tap(node["cx"], node["cy"])
            continue
        if find(xml_now, "فهيم") or find(xml_now, "رتب مهام يومك") or find(xml_now, "شنطة كل مادة"):
            return True
        time.sleep(1.5)
    return False


def adb_bytes(argv, timeout=120):
    try:
        return subprocess.run(["adb"] + argv, capture_output=True, timeout=timeout).stdout
    except Exception:
        return b""


def pull_board_file(package, out, log):
    """بينزّل آخر صورة اتحفظت في مجلد التطبيق عشان تتراجع بالعين."""
    listing = adb_bytes(
        ["shell", "run-as %s find files -name '*.png'" % package], timeout=90
    ).decode("utf-8", "replace")
    paths = [line.strip() for line in listing.splitlines() if line.strip().endswith(".png")]
    if not paths:
        log("مالقيتش صور محفوظة في مجلد التطبيق: " + listing.strip()[:200])
        return "لأ"
    newest = sorted(paths)[-1]
    raw = adb_bytes(["exec-out", "run-as %s cat '%s'" % (package, newest)], timeout=120)
    target = os.path.join(out, "S04_board_file.png")
    with open(target, "wb") as fh:
        fh.write(raw)
    log("الصورة اللي اتحفظت: %s (%d بايت) → S04_board_file.png" % (newest, len(raw)))
    return "أيوه" if len(raw) > 5000 else "لأ"


def open_whiteboard(package, log):
    """بيفتح سبورة فهيم من المسار المباشر، ولو مش ظهرت بيجرب شيبس شاشة فهيم."""
    for _ in range(2):
        sh("adb shell am force-stop %s" % package, timeout=90)
        time.sleep(1.5)
        sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO fahim_whiteboard" % package, timeout=60)
        time.sleep(6.0)
        skip = find(dump_xml(), "تخطي للتجربة")
        if skip:
            log("شاشة الدخول ظاهرة — بندوس «تخطي للتجربة»")
            tap(skip["cx"], skip["cy"])
            time.sleep(3.0)
            sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO fahim_whiteboard" % package, timeout=60)
            time.sleep(6.0)
        if find(dump_xml(), "حفظ السبورة في الشنطة"):
            log("السبورة فتحت على طول من NAVIGATE_TO fahim_whiteboard")
            return True
        sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO ai" % package, timeout=60)
        time.sleep(5.0)
        skip = find(dump_xml(), "تخطي للتجربة")
        if skip:
            tap(skip["cx"], skip["cy"])
            time.sleep(2.5)
        for label in ("افتح سبورة الشرح خطوة بخطوة", "سبورة فهيم", "السبورة"):
            node = find(dump_xml(), label)
            if node:
                log("بندوس على: " + label)
                tap(node["cx"], node["cy"])
                time.sleep(4.0)
                if find(dump_xml(), "حفظ السبورة في الشنطة"):
                    return True
    return False


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", default="walk-mahami-output")
    parser.add_argument("--package", default=DEFAULT_PACKAGE)
    args = parser.parse_args()
    os.makedirs(args.out, exist_ok=True)
    log_path = os.path.join(args.out, "walk_mahami.log")

    def log(message):
        print(message, flush=True)
        with open(log_path, "a", encoding="utf-8") as handle:
            handle.write(message + "\n")

    def swipe_up():
        sh("adb shell input swipe 540 1650 540 850 300", timeout=60)
        time.sleep(1.1)

    def find_scrolling(label, tries=6):
        for _ in range(tries):
            node = find(dump_xml(), label)
            if node:
                return node
            swipe_up()
        return None

    def back():
        sh("adb shell input keyevent 4", timeout=30)
        time.sleep(1.4)

    def open_from_home(label, name):
        node = None
        for _ in range(6):
            node = find(dump_xml(), label)
            if node:
                break
            swipe_up()
        if not node:
            log("مالقيتش كارت «%s» في الرئيسية" % name)
            log_labels(log)
            log("صورة: " + shot(args.out, "X_no_%s" % name))
            return False
        tap(node["cx"], node["cy"])
        time.sleep(2.2)
        return True

    grant_permissions(args.package, log)
    launch(args.package)
    if not ensure_home(args.package, log):
        log("مالقيتش الرئيسية")
        log("صورة: " + shot(args.out, "M00_no_home"))
        return

    # 1) مهام تفتح على «مهامي» مباشرةً (شاشة «يومي» القديمة اتشالت من التنقل)
    if not open_from_home("رتب مهام يومك", "tasks_card"):
        return
    first = dump_xml()
    log("أول شاشة جوه مهام: " + shot(args.out, "M01_tasks_new"))
    log_labels(log)
    log("عنوان «مهامي» موجود: " + ("أيوه" if "مهامي" in first else "لأ"))
    log("شاشة «يومي» القديمة ظاهرة: " + ("أيوه" if "من أقسامك" in first else "لأ"))
    nav_leftovers = [x for x in ("أفكار متعلم", "دفعات", "القرآن", "الاختبار") if x in first]
    log("شريط التنقل السفلي جوه مهام: " + ("موجود (" + " , ".join(nav_leftovers) + ")" if nav_leftovers else "مش موجود"))
    log("تابات مهامي: " + " , ".join(x for x in ("النهارده", "الأسبوع", "متأخر", "الكل") if x in first))
    log("شيبس الفلاتر: " + " , ".join(x for x in ("مذاكرة", "شخصي", "بيت") if x in first))
    log("مهامي: " + shot(args.out, "M02_tasks"))

    # 3) نكمّل مهمة العدّاد ونصوّر قبل/بعد على نفس الشاشة
    counter_task = find(dump_xml(), "مهمة العدّاد")
    if counter_task:
        tap(counter_task["cx"], counter_task["cy"])
        time.sleep(2.2)
        log("شيت المهمة: " + shot(args.out, "M03_task_details"))
        done_btn = find(dump_xml(), "علّمها خلصت")
        if done_btn:
            tap(done_btn["cx"], done_btn["cy"])
            time.sleep(2.5)
            still_open = find(dump_xml(), "علّمها خلصت")
            if still_open:
                log("الشيت لسه مفتوح بعد الدوس — بندوس تاني")
                tap(still_open["cx"], still_open["cy"])
                time.sleep(2.5)
                still_open = find(dump_xml(), "علّمها خلصت")
            log("الشيت اتقفل: " + ("لأ" if still_open else "أيوه"))
            log("مهامي بعد الإكمال: " + shot(args.out, "M04_task_completed"))
        else:
            log("مالقيتش زرار «علّمها خلصت»")
            log_labels(log)
    else:
        log("مالقيتش «مهمة العدّاد» في مهامي")
        log_labels(log)

    # 3ب) مهامي بعد الإكمال (نفس الشاشة اللي اتاخدت قبل)
    log("مهامي بعد الإكمال (نفس الشاشة): " + shot(args.out, "M09_tasks_after"))
    log_labels(log)

    # 3ج) الرئيسية: صفر مهمة مستنية
    home_tab = find(dump_xml(), "الرئيسية")
    if home_tab:
        tap(home_tab["cx"], home_tab["cy"])
        time.sleep(2.0)
        log("الرئيسية: " + shot(args.out, "M09b_home"))
        log_labels(log)
        open_from_home("رتب مهام يومك", "tasks_card_again")

    # 4) عاداتي
    habits_entry = find(dump_xml(), "ضيف عادة جاهزة")
    if habits_entry:
        tap(habits_entry["cx"], habits_entry["cy"])
        time.sleep(2.2)
        log("عاداتي: " + shot(args.out, "M05_habits"))
        life = find_scrolling("حياة", tries=8)
        if life:
            log("قسم حياة: " + shot(args.out, "M05b_habits_life"))
        preset = find_scrolling("ذاكر ساعة", tries=8)
        if preset:
            tap(preset["cx"], preset["cy"])
            time.sleep(1.6)
            log("شيت العادة: " + shot(args.out, "M06_habit_sheet"))
            confirm = find(dump_xml(), "تم")
            if confirm:
                tap(confirm["cx"], confirm["cy"])
                time.sleep(2.2)
                log("بعد إضافة العادة: " + shot(args.out, "M07_habit_added"))
        back()
    else:
        log("مالقيتش مدخل عاداتي")

    # 4أ) نرجع لـ«مهامي» من الرئيسية (بنفس الكارت)
    if not find(dump_xml(), "النهارده"):
        open_from_home("رتب مهام يومك", "tasks_card_again2")

    # 4ب) رسالة كل تاب في مهامي (قبل ما نضيف أي مهمة، عشان تبان فاضية)
    for label, name in (("النهارده", "today"), ("الأسبوع", "week"), ("متأخر", "late"), ("الكل", "all")):
        tab_node = find_tab(dump_xml(), label)
        if tab_node:
            tap(tab_node["cx"], tab_node["cy"])
            time.sleep(1.6)
            log("تاب %s: %s" % (label, shot(args.out, "T_%s" % name)))
        else:
            log("مالقيتش تاب %s" % label)
    log_labels(log)

    # 4ج) «اكتب بالعامية»: من زرار ✨ في مهامي
    sparkle = find(dump_xml(), "✨")
    if sparkle:
        tap(sparkle["cx"], sparkle["cy"])
        time.sleep(2.4)
        log("اكتب بالعامية: " + shot(args.out, "Q01_quick_add"))
        log_labels(log)
        example = find(dump_xml(), "مذاكرة رياضة كل اتنين وخميس")
        if example:
            tap(example["cx"], example["cy"])
            time.sleep(1.4)
            log("الجملة اتكتبت: " + shot(args.out, "Q02_quick_filled"))
        else:
            log("مالقيتش الشيبس بتاع المثال")
        convert = find(dump_xml(), "قصصها مهام")
        if convert:
            tap(convert["cx"], convert["cy"])
            time.sleep(2.2)
            log("اللي فهمه التطبيق: " + shot(args.out, "Q03_quick_draft"))
            log_labels(log)
            save = find(dump_xml(), "سجلها")
            if save:
                tap(save["cx"], save["cy"])
                time.sleep(2.8)
                log("بعد التسجيل: " + shot(args.out, "Q04_quick_saved"))
                log_labels(log)
            else:
                log("مالقيتش «سجلها»")
        else:
            log("مالقيتش «قصصها مهام»")
    else:
        log("مالقيتش زرار ✨")

    # 4د) شيت إضافة مهمة (وبنقفله بدوسة على الفضاء فوق الشيت)
    plus = None
    for node in nodes(dump_xml()):
        if node["label"].strip() == "+" and node["cy"] > 1400:
            plus = node
            break
    if plus:
        tap(plus["cx"], plus["cy"])
        time.sleep(2.2)
        log("شيت إضافة مهمة: " + shot(args.out, "A01_add_sheet"))
        log_labels(log)
        details = find(dump_xml(), "تفاصيل")
        if details:
            tap(details["cx"], details["cy"])
            time.sleep(1.4)
            log("شيت الإضافة بتفاصيل: " + shot(args.out, "A02_add_sheet_details"))
        tap(360, 220)
        time.sleep(1.4)
    else:
        log("مالقيتش زرار + في مهامي")

    # 5) تقويمي: نرجع «يومي» وندوس أيقونة التقويم في الهيدر
    back()
    calendar = find(dump_xml(), "تقويمي") or find(dump_xml(), "📅")
    if calendar:
        tap(calendar["cx"], calendar["cy"])
        time.sleep(2.0)
        log("تقويمي: " + shot(args.out, "M08_calendar"))
        back()
    else:
        log("مالقيتش مدخل تقويمي")

    # 7) إعادة تشغيل: المهمة لسه محفوظة
    sh("adb shell am force-stop %s" % args.package, timeout=90)
    time.sleep(1.5)
    launch(args.package)
    if ensure_home(args.package, log):
        if open_from_home("رتب مهام يومك", "tasks_card_relaunch"):
            all_tasks = find(dump_xml(), "كل المهام")
            if all_tasks:
                tap(all_tasks["cx"], all_tasks["cy"])
                time.sleep(2.2)
            log("مهامي بعد إعادة التشغيل: " + shot(args.out, "M10_after_relaunch"))
            log_labels(log)

    # 8) الشنطة بعد إعادة التشغيل
    sh("adb shell am force-stop %s" % args.package, timeout=90)
    time.sleep(1.5)
    launch(args.package)
    if ensure_home(args.package, log):
        if open_from_home("شنطة كل مادة", "bag_card"):
            log("الشنطة: " + shot(args.out, "M11_bag"))
            log_labels(log)
            sh("adb shell input swipe 540 1600 540 900 300", timeout=60)
            time.sleep(1.2)
            log("الشنطة تحت: " + shot(args.out, "M12_bag_scrolled"))

    # 9) سبورة فهيم → تتحفظ في «الشنطة بتاعتي» (جيب سبورة)
    opened = open_whiteboard(args.package, log)
    log("سبورة فهيم فتحت: " + ("أيوه" if opened else "لأ"))
    log("سبورة فهيم: " + shot(args.out, "S01_fahim_board"))
    log_labels(log)
    save = find(dump_xml(), "حفظ السبورة في الشنطة") or find(dump_xml(), "حفظ السبورة")
    if save:
        tap(save["cx"], save["cy"])
        time.sleep(3.5)
        log("بعد الحفظ: " + shot(args.out, "S02_board_saved"))
        log_labels(log)
        log("ملف السبورة على الجهاز: " + pull_board_file(args.package, args.out, log))
    else:
        log("مالقيتش زرار حفظ السبورة")

    # نتأكد إن السبورة وصلت الشنطة فعلًا
    sh("adb shell am force-stop %s" % args.package, timeout=90)
    time.sleep(1.5)
    launch(args.package)
    if ensure_home(args.package, log) and open_from_home("شنطة كل مادة", "bag_card_after_board"):
        log("الشنطة بعد حفظ السبورة: " + shot(args.out, "S03_bag_board"))
        log_labels(log)
        xml_now = dump_xml()
        if "1 سبورة" in xml_now:
            log("عدّاد السبور في الشنطة: 1 سبورة")
        elif "0 سبورة" in xml_now:
            log("عدّاد السبور في الشنطة: 0 سبورة")
        else:
            log("عدّاد السبور في الشنطة: مش ظاهر")
        board_pocket = find(xml_now, "سبورة")
        log("جيب «سبورة» موجود في الشنطة: " + ("أيوه" if board_pocket else "لأ"))

    # ١٠) بعد الدمج: مركز الألعاب ومسار الوحدة والمرحلة من نفس البيلد
    sh("adb shell am force-stop %s" % args.package, timeout=90)
    time.sleep(1.5)
    sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO educational_games_hub" % args.package, timeout=60)
    time.sleep(6.0)
    skip = find(dump_xml(), "تخطي للتجربة")
    if skip:
        log("شاشة الدخول ظاهرة قبل مركز الألعاب — بندوس «تخطي للتجربة»")
        tap(skip["cx"], skip["cy"])
        time.sleep(3.0)
        sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO educational_games_hub" % args.package, timeout=60)
        time.sleep(6.0)
    log("مركز الألعاب (البيلد المدمج): " + shot(args.out, "G1_hub"))
    log_labels(log)
    unit_path = find(dump_xml(), "مسار الوحدة")
    if unit_path:
        tap(unit_path["cx"], unit_path["cy"])
        time.sleep(3.5)
        log("مسار الوحدة (البيلد المدمج): " + shot(args.out, "G2_unit_path"))
        log_labels(log)
        play = find(dump_xml(), "العب المرحلة") or find(dump_xml(), "ابدأ المرحلة")
        if play:
            # قلوب كتير للمشي الآلي عشان يوصل لبوابة السؤال (ملف موجود في نسخة debug بس)
            sh("adb shell run-as %s touch files/debug_invincible" % args.package, timeout=60)
            tap(play["cx"], play["cy"])
            time.sleep(9.0)
            log("المرحلة بدأت (البيلد المدمج): " + shot(args.out, "G3_stage"))
            log_labels(log)
            markdown = "**" in dump_xml() or "##" in dump_xml()
            log("علامات ماركداون ظاهرة في نص السؤال: " + ("أيوه" if markdown else "لأ"))
            # بندور على بوابة سؤال لحد ما نلاقيها، وبنعيد المحاولة لو الجولة خلصت
            got_gate = False
            for attempt in range(1, 7):
                deadline = time.time() + 70
                while time.time() < deadline:
                    xml_now = dump_xml()
                    if "استعد لبوابة السؤال" in xml_now:
                        for i in range(1, 5):
                            log("بوابة السؤال (محاولة %d لقطة %d): %s"
                                % (attempt, i, shot(args.out, "G5_gate_%d_%d" % (attempt, i))))
                            time.sleep(1.2)
                        got_gate = True
                        break
                    if "إعادة المحاولة الآن" in xml_now:
                        retry = find(xml_now, "إعادة المحاولة الآن")
                        if retry:
                            log("الجولة خلصت من غير بوابة — بندوس «إعادة المحاولة الآن»")
                            tap(retry["cx"], retry["cy"])
                            time.sleep(6.0)
                        break
                    sh("adb shell input tap 900 1350", timeout=30)
                    time.sleep(1.0)
                if got_gate:
                    break
            log("لقطات بوابة السؤال اتلقطت: " + ("أيوه" if got_gate else "لأ"))
            markdown = "**" in dump_xml() or "##" in dump_xml()
            log("علامات ماركداون ظاهرة في نص السؤال: " + ("أيوه" if markdown else "لأ"))
        else:
            log("مالقيتش زرار بدء المرحلة في مسار الوحدة")
    else:
        log("مالقيتش «مسار الوحدة» في مركز الألعاب")

    # ١١) فهيم: «عاوز ألعب» + صف/فصل لازم يفتح مسار اللعبة (أو سؤال واحد بس)
    fahim_cases = (
        ("أنا عاوز ألعب ثالثة ثانوي الفصل الثالث… الفصل الأول قصدي", "F1_long"),
        ("عاوز ألعب الدرس الأول", "F2_lesson1"),
        ("الوحدة التانية انجليزي", "F3_unit2"),
    )
    for prompt, name in fahim_cases:
        sh("adb shell am force-stop %s" % args.package, timeout=90)
        time.sleep(1.5)
        encoded = base64.urlsafe_b64encode(prompt.encode("utf-8")).decode("ascii").rstrip("=")
        sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO ai --es FAHIM_PROMPT_B64 %s"
           % (args.package, encoded), timeout=60)
        time.sleep(8.0)
        skip = find(dump_xml(), "تخطي للتجربة")
        if skip:
            tap(skip["cx"], skip["cy"])
            time.sleep(2.5)
        log("فهيم «%s»: %s" % (prompt, shot(args.out, name + "_reply")))
        landed = "مفيش تغيير"
        for _ in range(8):
            time.sleep(2.0)
            xml_now = dump_xml()
            if ("مسار الوحدة" in xml_now or "العب المرحلة" in xml_now
                    or "اقفز" in xml_now or "البوابات" in xml_now):
                landed = "مسار اللعبة"
                break
            if "أي مادة" in xml_now or "أي وحدة" in xml_now or "أي صف" in xml_now:
                landed = "سؤال اختيار واحد"
                break
        log("نتيجة «%s»: %s" % (prompt, landed))
        log("بعد «%s»: %s" % (prompt, shot(args.out, name + "_after")))

    log("خلص المشي")


if __name__ == "__main__":
    main()
