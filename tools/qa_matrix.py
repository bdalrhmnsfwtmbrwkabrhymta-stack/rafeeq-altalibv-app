#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
qa_matrix.py v2 — اختبار مستقل لتطبيق متعلم على المحاكي (adb + uiautomator، stdlib فقط).

v2 بيحل مشكلة v1: كان بيتوه في التنقل. دلوقتي كل خطوة بتتأكد من نص الشاشة قبل ما تكمّل،
وبيسجّل نص الشاشة (uiautomator dump) في ملف JSONL مع كل لقطة — فالتكرار والأسئلة تتقرأ من
النص نفسه مش من الصور.

    timeout 1800 python3 tools/qa_matrix.py --out qa-out

المخرجات في qa-out/:
  NN_<step>.png        لقطات
  qa_report.txt        سجل الخطوات (نجح/فشل كل خطوة)
  qa_ui.jsonl          نص الشاشة لكل لقطة (سطر JSON لكل لقطة)
  qa_questions.txt     نص كل بوابة سؤال اتلقطت (سؤال + الاختيارات)
  log_*.txt            logcat (fatal / games / firestore / appcheck)
"""

import argparse, json, os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

PKG = "com.aistudio.rafiqaltalib.app.tlzqbp"
OUT = "qa-out"
REPORT, UI_LOG, QUESTIONS = [], [], []
N = [0]


def sh(cmd, timeout=60, binary=False):
    try:
        r = subprocess.run(cmd, shell=True, capture_output=True, timeout=timeout)
        out = r.stdout if binary else r.stdout.decode("utf-8", "replace")
        return r.returncode, out, r.stderr.decode("utf-8", "replace")
    except Exception as e:
        return 1, b"" if binary else "", str(e)


def note(msg):
    line = "%s  %s" % (time.strftime("%H:%M:%S"), msg)
    print(line, flush=True)
    REPORT.append(line)


def dump_ui():
    sh("adb shell uiautomator dump /sdcard/qa_ui.xml", timeout=40)
    rc, out, _ = sh("adb shell cat /sdcard/qa_ui.xml", timeout=40)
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
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds") or "")
        if not m:
            continue
        x1, y1, x2, y2 = map(int, m.groups())
        nodes.append({"t": t, "d": d, "cx": (x1 + x2) // 2, "cy": (y1 + y2) // 2,
                      "w": x2 - x1, "h": y2 - y1})
    return nodes


def texts(nodes):
    return [n["t"] or n["d"] for n in nodes]


def screen_blob(nodes):
    return " | ".join(texts(nodes))


def find(nodes, *subs, exclude=None):
    for sub in subs:
        for n in nodes:
            hay = n["t"] + " " + n["d"]
            if sub in hay and (exclude is None or exclude not in hay):
                return n
    return None


def tap_node(n):
    sh("adb shell input tap %d %d" % (n["cx"], n["cy"]))
    time.sleep(1.2)


def tap_text(*subs, wait=1.5, required=True):
    nodes = dump_ui()
    n = find(nodes, *subs)
    if not n:
        if required:
            note("MISS: مفيش عنصر فيه %s | الشاشة: %s" % (" / ".join(subs), screen_blob(nodes)[:160]))
        return False
    tap_node(n)
    time.sleep(wait)
    return True


def shot(name):
    N[0] += 1
    path = os.path.join(OUT, "%02d_%s.png" % (N[0], re.sub(r"[^A-Za-z0-9_.-]+", "_", name)))
    rc, data, err = sh("adb exec-out screencap -p", binary=True)
    nodes = dump_ui()
    if rc == 0 and isinstance(data, bytes) and len(data) > 5000:
        with open(path, "wb") as f:
            f.write(data)
        UI_LOG.append({"shot": os.path.basename(path), "ts": time.strftime("%H:%M:%S"), "text": texts(nodes)})
        note("SHOT %s (%d bytes) | %s" % (path, len(data), screen_blob(nodes)[:120]))
        return path
    note("SHOT FAILED %s rc=%s" % (name, rc))
    return None


def wait_for(cond, timeout=40, label=""):
    t0 = time.time()
    while time.time() - t0 < timeout:
        nodes = dump_ui()
        if cond(nodes):
            note("WAIT ok %s بعد %.0fث" % (label, time.time() - t0))
            return nodes
        time.sleep(2)
    note("WAIT timeout %s بعد %dث" % (label, timeout))
    return None


def is_stage(nodes):
    blob = screen_blob(nodes)
    return ("البوابات" in blob and "موجة" in blob) or "اقفز" in blob


def collect_question(nodes):
    """يستخرج سؤال البوابة: أطول نص فيه '؟' أو ':' في النص العلوي + الاختيارات القصيرة."""
    cand = [n["t"] for n in nodes if n["t"] and (n["t"].endswith("؟") or n["t"].endswith(":")) and len(n["t"]) > 12]
    opts = [n["t"] for n in nodes if n["t"] and 2 <= len(n["t"]) <= 45 and not n["t"].endswith(("؟", ":"))]
    if cand:
        QUESTIONS.append({"ts": time.strftime("%H:%M:%S"), "q": cand[0], "screen": texts(nodes)})
        return True
    return False


def run_stage(tag):
    """يضغط العب المرحلة، يستنى بدء اللعب، يلعب 40 ثانية لقطات، ويسجل البوابات."""
    if not tap_text("العب المرحلة", "العب", "ابدأ", wait=2):
        shot(tag + "_no_start_button")
        return False
    nodes = wait_for(is_stage, timeout=45, label="بدء المرحلة")
    shot(tag + "_start")
    if nodes is None:
        shot(tag + "_stage_not_started")
        return False
    seen = 0
    for i in range(24):
        time.sleep(1.5)
        nodes = dump_ui()
        if collect_question(nodes):
            seen += 1
            shot("%s_gate_%02d" % (tag, seen))
        if i % 6 == 0:
            shot("%s_t%02d" % (tag, i))
        blob = screen_blob(nodes)
        if "النتيجة" in blob or "إعادة" in blob or "نهاية" in blob:
            note("%s: وصلنا شاشة النتيجة" % tag)
            break
    shot(tag + "_end")
    return True


def main():
    global OUT
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="qa-out")
    ap.add_argument("--runs", type=int, default=3)
    ap.add_argument("--grade", default="الثالث الثانوي")
    ap.add_argument("--subject", default="الفيزياء")
    a = ap.parse_args()
    OUT = a.out
    os.makedirs(OUT, exist_ok=True)

    sh("adb logcat -c")
    sh("adb shell am force-stop %s" % PKG)
    time.sleep(1)
    sh("adb shell monkey -p %s -c android.intent.category.LAUNCHER 1" % PKG)
    time.sleep(7)
    shot("Q1_launch")
    for lab in ("تخطي للتجربة", "تخطي"):
        if tap_text(lab, wait=3, required=False):
            note("دخلنا بـ%s" % lab)
            break
    shot("Q1_home")

    # مركز الألعاب
    if not tap_text("مركز الألعاب", "الألعاب", "العب فورًا", wait=3, required=False):
        note("مش لاقي كارت الألعاب في الرئيسية")
        shot("Q1_home_no_games_card")
        return finish()
    nodes = wait_for(lambda n: "مسار الوحدة" in screen_blob(n) or "أسئلة المنهج" in screen_blob(n),
                     timeout=20, label="مركز الألعاب")
    shot("Q1_games_hub")
    if nodes is None:
        return finish()

    # مسار الوحدة
    if tap_text("مسار الوحدة", wait=3, required=False):
        nodes = dump_ui()
        # لو ظهر منتقي صفوف
        if not ("مسار الوحدة:" in screen_blob(nodes)):
            tap_text(a.grade, wait=2, required=False)
            tap_text(a.subject, wait=2, required=False)
            # أول وحدة
            nodes = dump_ui()
            unit = None
            for n in nodes:
                if n["t"] and len(n["t"]) > 6 and n["cy"] > 300 and "مسار" not in n["t"]:
                    unit = n
                    break
            if unit:
                tap_node(unit)
                time.sleep(2)
        shot("Q2_unit_path")
        for r in range(1, a.runs + 1):
            if not ("مسار الوحدة" in screen_blob(dump_ui())):
                note("RUN%d: مش على مسار الوحدة" % r)
                shot("Q2_run%d_not_on_path" % r)
                sh("adb shell input keyevent 4")
                time.sleep(1)
                continue
            run_stage("Q3_run%d" % r)
            sh("adb shell input keyevent 4")
            time.sleep(1.5)
    else:
        shot("Q2_no_unit_path")

    # قائمة الصفوف من «أسئلة المنهج»
    sh("adb shell input keyevent 4")
    time.sleep(1)
    if tap_text("أسئلة المنهج", wait=3, required=False):
        shot("Q4_subjects_grades")
        nodes = dump_ui()
        grades = [n for n in nodes if n["t"] and ("ابتدائي" in n["t"] or "الإعدادي" in n["t"] or "الثانوي" in n["t"])]
        note("Q4: عدد الصفوف الظاهرة = %d | %s" % (len(grades), " / ".join(g["t"] for g in grades)[:200]))
        for g in grades[:12]:
            tap_node(g)
            shot("Q4_grade_%s" % re.sub(r"[^A-Za-z0-9]+", "_", g["t"])[:24])
            sh("adb shell input keyevent 4")
            time.sleep(1)
    else:
        shot("Q4_no_questions_card")

    for tag, pat in (("fatal", "FATAL EXCEPTION|AndroidRuntime"),
                     ("games", "GamesQuestions"),
                     ("firestore", "FirestoreError"),
                     ("appcheck", "AppCheckInit")):
        rc, out, _ = sh("adb logcat -d -v brief | grep -a -E '%s' | tail -120" % pat)
        with open(os.path.join(OUT, "log_%s.txt" % tag), "w", encoding="utf-8") as f:
            f.write(out or "")
        note("LOG %s: %d سطر" % (tag, len([l for l in (out or "").splitlines() if l.strip()])))
    finish()


def finish():
    with open(os.path.join(OUT, "qa_report.txt"), "w", encoding="utf-8") as f:
        f.write("\n".join(REPORT))
    with open(os.path.join(OUT, "qa_ui.jsonl"), "w", encoding="utf-8") as f:
        for row in UI_LOG:
            f.write(json.dumps(row, ensure_ascii=False) + "\n")
    with open(os.path.join(OUT, "qa_questions.txt"), "w", encoding="utf-8") as f:
        for q in QUESTIONS:
            f.write("%s\t%s\n" % (q["ts"], q["q"]))
    note("DONE — %d لقطة، %d سؤال، المخرجات في %s" % (N[0], len(QUESTIONS), OUT))
    with open(os.path.join(OUT, "qa_report.txt"), "w", encoding="utf-8") as f:
        f.write("\n".join(REPORT))
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main() or 0)
    except Exception as e:
        note("FAILED: %r" % (e,))
        finish()
        sys.exit(1)
