#!/usr/bin/env python3
"""مشي على الدفعات: الكارت في الرئيسية، تاب الدفعات، إنشاء دفعة، والتابات الأربعة.

المطلوب إثباته بالصورة مش بالكود: إن «دفعات» بيفتح نظام الدفعات الجديد (dofaati)
من المدخلين، وإن إنشاء دفعة بيمشي، وإن التابات الأربعة بتفتح.

كل خطوة بتصوّر حتى لو العنصر مش موجود، والسكربت بيكتب في اللوج إيه اللي اتلاقى
وإيه اللي لأ، عشان التقرير يبقى صادق مش مبهر.
"""

import argparse
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET

DEFAULT_PACKAGE = "com.aistudio.rafiqaltalib.app.tlzqbp"

SHEET_BUTTONS = (
    "متابعة كضيف", "الدخول كضيف", "الدخول كزائر", "تخطي", "التالي",
    "أثناء استخدام التطبيق", "السماح", "تحديد الموقع الآن", "ليس الآن", "إغلاق", "متابعة",
)
HOME_MARKERS = ("أدوات المذاكرة", "مركز الألعاب", "دفعات", "المصحف")
LOGIN_MARKERS = ("تخطي للتجربة", "تسجيل الدخول", "كلمة المرور", "إنشاء حساب جديد")
# تابات شاشة الدفعة الفعلية. كانت القايمة القديمة بتدوّر على أسماء
# مش موجودة (الدردشة، الواجبات، الأعضاء) فتسجّل «مش موجود» خمس مرات
# وتخلّي المشي يبان أسوأ من التطبيق.
TAB_LABELS = ("المواد", "المواعيد", "المستجدات", "امتحانات", "الملفات", "الرئيسية")


def sh(cmd, timeout=120):
    try:
        p = subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=timeout)
        return (p.stdout or "") + (p.stderr or "")
    except subprocess.TimeoutExpired:
        return "TIMEOUT: " + cmd


def dump_xml():
    sh("adb shell uiautomator dump /sdcard/wd.xml", timeout=90)
    out = sh("adb shell cat /sdcard/wd.xml", timeout=90)
    return out if "<hierarchy" in out else ""


def nodes(xml):
    items = []
    if not xml:
        return items
    try:
        root = ET.fromstring(xml)
    except Exception:
        return items
    for n in root.iter("node"):
        label = (n.get("text") or "").strip() or (n.get("content-desc") or "").strip()
        if not label:
            continue
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds") or "")
        if not m:
            continue
        x1, y1, x2, y2 = map(int, m.groups())
        if x2 <= x1 or y2 <= y1:
            continue
        items.append({"label": label, "cx": (x1 + x2) // 2, "cy": (y1 + y2) // 2,
                      "clickable": n.get("clickable") == "true"})
    return items


def find(xml, needle):
    items = nodes(xml)
    for n in items:
        if needle in n["label"] and n["clickable"]:
            return n
    for n in items:
        if needle in n["label"]:
            return n
    return None


def tap(x, y):
    sh("adb shell input tap %d %d" % (x, y), timeout=60)
    time.sleep(1.6)


def swipe_up(times=1):
    """سحب لفوق عشان نوصل لزرار الحفظ اللي تحت الفورم."""
    for _ in range(times):
        sh("adb shell input swipe 540 1600 540 700 300", timeout=60)
        time.sleep(1.2)


def find_scrolling(xml_needle, tries=6):
    """بندور على النص وبنكبّر السحب لحد ما يظهر."""
    for _ in range(tries):
        node = find(dump_xml(), xml_needle)
        if node:
            return node
        sh("adb shell input swipe 540 1700 540 700 280", timeout=60)
        time.sleep(1.3)
    return None


def close_keyboard():
    """يقفل الكيبورد بعد الكتابة: زر الرجوع مرة، ولو لسه ظاهر مرة تانية.
    الدالة دي كانت ناقصة خالص، والمشي كان بيقع بـNameError عند أول كتابة."""
    sh("adb shell input keyevent 4", timeout=30)
    time.sleep(0.8)


def shot(out, name):
    os.makedirs(out, exist_ok=True)
    path = os.path.join(out, name + ".png")
    sh("adb exec-out screencap -p > '%s'" % path, timeout=120)
    return path


def focused():
    out = sh("adb shell dumpsys window 2>/dev/null | grep -m1 mCurrentFocus", timeout=90)
    m = re.search(r"([A-Za-z0-9_.]+)/[A-Za-z0-9_.]+", out)
    return m.group(1) if m else ""


def launch(package):
    sh("adb shell am force-stop %s" % package, timeout=90)
    time.sleep(1)
    started = sh("adb shell am start -n %s/.MainActivity --ez walk_mode true" % package, timeout=120)
    if "Error" in started or "Warning" in started:
        sh("adb shell monkey -p %s -c android.intent.category.LAUNCHER 1" % package, timeout=180)
    time.sleep(8)


def reach_home(package, log, tries=20):
    for _ in range(tries):
        if focused() not in ("", package):
            log("خرجنا من التطبيق (%s) — بنرجّعه" % focused())
            launch(package)
            continue
        xml = dump_xml()
        items = nodes(xml)
        hits = sum(1 for m in HOME_MARKERS if any(m in n["label"] for n in items))
        login = any(any(m in n["label"] for m in LOGIN_MARKERS) for n in items)
        if hits >= 2 and not login:
            return True
        pressed = False
        for label in SHEET_BUTTONS:
            n = find(xml, label)
            if n:
                log("بندوس: %s" % label)
                tap(n["cx"], n["cy"])
                time.sleep(1.2)
                pressed = True
                break
        if not pressed:
            time.sleep(2)
    return False


LECTURE_TOOLS = (
    "المحاضرة PDF",
    "أسئلة من المحاضرة",
    "المهم في المحاضرة",
    "أجزاء المحاضرة",
    "لخص المحاضرة",
    "كروت من المحاضرة",
    "امتحان من المحاضرة",
    "اسأل المحاضرة",
    "عزل الضوضاء",
    "قارن بين محاضرتين",
    "ضغط المحاضرات",
    "حول لـ Opus",
)


def dismiss_alarm(log=None):
    """شاشة الأذان بتطلع فوق التطبيق في وقت الصلاة وبتغطي اللفة كلها — بنقفلها لو ظهرت."""
    for _ in range(3):
        xml = dump_xml()
        node = find(xml, "إيقاف الأذان") or find(xml, "إيقاف الآن")
        if not node:
            return False
        if log:
            log("شاشة الأذان ظهرت — بقفلها")
        tap(node["cx"], node["cy"])
        time.sleep(1.6)
    return True


def seed_walk_lecture(log):
    """بيحط محاضرة تجريبية في مخزن التطبيق على الجهاز قبل المشي.

    الاختبار الآلي مش بيقدر يكتب ملفه على الجهاز في الـCI، فبنكتب المحاضرة
    من هنا عشان شاشة «المحاضرة» وأدواتها تتجرّب على نص حقيقي بالصور.
    """
    try:
        import json as _json
        lecture = {
            "id": "walk-demo",
            "title": "محاضرة الاختبار",
            "subject": "أحياء",
            "mode": "أدق",
            "transcript": "الميتوكوندريا هي مصنع الطاقة في الخلية، وفيها بيحصل التنفس الخلوي اللي بينتج جزيئات الطاقة. "
                          "ودي أهم نقطة في المحاضرة، وقال الدكتور إنها هتيجي في الامتحان.",
            "createdAtMillis": 1766000000000,
            "audioPath": ""
        }
        with open('/tmp/walk_lecture_seed.json', 'w', encoding='utf-8') as f:
            _json.dump(lecture, f, ensure_ascii=False)
        log("محاضرات/seed push: " + sh("adb push /tmp/walk_lecture_seed.json /data/local/tmp/walk_lecture_seed.json", timeout=90).strip()[:120])
        sh("adb shell run-as " + DEFAULT_PACKAGE + " mkdir -p files/lectures", timeout=60)
        out = sh("adb shell run-as " + DEFAULT_PACKAGE + " cp /data/local/tmp/walk_lecture_seed.json files/lectures/walk-demo.json", timeout=60)
        log("محاضرات/seed cp: " + out.strip()[:120])
        log("محاضرات/seed ls: " + sh("adb shell run-as " + DEFAULT_PACKAGE + " ls files/lectures", timeout=60).strip()[:120])
    except Exception as err:
        log("محاضرات/seed وقع: %s" % err)


def open_lectures_section(out, log):
    """يدخل قسم المحاضرات من كارت «محاضراتي» في الرئيسية. يرجّع True لو دخل."""
    card = None
    for _ in range(4):
        card = find(dump_xml(), "محاضراتي")
        if card:
            break
        sh("adb shell input swipe 540 1650 540 850 300", timeout=60)
        time.sleep(1.2)
    if not card:
        return False
    tap(card["cx"], card["cy"])
    time.sleep(2.2)
    return True


def walk_lectures(out, log):
    """قسم المحاضرات: الكارت من الرئيسية، ثم كل أداة تفتح شاشتها.

    الرجوع من أي أداة بيرجّع للرئيسية (زر الرجوع في النظام بيقفل القسم كله)،
    فبندخل القسم من الأول كل مرة — ده أبطأ بس مضمون ومش بيعتمد على إحداثيات.
    """
    try:
        if focused() not in ("", DEFAULT_PACKAGE):
            launch(DEFAULT_PACKAGE)
            time.sleep(6)
        log("محاضرات/صورة الرئيسية: %s" % shot(out, "L00_home"))
        seed_walk_lecture(log)
        if not open_lectures_section(out, log):
            log("محاضرات: مالقيتش كارت «محاضراتي» في الرئيسية")
            log("محاضرات/صورة: %s" % shot(out, "L01_no_card"))
            return
        log("محاضرات/القسم: %s" % shot(out, "L02_lectures_home"))
        log("محاضرات/اللي ظاهر: %s" % " | ".join([n["label"] for n in nodes(dump_xml())][:20]))
        # صورة تانية بعد التمرير لتحت عشان تبان أدوات الملفات
        sh("adb shell input swipe 540 1500 540 700 300", timeout=60)
        time.sleep(1.2)
        log("محاضرات/تحت: %s" % shot(out, "L02b_lectures_bottom"))
        sh("adb shell input keyevent 4", timeout=30)
        time.sleep(1.5)

        opened = 0
        for index, tool in enumerate(LECTURE_TOOLS, start=1):
            if not open_lectures_section(out, log):
                log("محاضرات: مش قادر أدخل القسم تاني للأداة %s" % tool)
                break
            node = find_scrolling(tool)
            if not node:
                log("محاضرات: الأداة مش ظاهرة: %s" % tool)
                sh("adb shell input keyevent 4", timeout=30)
                time.sleep(1.2)
                continue
            tap(node["cx"], node["cy"])
            time.sleep(2.0)
            opened += 1
            log("محاضرات/أداة %s: %s" % (tool, shot(out, "L%02d_tool_%d" % (2 + index, index))))
            sh("adb shell input keyevent 4", timeout=30)
            time.sleep(1.6)
        # شاشة فرع المحاضرة: من كارت «تسجيل المحاضرة»
        if open_lectures_section(out, log):
            rec_card = find_scrolling("تسجيل المحاضرة")
            if rec_card:
                # كارت «تسجيل المحاضرة» بيفتح فرع المحاضرة، ومنه كارت «سجل المحاضرة دلوقتي»
                tap(rec_card["cx"], rec_card["cy"])
                time.sleep(2.4)
                log("محاضرات/فرع المحاضرة: %s" % shot(out, "L20_branch"))
                go_record = find_scrolling("سجل المحاضرة دلوقتي", tries=3)
                if go_record:
                    tap(go_record["cx"], go_record["cy"])
                    time.sleep(2.6)
                else:
                    log("محاضرات: كارت «سجل المحاضرة دلوقتي» مش ظاهر في الفرع")
                log("محاضرات/شاشة التسجيل: %s" % shot(out, "L21_record"))
                # شاشة الإعداد طويلة وزر «ابدأ التسجيل» تحت الطية، فالتمرير مطلوب
                begin = find_scrolling("ابدأ التسجيل", tries=5)
                if begin:
                    tap(begin["cx"], begin["cy"])
                    time.sleep(6.0)
                    log("محاضرات/التسجيل شغال: %s" % shot(out, "L22_recording"))
                    # دوسة على «مهم» عشان العلامة تتحفظ فعلًا وتظهر في شاشة المحاضرة المحفوظة
                    mark = find(dump_xml(), "مهم")
                    if mark:
                        tap(mark["cx"], mark["cy"])
                        time.sleep(1.5)
                        log("محاضرات/علامة مهمة اتحطت")
                    else:
                        log("محاضرات: زرار «مهم» مش ظاهر")
                    stop = find_scrolling("ستوب", tries=3)
                    if stop:
                        tap(stop["cx"], stop["cy"])
                        time.sleep(20.0)
                        log("محاضرات/المحاضرة المحفوظة: %s" % shot(out, "L23_saved"))
                        sh("adb shell input swipe 540 1600 540 800 320", timeout=60)
                        time.sleep(1.4)
                        log("محاضرات/المحاضرة المحفوظة (تحت): %s" % shot(out, "L23b_saved_bottom"))
                    else:
                        log("محاضرات: زرار «ستوب» مش ظاهر")
                else:
                    log("محاضرات: زرار «ابدأ التسجيل» مش ظاهر")
            else:
                log("محاضرات: كارت «تسجيل المحاضرة» مش ظاهر")
            sh("adb shell input keyevent 4", timeout=30)
            time.sleep(1.2)

        # أدوات الملفات على ملف صوت حقيقي: ضغط + تحويل، مع صورة للنتيجة
        sh("adb push app/src/androidTest/assets/mux_sound.m4a /sdcard/Download/mutaalim_test_audio.m4a", timeout=120)
        sh("adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/mutaalim_test_audio.m4a", timeout=60)
        for tool_name, tag in (("ضغط المحاضرات", "L41_compress"), ("حول لـ Opus", "L43_convert")):
            if not open_lectures_section(out, log):
                break
            card = find(dump_xml(), tool_name)
            if not card:
                sh("adb shell input swipe 540 1650 540 850 300", timeout=60)
                time.sleep(1.2)
                card = find(dump_xml(), tool_name)
            if not card:
                log("محاضرات: أداة الملفات مش ظاهرة: %s" % tool_name)
                continue
            tap(card["cx"], card["cy"])
            time.sleep(2.0)
            pick = find(dump_xml(), "اختار ملف صوت")
            if not pick:
                log("محاضرات: زرار اختيار الملف مش ظاهر في %s" % tool_name)
                sh("adb shell input keyevent 4", timeout=30)
                time.sleep(1.2)
                continue
            tap(pick["cx"], pick["cy"])
            time.sleep(3.5)
            log("محاضرات/منتقي الملفات: %s" % shot(out, "L40_picker"))
            target = find(dump_xml(), "mutaalim_test_audio")
            if not target:
                menu = find(dump_xml(), "Show roots")
                if menu:
                    tap(menu["cx"], menu["cy"])
                    time.sleep(1.5)
                for label in ("Downloads", "التنزيلات"):
                    roots = find(dump_xml(), label)
                    if roots:
                        tap(roots["cx"], roots["cy"])
                        time.sleep(2.0)
                        break
                target = find(dump_xml(), "mutaalim_test_audio")
            if target:
                tap(target["cx"], target["cy"])
                time.sleep(9.0)
                log("محاضرات/%s نتيجة: %s" % (tool_name, shot(out, tag + "_result")))
            else:
                log("محاضرات: مالقيتش الملف في المنتقي (%s)" % tool_name)
                log("محاضرات/منتقي: %s" % shot(out, tag + "_picker_stuck"))
                sh("adb shell input keyevent 4", timeout=30)
                time.sleep(1.5)
            sh("adb shell input keyevent 4", timeout=30)
            time.sleep(1.2)

        # محاضرة حقيقية (بيكتبها الاختبار) + PDF بيتفتح جوه التطبيق
        if open_lectures_section(out, log):
            pdf_tool = find(dump_xml(), "المحاضرة PDF")
            if pdf_tool:
                tap(pdf_tool["cx"], pdf_tool["cy"])
                time.sleep(2.0)
                lecture = find(dump_xml(), "محاضرة الاختبار")
                if lecture:
                    tap(lecture["cx"], lecture["cy"])
                    time.sleep(2.2)
                    log("محاضرات/تفاصيل المحاضرة: %s" % shot(out, "L30_lecture_detail"))
                    # تشغيل أداة على النص المفرّغ نفسه
                    summary_chip = find(dump_xml(), "لخص المحاضرة")
                    if summary_chip:
                        tap(summary_chip["cx"], summary_chip["cy"])
                        time.sleep(14)
                        log("محاضرات/ملخص على النص: %s" % shot(out, "L32_tool_on_transcript"))
                    else:
                        log("محاضرات: شريحة «لخص المحاضرة» مش ظاهرة")
                    export = find(dump_xml(), "حفظ PDF")
                    if export:
                        tap(export["cx"], export["cy"])
                        time.sleep(3.0)
                        log("محاضرات/PDF جوه التطبيق: %s" % shot(out, "L31_pdf_in_app"))
                    else:
                        log("محاضرات: زرار «حفظ PDF» مش ظاهر")
                        log("محاضرات/صورة: %s" % shot(out, "L31_no_pdf_button"))
                else:
                    log("محاضرات: مالقيتش «محاضرة الاختبار» في قايمة المحاضرات")
                    log("محاضرات/صورة: %s" % shot(out, "L30_no_demo_lecture"))
            else:
                log("محاضرات: أداة «المحاضرة PDF» مش ظاهرة")
            sh("adb shell input keyevent 4", timeout=30)
            time.sleep(1.2)
        log("محاضرات: الأدوات اللي اتفتحت %d من %d" % (opened, len(LECTURE_TOOLS)))
        log("محاضرات/آخر صورة: %s" % shot(out, "L99_last"))
    except Exception as err:
        log("محاضرات: المشي وقع (%s)" % err)


def main():

    ap = argparse.ArgumentParser()
    ap.add_argument("--package", default=DEFAULT_PACKAGE)
    ap.add_argument("--out", default="walk-output")
    args = ap.parse_args()

    lines = []

    def log(msg):
        line = "[%s] %s" % (time.strftime("%H:%M:%S"), msg)
        lines.append(line)
        print(line, flush=True)

    log("بداية مشي الدفعات")
    launch(args.package)
    # إذن المايك: من غير كده شاشة التسجيل بتقول «مش قادر أبدأ التسجيل» واللفة بتضيع
    grant_out = sh("adb shell pm grant %s android.permission.RECORD_AUDIO" % args.package, timeout=60)
    log("إذن المايك: %s" % (grant_out or "تم"))
    ready = reach_home(args.package, log)
    log("الرئيسية جاهزة: %s" % ready)
    log("صورة الرئيسية: %s" % shot(args.out, "B00_home"))

    # قسم المحاضرات أول حاجة: مشي الدفعات اللي بعده ممكن يقع، والصور لازم تتاخد
    walk_lectures(args.out, log)

    # بعد مشي المحاضرات بنرجّع التطبيق للرئيسية من الأول عشان كارت «دفعات» يبان
    launch(args.package)
    time.sleep(4)
    reach_home(args.package, log)
    dismiss_alarm(log)

    # 1) كارت «دفعات» من الرئيسية
    xml = dump_xml()
    card = find(xml, "دفعات")
    if not card:
        for _ in range(4):
            dismiss_alarm(log)
            sh("adb shell input swipe 540 1300 540 600 320", timeout=60)
            time.sleep(1.2)
            xml = dump_xml()
            card = find(xml, "دفعات")
            if card:
                break
    if not card:
        log("مفيش كارت «دفعات» في الرئيسية")
        log("صورة: %s" % shot(args.out, "B01_no_dofaati_card"))
    else:
        log("بندوس كارت الدفعات: %s" % card["label"])
        tap(card["cx"], card["cy"])
        time.sleep(5)
        log("صورة بعد كارت الدفعات: %s" % shot(args.out, "B02_dofaati_from_card"))
        # شاشة «ادخل بكود» من الhub — مرجع بصري للثمان خانات وزرار الكاميرا.
        try:
            join_btn = find(dump_xml(), "ادخل بكود")
            if join_btn:
                tap(join_btn["cx"], join_btn["cy"])
                time.sleep(4)
                log("صورة شاشة ادخل بكود: %s" % shot(args.out, "B02b_join_by_code"))
                sh("adb shell input keyevent 4", timeout=30)
                time.sleep(2.5)
            else:
                log("مفيش زرار «ادخل بكود» في الhub")
        except Exception as exc:
            log("تعذّر تصوير شاشة ادخل بكود: %s" % exc)
        # الرجوع من شاشة «ادخل بكود» بيرجّع للرئيسية، فبندوس «دفعات» تاني لو الزر مش ظاهر
        if not find(dump_xml(), "اعمل دفعة"):
            nav_item = find(dump_xml(), "دفعات")
            if nav_item:
                log("بنرجع لقسم دفعاتي من الشريط السفلي")
                tap(nav_item["cx"], nav_item["cy"])
                time.sleep(4)
        xml = dump_xml()
        labels = [n["label"] for n in nodes(xml)][:18]
        log("اللي ظاهر: %s" % " | ".join(labels))

        # 3) إنشاء دفعة
        create = find(xml, "اعمل دفعة") or find(xml, "إنشاء") or find(xml, "دفعة جديدة") or find(xml, "جروب جديد")
        if not create:
            log("مفيش زرار إنشاء دفعة على الشاشة")
            log("صورة: %s" % shot(args.out, "B03_no_create"))
        else:
            log("بندوس إنشاء: %s" % create["label"])
            tap(create["cx"], create["cy"])
            time.sleep(4)
            log("صورة شاشة الإنشاء: %s" % shot(args.out, "B04_create_sheet"))
            # اسم الدفعة: إدخال لاتيني لأن adb مش بيكتب عربي
            field = None
            for needle in ("اسم الدفعة", "اسم", "الاسم"):
                field = find(dump_xml(), needle)
                if field:
                    break
            if field:
                tap(field["cx"], field["cy"])
                time.sleep(1)
                sh("adb shell input text 'DemoBatch214'", timeout=60)
                time.sleep(1)
                log("كتبنا اسم الدفعة: DemoBatch214")
            else:
                log("مفيش خانة اسم الدفعة ظاهرة")
            # الدفعة مش بتتحفظ من غير مادة واحدة على الأقل.
            subj = None
            for needle in ("أضف مادة", "مادة"):
                subj = find(dump_xml(), needle)
                if subj:
                    break
            if subj:
                tap(subj["cx"], subj["cy"])
                time.sleep(1)
                sh("adb shell input text 'Math'", timeout=60)
                time.sleep(1)
                close_keyboard()
                plus = find(dump_xml(), "+") or find(dump_xml(), "إضافة")
                if plus:
                    tap(plus["cx"], plus["cy"])
                    time.sleep(1.5)
                    log("أضفنا مادة: Math")
            else:
                log("مفيش خانة مادة ظاهرة")
            log("صورة قبل الحفظ: %s" % shot(args.out, "B05_create_filled"))
            # زرار الحفظ مش عنوان الشاشة: بنستبعد أي عنصر فوق (العنوان) وبننزل لو محتاجين.
            save = None
            for _ in range(3):
                xml_now = dump_xml()
                # الزرار في الشاشة بيبان كبير تحت، بس نصّه مش دايمًا معلّم
                # clickable في شجرة الوصول، فبنقبل أي عنصر تحته بالاسم ده.
                cands = [n for n in nodes(xml_now)
                         if n["cy"] > 500
                         and any(k in n["label"] for k in ("اعمل الدفعة", "إنشاء الدفعة", "حفظ", "تأكيد", "إنشاء"))]
                if cands:
                    cands.sort(key=lambda n: -n["cy"])
                    save = cands[0]
                    break
                swipe_up()
            if save:
                tap(save["cx"], save["cy"])
                time.sleep(5)
                log("صورة بعد الحفظ: %s" % shot(args.out, "B06_created"))
                # بعد الحفظ بيطلع حوار «تم إنشاء الدفعة بنجاح» فيه الكود وزرار
                # «فتح الدفعة». بنفتح الدفعة من الحوار بدل ما ندور على زرار رجوع.
                opened = find(dump_xml(), "فتح الدفعة")
                if opened:
                    log("بندوس فتح الدفعة من حوار النجاح")
                    tap(opened["cx"], opened["cy"])
                    time.sleep(4)
                    log("صورة الدفعة المفتوحة: %s" % shot(args.out, "B06a_batch_opened"))
                    opened_xml = dump_xml()
                    chat_here = find(opened_xml, "شات الدفعة")
                    if chat_here:
                        tap(chat_here["cx"], chat_here["cy"])
                        time.sleep(4)
                        log("صورة محادثة الدفعة: %s" % shot(args.out, "B06c_batch_chat"))
                        log("محادثة الدفعة: %s" % " | ".join(n["label"] for n in nodes(dump_xml()))[:300])
                        sh("adb shell input keyevent 4", timeout=30)
                        time.sleep(2)
                    else:
                        log("مفيش زرار «شات الدفعة» على شاشة الدفعة")
            else:
                log("مفيش زرار حفظ")
                log("صورة: %s" % shot(args.out, "B06_no_save"))

            # كود الدفعة على الشاشة، وبعد كده محاولة انضمام بنفس الكود
            code = None
            for n in nodes(dump_xml()):
                m = re.search(r"(\d{3,4})\s*(\d{3,4})", n["label"])
                if m and "دفعة" not in n["label"]:
                    code = m.group(1) + m.group(2)
                    break
            log("الكود اللي لاقيناه على الشاشة: %s" % (code or "مفيش"))
            if code:
                back_btn = find(dump_xml(), "رجوع")
                if back_btn:
                    tap(back_btn["cx"], back_btn["cy"])
                    time.sleep(2)
                else:
                    # مفيش زرار رجوع على الشاشة: بنرجع بزرار النظام.
                    sh("adb shell input keyevent 4", timeout=30)
                    time.sleep(2)
                join = None
                for _attempt in range(2):
                    join = find(dump_xml(), "ادخل بكود") or find(dump_xml(), "لدي كود")
                    if join:
                        break
                    # بنرجع مرة واحدة بس: الرجوع كتير بيطلّع من التطبيق خالص.
                    log("مفيش مدخل «ادخل بكود» — بنرجع مرة: %s"
                        % " | ".join(n["label"] for n in nodes(dump_xml()))[:200])
                    sh("adb shell input keyevent 4", timeout=30)
                    time.sleep(2)
                if not join:
                    # لو لسه بعيد، بنرجع للتاب السفلي «دفعات» اللي بيفتح الشاشة اللي فيها المدخل.
                    tab = find(dump_xml(), "دفعات")
                    if tab:
                        log("بنرجع لشاشة الدفعات من التاب السفلي")
                        tap(tab["cx"], tab["cy"])
                        time.sleep(3)
                        join = find(dump_xml(), "لدي كود") or find(dump_xml(), "ادخل بكود")
                if join:
                    tap(join["cx"], join["cy"])
                    time.sleep(2)
                    field2 = None
                    for n in nodes(dump_xml()):
                        if "EditText" in n.get("cls", ""):
                            field2 = n
                            break
                    if field2:
                        tap(field2["cx"], field2["cy"])
                        time.sleep(1)
                        sh("adb shell input text '%s'" % code, timeout=60)
                        close_keyboard()
                        go2 = find(dump_xml(), "انضم") or find(dump_xml(), "تأكيد") or find(dump_xml(), "دخول")
                        if go2:
                            tap(go2["cx"], go2["cy"])
                            time.sleep(4)
                        after = dump_xml()
                        texts = [n["label"] for n in nodes(after)]
                        rejected = [t for t in texts if ("غير مسجل" in t) or ("لا توجد دفعة" in t) or ("مش موجود" in t)]
                        accepted = [t for t in texts if ("تم الانضمام" in t) or ("انضممت" in t) or ("أهلاً" in t)]
                        verdict = "نجح" if accepted else ("مرفوض" if rejected else "مش واضح")
                        log("نتيجة الانضمام بالكود %s: %s | على الشاشة: %s" % (code, verdict, " | ".join(texts)[:300]))
                        log("صورة بعد محاولة الانضمام: %s" % shot(args.out, "B06b_join_with_code"))
                        # محادثة الدفعة: لو الانضمام نجح بنفتح المحادثة ونصوّرها
                        chat = (find(after, "شات الدفعة") or find(after, "المحادثة")
                                or find(after, "الشات") or find(after, "دردشة") or find(after, "رسائل"))
                        if chat:
                            tap(chat["cx"], chat["cy"])
                            time.sleep(4)
                            log("صورة محادثة الدفعة: %s" % shot(args.out, "B06c_batch_chat"))
                            log("محادثة الدفعة على الشاشة: %s" % " | ".join(n["label"] for n in nodes(dump_xml()))[:300])
                        else:
                            log("مفيش زرار محادثة في شاشة الدفعة")
                    else:
                        log("مفيش خانة كود في شاشة الانضمام")

        # 3b) الانضمام بالكود: بنعيد تشغيل التطبيق ونروح لشاشة الدفعات من التاب
        # السفلي، بدل ما نعتمد على الرجوع اللي كان بيطلّعنا من التطبيق خالص.
        sh("adb shell am force-stop %s" % args.package, timeout=60)
        sh("adb shell monkey -p %s -c android.intent.category.LAUNCHER 1" % args.package, timeout=60)
        time.sleep(9)
        skip3 = find(dump_xml(), "تخطي")
        if skip3:
            tap(skip3["cx"], skip3["cy"])
            time.sleep(2)
        tab3 = find(dump_xml(), "دفعات")
        if tab3:
            tap(tab3["cx"], tab3["cy"])
            time.sleep(4)
        log("شاشة الدفعات بعد إعادة التشغيل: %s" % " | ".join(n["label"] for n in nodes(dump_xml()))[:220])
        join_entry = find(dump_xml(), "ادخل بكود") or find(dump_xml(), "لدي كود")
        if join_entry:
            tap(join_entry["cx"], join_entry["cy"])
            time.sleep(3)
            # خانة الكود مش دايمًا بتظهر كـEditText في شجرة الوصول، فبندوّر
            # على أي حاجة شكلها خانة إدخال، وإلا بندوس في نص الورقة.
            sheet = nodes(dump_xml())
            log("ورقة الانضمام: %s" % " | ".join(n["label"] for n in sheet)[:300])
            field3 = None
            for n in sheet:
                if "Edit" in n.get("cls", ""):
                    field3 = n
                    break
            if field3 is None:
                for n in sheet:
                    if "كود" in n["label"] and "ادخل" not in n["label"]:
                        field3 = n
                        break
            if field3 is None:
                for n in sheet:
                    if 300 < n["cy"] < 1500:
                        field3 = n
                        break
            join_code = code or ""
            log("شاشة الانضمام مفتوحة، الكود اللي هنكتبه: %s" % (join_code or "مفيش"))
            if field3 and join_code:
                tap(field3["cx"], field3["cy"])
                time.sleep(1)
                sh("adb shell input text '%s'" % join_code, timeout=60)
                close_keyboard()
                go3 = find(dump_xml(), "انضم") or find(dump_xml(), "تأكيد") or find(dump_xml(), "دخول")
                if go3:
                    tap(go3["cx"], go3["cy"])
                    time.sleep(5)
                after3 = dump_xml()
                texts3 = [n["label"] for n in nodes(after3)]
                rejected3 = [t for t in texts3 if ("غير مسجل" in t) or ("لا توجد دفعة" in t) or ("مش موجود" in t)]
                accepted3 = [t for t in texts3 if ("تم الانضمام" in t) or ("انضممت" in t) or ("أهلاً" in t) or ("طلبك" in t)]
                log("نتيجة الانضمام بالكود %s: %s | على الشاشة: %s"
                    % (join_code, "نجح" if accepted3 else ("مرفوض" if rejected3 else "مش واضح"),
                       " | ".join(texts3)[:300]))
                log("صورة بعد الانضمام: %s" % shot(args.out, "B06b_join_with_code"))
            else:
                log("مفيش خانة كود أو مفيش كود")
        else:
            log("مفيش مدخل «ادخل بكود» في شاشة الدفعات")

        # 4) التابات الأربعة
        for i, tab in enumerate(TAB_LABELS, start=1):
            xml = dump_xml()
            n = find(xml, tab)
            if not n:
                log("التاب مش موجود: %s" % tab)
                continue
            tap(n["cx"], n["cy"])
            time.sleep(3)
            log("تاب %s: %s" % (tab, shot(args.out, "B07_tab_%02d_%s" % (i, tab))))
        log("صورة آخر شاشة: %s" % shot(args.out, "B08_last"))

    # 2) تاب الدفعات من الشريط السفلي
    sh("adb shell input keyevent KEYCODE_BACK", timeout=60)
    time.sleep(2)
    if focused() not in ("", args.package):
        launch(args.package)
        reach_home(args.package, log)
    xml = dump_xml()
    # الشريط السفلي: آخر عنصر فيه «دفعات»
    tab_node = None
    for n in nodes(xml):
        if "دفعات" in n["label"] and n["cy"] > 1400:
            tab_node = n
            break
    if not tab_node:
        log("مفيش تاب «دفعات» في الشريط السفلي")
        log("صورة: %s" % shot(args.out, "B09_no_dofaati_tab"))
    else:
        log("بندوس تاب الدفعات السفلي: %s" % tab_node["label"])
        tap(tab_node["cx"], tab_node["cy"])
        time.sleep(5)
        log("صورة من التاب: %s" % shot(args.out, "B10_dofaati_from_tab"))
        log("اللي ظاهر: %s" % " | ".join([n["label"] for n in nodes(dump_xml())][:18]))

    os.makedirs(args.out, exist_ok=True)
    with open(os.path.join(args.out, "walk_dofaati.log"), "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
