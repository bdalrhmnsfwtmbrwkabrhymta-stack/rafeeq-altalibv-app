#!/usr/bin/env python3
"""مشي وظيفي على قسم الألعاب: مركز الألعاب ← مسار الوحدة ← مرحلة نلعبها فعلًا لحد النتيجة
← التأكد إن النجوم اتسجلت في UnitProgressStore ← كارت اللعبة في فهيم."""
import argparse
import base64
import os
import re
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from walk_dofaati import DEFAULT_PACKAGE, dump_xml, find, sh, shot, tap  # noqa: E402

SHEET_BUTTONS = (
    "تخطي للتجربة", "متابعة كضيف", "الدخول كضيف", "تخطي", "التالي",
    "تحديد الموقع الآن", "أثناء استخدام التطبيق", "السماح", "ليس الآن", "إغلاق", "متابعة",
    "While using the app", "Allow", "OK",
)
HOME_MARKERS = ("أدوات المذاكرة", "مركز الألعاب", "دفعات", "المصحف")
RESULT_MARKERS = ("أتممت المرحلة", "انتهت المحاولة", "إعادة المحاولة", "الانتقال للمرحلة التالية")
BOUNDS = re.compile(r"bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"")


def find_edit(xml):
    """خانة الكتابة الحقيقية (EditText) — مش نص فيه نفس الكلام."""
    for tag in re.findall(r"<node[^>]*>", xml or ""):
        if "EditText" not in tag:
            continue
        match = BOUNDS.search(tag)
        if not match:
            continue
        x1, y1, x2, y2 = map(int, match.groups())
        if x2 > x1 and y2 > y1:
            return {"cx": (x1 + x2) // 2, "cy": (y1 + y2) // 2}
    return None
QUESTION_MARKERS = ("بوابة السؤال", "تحدي الزعيم")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="walk-games-output")
    ap.add_argument("--package", default=DEFAULT_PACKAGE)
    ap.add_argument("--play-seconds", type=int, default=170)
    args = ap.parse_args()
    os.makedirs(args.out, exist_ok=True)
    log_path = os.path.join(args.out, "walk_games.log")

    def log(message):
        print(message, flush=True)
        with open(log_path, "a", encoding="utf-8") as handle:
            handle.write(message + "\n")

    def labels(limit=14):
        xml = dump_xml()
        seen = []
        for line in xml.split('text="'):
            label = line.split('"')[0].strip()
            if label and label not in seen:
                seen.append(label)
            if len(seen) >= limit:
                break
        log("نصوص الشاشة: " + " | ".join(seen))
        return xml

    def dismiss_sheets(tries=12):
        """بنقفل شاشة الدخول/الشيتات اللي بتطلع أول مرة (الدخول كضيف)."""
        for _ in range(tries):
            xml = dump_xml()
            if any(m in xml for m in HOME_MARKERS) and "تسجيل الدخول" not in xml:
                return True
            pressed = False
            for label in SHEET_BUTTONS:
                node = find(xml, label)
                if node:
                    log("بنقفل شاشة: %s" % label)
                    tap(node["cx"], node["cy"])
                    time.sleep(1.4)
                    pressed = True
                    break
            if not pressed:
                time.sleep(2.0)
        return False

    sh("adb shell pm grant %s android.permission.POST_NOTIFICATIONS" % args.package, timeout=60)
    sh("adb shell am force-stop %s" % args.package, timeout=90)
    time.sleep(1.5)
    sh("adb shell monkey -p %s -c android.intent.category.LAUNCHER 1" % args.package, timeout=90)
    time.sleep(8.0)
    if not dismiss_sheets():
        log("مش عارفين نعدي شاشة الدخول/الشيتات")
        log("نصوص الشاشة: " + dump_xml()[:400])
        log("خلص مشي الألعاب")
        return

    # ١) مركز الألعاب
    sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO educational_games_hub"
       % args.package, timeout=60)
    time.sleep(6.0)
    dismiss_sheets(6)
    xml = labels()
    log("مركز الألعاب: " + shot(args.out, "G01_hub"))
    fab = find(xml, "مسار الوحدة") or find(dump_xml(), "مسار الوحدة")
    if not fab:
        log("مالقيتش زرار «مسار الوحدة» في مركز الألعاب")
        log("خلص مشي الألعاب")
        return

    # ٢) مسار الوحدة
    tap(fab["cx"], fab["cy"])
    time.sleep(3.0)
    log("مسار الوحدة: " + shot(args.out, "G02_unit_path"))
    labels()

    # ٣) نبدأ المرحلة (بنستنى تجهيز الأسئلة)
    play = None
    for _ in range(20):
        play = find(dump_xml(), "العب المرحلة")
        if play:
            break
        time.sleep(2.0)
    if not play:
        log("مالقيتش زرار «العب المرحلة»")
        log("خلص مشي الألعاب")
        return
    started = False
    for attempt in range(1, 4):
        node = find(dump_xml(), "العب المرحلة")
        if node:
            tap(node["cx"], node["cy"])
        log("دوسة «العب المرحلة» رقم %d على (%s)" % (attempt, node["cx"] if node else "؟"))
        for _ in range(24):
            time.sleep(1.5)
            xml = dump_xml()
            if "مسار الوحدة:" not in xml:
                started = True
                break
            if "بنجهّز" in xml:
                log("شاشة بتجهّز الأسئلة ظاهرة — بنستنى")
        if started:
            break
    log("اللعبة بدأت: " + ("أيوه" if started else "لأ — لسه على مسار الوحدة"))
    if not started:
        early_log = sh("adb logcat -d -s GamesQuestions", timeout=90)
        for line in (early_log or "").splitlines()[-8:]:
            log("لوج مبكر: " + line)
    time.sleep(4.0)
    log("شاشة السؤال/اللعب: " + shot(args.out, "G03_stage_question"))
    labels()

    # ٤) نلعب فعلًا: مناورة + قفز + إجابة البوابات لحد ما النتيجة تظهر
    deadline = time.time() + args.play_seconds
    step = 0
    gates_seen = 0
    result_shown = False
    while time.time() < deadline:
        xml = dump_xml()
        if any(m in xml for m in RESULT_MARKERS):
            result_shown = True
            break
        if any(m in xml for m in QUESTION_MARKERS):
            gates_seen += 1
            lane_x = (180, 540, 900)[gates_seen % 3]
            if gates_seen == 1:
                log("سؤال ظهر — صورة السؤال: " + shot(args.out, "G03b_question_options"))
                time.sleep(1.6)
                log("بوابة أقرب — صورة الاختيارات: " + shot(args.out, "G03c_gates_close"))
            sh("adb shell input tap %d 1300" % lane_x, timeout=30)
        elif step % 4 == 0:
            sh("adb shell input tap 900 1350", timeout=30)
        elif step % 4 == 1:
            sh("adb shell input tap 180 1350", timeout=30)
        elif step % 4 == 2:
            sh("adb shell input swipe 540 1600 540 950 130", timeout=30)
        else:
            sh("adb shell input swipe 300 1400 900 1400 130", timeout=30)
        step += 1
        time.sleep(1.0)

    log("بوابات ظهرت أثناء الجولة: %d" % gates_seen)
    if result_shown:
        time.sleep(2.0)
        log("شاشة النتيجة: " + shot(args.out, "G04_result"))
        labels(20)
    else:
        log("المرحلة ما خلصتش في الوقت المحدد — الشاشة الحالية: " + shot(args.out, "G04_result_timeout"))
        labels(10)

    # ٥) دليل التسجيل في UnitProgressStore
    files = sh("adb shell run-as %s ls files/curriculum_progress" % args.package, timeout=60)
    log("ملفات التقدم: " + (files or "").strip().replace("\n", " , ")[:400])
    first = ""
    for line in (files or "").splitlines():
        if line.strip().endswith(".json"):
            first = line.strip()
            break
    if first:
        content = sh("adb shell run-as %s cat files/curriculum_progress/%s" % (args.package, first), timeout=60)
        log("محتوى %s: %s" % (first, (content or "").strip()[:500]))
        with open(os.path.join(args.out, "unit_progress.json"), "w", encoding="utf-8") as handle:
            handle.write(content or "")
    else:
        log("مفيش ملف تقدم — يعني النجوم ما اتسجلتش")

    # ٦) فهيم: «عايز ألعب …» لازم يوديه على مسار الوحدة على طول
    cases = (
        ("عايز ألعب الدرس الأول", "F01_lesson1"),
        ("الوحدة التانية انجليزي", "F02_unit2"),
        ("عايز ألعب", "F03_plain"),
    )
    for prompt, name in cases:
        sh("adb shell am force-stop %s" % args.package, timeout=90)
        time.sleep(2.0)
        encoded = base64.urlsafe_b64encode(prompt.encode("utf-8")).decode("ascii").rstrip("=")
        sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO ai --es FAHIM_PROMPT_B64 %s"
           % (args.package, encoded), timeout=60)
        time.sleep(7.0)
        dismiss_sheets(4)
        log("فهيم «%s» — الرد: %s" % (prompt, shot(args.out, name + "_reply")))
        labels(16)
        landed = ""
        burst_done = False
        for _ in range(12):
            time.sleep(2.0)
            xml = dump_xml()
            if not burst_done and any(m in xml for m in QUESTION_MARKERS):
                burst_done = True
                for i in range(5):
                    log("بوابة السؤال (لقطة %d): %s" % (i + 1, shot(args.out, "G05_gate_%d" % (i + 1))))
                    time.sleep(0.9)
                xml = dump_xml()
            if "مسار الوحدة:" in xml:
                landed = "مسار الوحدة"
                break
            if "أي مادة تحب" in xml or "أي وحدة في" in xml or "أي صف تحب" in xml:
                landed = "سؤال اختيار بأزرار"
                break
            if "ابدأ المرحلة" in xml:
                landed = "كارت اللعبة"
                break
        log("نتيجة «%s»: %s" % (prompt, landed or "مفيش تغيير"))
        log("صورة بعد «%s»: %s" % (prompt, shot(args.out, name + "_after")))
        labels(18)

    # ٧) دليل مسار الأسئلة: AI ولا احتياطي
    questions_log = sh("adb logcat -d -s GamesQuestions", timeout=90)
    with open(os.path.join(args.out, "games_questions_log.txt"), "w", encoding="utf-8") as handle:
        handle.write(questions_log or "")
    tail = (questions_log or "").strip().splitlines()[-1] if (questions_log or "").strip() else "فاضي"
    log("لوج مسار الأسئلة: " + tail)
    log("خلص مشي الألعاب")


if __name__ == "__main__":
    main()
