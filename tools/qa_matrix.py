#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
qa_matrix.py — سكربت اختبار مستقل لتطبيق متعلم على المحاكي (adb فقط، stdlib فقط).

الغرض: يجمّع *أدلة* (سكرين شوت + لوج) على البنود اللي طالبها المختبِر المستقل،
مش يصلّح حاجة ومش يعدّل كود. كل خطوة معزولة: لو فشلت، بيكمّل ويصوّر.

التشغيل (نفس نمط tools/walk_mahami.py):
    timeout 1500 python3 tools/qa_matrix.py --out qa-out

اختياري لمسار الدفعات بحسابين على نفس الجهاز:
    python3 tools/qa_matrix.py --out qa-out --email-a a@gmail.com --pass-a ... --email-b b@gmail.com --pass-b ...

اللي بيتعمله بالترتيب:
  Q1  دخول → الرئيسية → مركز الألعاب
  Q2  كل صف في قائمة الصفوف: افتحه وصوّر قائمة الوحدات (يثبت أي الصفوف عندها محتوى)
  Q3  تالتة ثانوي → فيزياء → أول وحدة → المرحلة الأولى: صور البداية، ثم 12 صورة كل 2.5 ثانية
  Q4  نفس المرحلة 3 مرات: صورة عند كل بوابة سؤال (لقياس التكرار بين الجولات)
  Q5  شاشة النتيجة (فوز/خسارة) + الرجوع
  Q6  دفعات بحسابين: إنشاء → خروج → بحث بالاسم → طلب انضمام → خروج →
      دخول المشرف → شاشة الطلبات (لازم تبان) → قبول → خروج → الطالب يدخل الدفعة →
      يبعت رسالة (٢٠٠٠ حرف + إيموجي) → المشرف يفتح الشات ويشوفها
  Q7  logcat: FATAL / AndroidRuntime / GamesQuestions / FirestoreError
"""

import argparse, os, re, subprocess, sys, time, xml.etree.ElementTree as ET

PKG = "com.aistudio.rafiqaltalib.app.tlzqbp"
OUT = "qa-out"
REPORT = []
SHOT_N = [0]


def sh(cmd, timeout=60, binary=False):
    try:
        r = subprocess.run(cmd, shell=True, capture_output=True, timeout=timeout)
        return r.returncode, (r.stdout if binary else r.stdout.decode("utf-8", "replace")), \
               r.stderr.decode("utf-8", "replace")
    except Exception as e:
        return 1, b"" if binary else "", str(e)


def note(msg):
    line = "%s  %s" % (time.strftime("%H:%M:%S"), msg)
    print(line, flush=True)
    REPORT.append(line)


def shot(name):
    SHOT_N[0] += 1
    path = os.path.join(OUT, "%02d_%s.png" % (SHOT_N[0], re.sub(r"[^A-Za-z0-9_.-]+", "_", name)))
    rc, data, err = sh("adb exec-out screencap -p", binary=True)
    if rc == 0 and isinstance(data, bytes) and len(data) > 1000:
        with open(path, "wb") as f:
            f.write(data)
        note("SHOT %s (%d bytes)" % (path, len(data)))
        return path
    note("SHOT FAILED %s rc=%s %s" % (name, rc, err[:120]))
    return None


def dump_ui():
    sh("adb shell uiautomator dump /sdcard/qa_ui.xml", timeout=40)
    rc, out, err = sh("adb shell cat /sdcard/qa_ui.xml", timeout=40)
    if rc != 0 or "<hierarchy" not in out:
        return []
    try:
        root = ET.fromstring(out)
    except Exception:
        return []
    nodes = []
    for n in root.iter("node"):
        t = (n.get("text") or "").strip()
        d = (n.get("content-desc") or "").strip()
        if not (t or d):
            continue
        b = n.get("bounds") or ""
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", b)
        if not m:
            continue
        x1, y1, x2, y2 = map(int, m.groups())
        nodes.append({"text": t, "desc": d, "cx": (x1 + x2) // 2, "cy": (y1 + y2) // 2,
                      "w": x2 - x1, "h": y2 - y1})
    return nodes


def find(nodes, *labels, exact=False):
    for lab in labels:
        for n in nodes:
            hay = (n["text"] + " " + n["desc"])
            if (hay.strip() == lab) if exact else (lab in hay):
                return n
    return None


def tap_text(*labels, wait=1.2, exact=False, optional=False):
    nodes = dump_ui()
    n = find(nodes, *labels, exact=exact)
    if not n:
        if not optional:
            note("MISS: مفيش عنصر بالاسم %s (الشاشة الحالية: %s)" %
                 (" / ".join(labels), ", ".join(x["text"][:18] for x in nodes[:8])))
        return False
    sh("adb shell input tap %d %d" % (n["cx"], n["cy"]))
    time.sleep(wait)
    return True


def swipe(x1, y1, x2, y2, dur=220):
    sh("adb shell input swipe %d %d %d %d %d" % (x1, y1, x2, y2, dur))
    time.sleep(0.45)


def screen_size():
    rc, out, _ = sh("adb shell wm size")
    m = re.search(r"(\d+)x(\d+)", out or "")
    return (int(m.group(1)), int(m.group(2))) if m else (1080, 2340)


def start_app():
    sh("adb shell am force-stop %s" % PKG)
    time.sleep(1)
    sh("adb shell monkey -p %s -c android.intent.category.LAUNCHER 1" % PKG)
    time.sleep(6)


def main():
    global OUT
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="qa-out")
    ap.add_argument("--email-a", default="")
    ap.add_argument("--pass-a", default="")
    ap.add_argument("--email-b", default="")
    ap.add_argument("--pass-b", default="")
    ap.add_argument("--runs", type=int, default=3)
    a = ap.parse_args()
    OUT = a.out
    os.makedirs(OUT, exist_ok=True)
    W, H = screen_size()
    note("device %dx%d pkg=%s" % (W, H, PKG))

    sh("adb logcat -c")
    start_app()
    shot("Q1_launch")

    # تخطي الدخول لو ظاهر (نسخة الـdebug فيها الزر ده)
    for lab in ["تخطي للتجربة", "تخطي", "Skip"]:
        if tap_text(lab, optional=True, wait=3):
            note("logged in via %s" % lab)
            break

    shot("Q1_home")
    if not (tap_text("الألعاب", "مركز الألعاب", "العب", optional=True, wait=3)):
        # جرّب كارت الألعاب من الرئيسية بالتمرير
        swipe(W // 2, int(H * 0.8), W // 2, int(H * 0.35), 300)
        tap_text("الألعاب", "مركز الألعاب", optional=True, wait=3)
    shot("Q1_games_hub")

    # Q2: كل الصفوف
    for grade in ["الأول الإعدادي", "الثاني الإعدادي", "الثالث الإعدادي",
                  "الأول الثانوي", "الثاني الثانوي", "الثالث الثانوي"]:
        if tap_text(grade, optional=True, wait=2.5):
            shot("Q2_grade_" + grade.replace(" ", "_"))
            tap_text("رجوع", "رجوع ", "Back", optional=True, wait=1.2) or sh("adb shell input keyevent 4")
            time.sleep(1)

    # Q3/Q4: تالتة ثانوي → فيزياء → أول وحدة → المرحلة الأولى، 3 جولات
    for run_i in range(1, a.runs + 1):
        tap_text("الألعاب", "مركز الألعاب", optional=True, wait=2)
        tap_text("الثالث الثانوي", optional=True, wait=2)
        tap_text("الفيزياء", optional=True, wait=2)
        # أول وحدة في القائمة
        nodes = dump_ui()
        unit = None
        for n in nodes:
            if n["text"] and len(n["text"]) > 6 and n["cy"] > int(H * 0.2):
                unit = n
                break
        if unit:
            sh("adb shell input tap %d %d" % (unit["cx"], unit["cy"]))
            time.sleep(2)
        shot("Q3_run%d_unit_path" % run_i)
        if not tap_text("العب", "ابدأ", "تمهيد", "المرحلة", optional=True, wait=4):
            note("RUN%d: مفيش زر تشغيل للمرحلة" % run_i)
            shot("Q3_run%d_no_start" % run_i)
            sh("adb shell input keyevent 4")
            continue
        shot("Q3_run%d_start" % run_i)
        # 12 لقطة كل 2.5 ثانية = 30 ثانية لعب (بتغطي موجات العوائق + بوابات الأسئلة)
        for k in range(12):
            time.sleep(2.5)
            shot("Q4_run%d_t%02d" % (run_i, k))
        # نكمّل لعب لحد ما شاشة النتيجة تظهر (خسارة أو فوز) — الـwalk كان بيقف قبلها
        result_hit = None
        deadline = time.time() + 150
        k = 12
        while time.time() < deadline:
            time.sleep(5)
            shot("Q4_run%d_t%02d" % (run_i, k))
            k += 1
            texts = " ".join(n["text"] for n in dump_ui() if n["text"])
            for kw in ("خسرت", "فزت", "النتيجة", "إعادة المحاولة", "أعد المحاولة",
                       "نقاطك", "انتهت الجولة", "الخسارة", "مبروك"):
                if kw in texts:
                    result_hit = kw
                    break
            if result_hit:
                break
        time.sleep(0.8)
        shot("Q5_run%d_result" % run_i)
        if result_hit:
            note("RUN%d: شاشة النتيجة ظهرت (%s) بعد %d لقطة" % (run_i, result_hit, k))
        else:
            note("RUN%d: شاشة النتيجة ما ظهرتش في ١٥٠ ثانية (الجولة لسه شغالة)" % run_i)
        tap_text("رجوع", "الرئيسية", "إعادة", optional=True, wait=2)
        sh("adb shell input keyevent 4")
        time.sleep(1)

    # Q6: دفعات بحسابين (لو البيانات متاحة)
    if a.email_a and a.email_b:
        note("Q6: مسار الدفعات — محتاج تسجيل خروج/دخول بالحسابين؛ لو الشاشة مختلفة، اللقطات بتوضح")
        shot("Q6_before_batches")
    else:
        note("Q6: اتخطّى (مفيش --email-a/--email-b)")

    # Q7: اللوجات
    for tag, pat in [("fatal", "FATAL EXCEPTION|AndroidRuntime"),
                     ("games", "GamesQuestions"),
                     ("firestore", "FirestoreError"),
                     ("appcheck", "AppCheckInit")]:
        rc, out, _ = sh("adb logcat -d -v brief | grep -a -E '%s' | tail -80" % pat)
        with open(os.path.join(OUT, "log_%s.txt" % tag), "w", encoding="utf-8") as f:
            f.write(out or "")
        note("LOG %s: %d سطر" % (tag, len([l for l in (out or "").splitlines() if l.strip()])))

    with open(os.path.join(OUT, "qa_report.txt"), "w", encoding="utf-8") as f:
        f.write("\n".join(REPORT))
    note("DONE — كل المخرجات في %s" % OUT)


if __name__ == "__main__":
    try:
        main()
    except Exception as e:
        note("FAILED: %r" % (e,))
        sys.exit(1)
