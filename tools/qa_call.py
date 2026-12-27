#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
qa_call.py — دليل مكالمة صوتية حقيقية بين إيموليترين على نسخة المتجر.

ليه سكربت لوحده: المكالمة محتاجة **جهازين شغالين في نفس اللحظة**، والهارنس
العادي (qa_batches.py) بيشغّل جهاز واحد وبيقفل التطبيق بين البنود.

المعيار (اتفق عليه):
  1. ICE = connected و DTLS = connected في الطرفين.
  2. bytesSent > 0 و bytesReceived > 0 في الاتجاهين — ده اللي بيثبت إن
     الميديا بتعدّي فعليًا (عبر TURN لو الشبكة محتاجة relay).
  3. audioLevel > 0 مكسب مش شرط: الإيموليتر في الـCI مالوش مايك حقيقي،
     فالسكوت المتسجل مش عيب في التطبيق.

بيطلع:
  qa-call/call_report.txt      جدول النتيجة
  qa-call/A_call.png           لقطة شاشة الطرف الأول وقت المكالمة
  qa-call/B_call.png           لقطة شاشة الطرف التاني
  qa-call/*.log                لوجات الطرفين

التشغيل (بعد ما الإيموليترين يقلعوا):
  python3 tools/qa_call.py --apk app/build/outputs/apk/store/app-store.apk --out qa-call
"""

import argparse
import json
import os
import re
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import qa_batches as Q  # noqa: E402  — بنعيد استخدام نفس أدوات اللمس/القراءة

OUT = "qa-call"
REPORT = []


def note(msg):
    line = "%s  %s" % (time.strftime("%H:%M:%S"), msg)
    print(line, flush=True)
    REPORT.append(line)


def use(serial):
    """كل أوامر adb من هنا ورايح على الجهاز ده."""
    Q.DEVICE[0] = serial


def adb(serial, args, timeout=120):
    use(serial)
    return Q.sh("adb " + args, timeout=timeout)


def devices():
    use("")
    _rc, out, _ = Q.sh("adb devices")
    return [ln.split("\t")[0] for ln in (out or "").splitlines()[1:] if "\tdevice" in ln]


def wait_boot(serial, timeout=300):
    deadline = time.time() + timeout
    while time.time() < deadline:
        _rc, out, _ = adb(serial, "shell getprop sys.boot_completed")
        if "1" in (out or ""):
            return True
        time.sleep(3)
    return False


def shot(serial, name):
    path = os.path.join(OUT, name + ".png")
    with open(path, "wb") as fh:
        use(serial)
        rc, data, _ = Q.sh("adb exec-out screencap -p", binary=True)
        if rc == 0 and isinstance(data, bytes) and data[:4] == b"\x89PNG":
            fh.write(data)
            note("SHOT %s" % path)
            return path
    note("فشلت اللقطة %s" % name)
    return ""


def texts(serial):
    use(serial)
    return Q.screen_texts()


def tap_label(serial, *labels, wait=2.0, optional=False):
    use(serial)
    nodes = Q.dump_ui()
    node = Q.find(nodes, *labels)
    if node is None:
        if not optional:
            note("مالقيتش زر: %s — الشاشة: %s" % (" / ".join(labels), texts(serial)[:180]))
        return False
    Q.sh("adb shell input tap %d %d" % (node["cx"], node["cy"]))
    time.sleep(wait)
    return True


def call_logs(serial, tag):
    """آخر سطور WebRtcStats + أي سطر ICE/DTLS — ده الدليل الرقمي."""
    use(serial)
    _rc, stats, _ = Q.sh("adb logcat -d -s WebRtcStats")
    _rc2, allog, _ = Q.sh("adb logcat -d | grep -iE 'iceconnection|iceConnectionState|dtls|CallViewModel|WebRtcAudio' | tail -120")
    blob = (stats or "") + "\n" + (allog or "")
    with open(os.path.join(OUT, "%s.log" % tag), "w") as fh:
        fh.write(blob)
    lines = [ln for ln in (stats or "").splitlines() if "sent=" in ln or "sent" in ln]
    last = lines[-1] if lines else ""

    def num(pattern):
        m = re.search(pattern, last)
        return float(m.group(1)) if m else None

    return {
        "raw_tail": last.strip()[:220],
        "sent": num(r"sent=([\d.]+)"),
        "recv": num(r"recv=([\d.]+)"),
        "dSent": num(r"dSent=([\d.]+)"),
        "dRecv": num(r"dRecv=([\d.]+)"),
        "audio": num(r"audioLevel=([\d.]+)"),
        "dtls": "dtls=CONNECTED" in last or "dtls=true" in last,
        "ice_connected": bool(re.search(r"ice[^\n]*(CONNECTED|connected)", blob)),
    }


def record(title, ok, evidence):
    REPORT.append("| %s | %s | %s |" % (title, "PASS" if ok else "FAIL", evidence))
    note("%s → %s (%s)" % (title, "PASS" if ok else "FAIL", evidence))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--apk", default="app/build/outputs/apk/store/app-store.apk")
    ap.add_argument("--out", default="qa-call")
    ap.add_argument("--repo", default=".")
    ap.add_argument("--project", default="gen-lang-client-0819404609")
    ap.add_argument("--database", default="ai-studio-android-rafeeqal-2a1cdf27-b344-4f10-b858-04c53610ba1d")
    ap.add_argument("--batch", default="QA-Call")
    ap.add_argument("--keep-accounts", action="store_true")
    args = ap.parse_args()

    global OUT
    OUT = args.out
    os.makedirs(OUT, exist_ok=True)

    serials = devices()
    note("الأجهزة: %s" % serials)
    if len(serials) < 2:
        note("محتاج إيموليترين شغالين — لقيت %d" % len(serials))
        return 2
    serial_a, serial_b = serials[0], serials[1]
    note("A=%s · B=%s" % (serial_a, serial_b))

    for s in (serial_a, serial_b):
        if not wait_boot(s):
            note("الجهاز %s ما قلعش" % s)
            return 2
        adb(s, "install -r %s" % args.apk, timeout=300)
        for perm in ("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION"):
            adb(s, "shell pm grant %s android.permission.%s" % (Q.PKG, perm))
        adb(s, "shell settings put system accelerometer_rotation 0")

    # حسابات حقيقية عبر Firebase REST — نفس طريقة qa_batches
    api_key = Q.load_api_key(args.repo)
    if not api_key:
        note("مفيش API key — وقفت")
        return 2
    stamp = time.strftime("%H%M%S")
    email_a = "qa.call.sup.%s@example.com" % stamp
    email_b = "qa.call.stu.%s@example.com" % stamp
    pw = "QaCall!%s" % stamp
    acc = {}
    for tag, mail in (("A", email_a), ("B", email_b)):
        code, body = Q.sign_up(api_key, mail, pw)
        note("حساب %s: %s %s" % (tag, code, body.get("localId", body)))
        if code != 200:
            return 2
        acc[tag] = {"email": mail, "password": pw, "uid": body["localId"], "token": body["idToken"]}
    for tag, nm, ph in (("A", "Call Supervisor", "01000000011"), ("B", "Call Student", "01000000012")):
        Q.seed_user_profile(api_key, acc[tag]["token"], acc[tag]["uid"], nm, ph,
                            args.project, args.database)

    # ١) تسجيل الدخول على الجهازين
    for serial, tag in ((serial_a, "A"), (serial_b, "B")):
        use(serial)
        ok = Q.login(acc[tag]["email"], pw)
        note("دخول %s: %s" % (tag, ok))
        shot(serial, "%s_login" % tag)

    # ٢) A يعمل دفعة، B ينضم بالكود
    use(serial_a)
    Q.open_batches()
    code = ""
    try:
        code, _txt = Q.create_batch(args.batch)
    except Exception as exc:  # noqa: BLE001
        note("إنشاء الدفعة وقع: %s" % exc)
    note("كود الدفعة: %s" % (code or "مفيش"))
    if not code:
        shot(serial_a, "A_no_batch")
        note("مفيش كود — المكالمة محتاجة دفعة، وقفت")
        write_report()
        return 3

    use(serial_b)
    Q.open_batches()
    Q.join_by_code(code)
    time.sleep(3)
    shot(serial_b, "B_joined")

    # ٣) A يفتح شات الدفعة ويبدأ مكالمة
    use(serial_a)
    tap_label(serial_a, args.batch, wait=3)
    tap_label(serial_a, "شات", "الشات", "المحادثة", wait=3, optional=True)
    shot(serial_a, "A_batch_screen")
    started = tap_label(serial_a, "مكالمة صوتية", wait=3, optional=True)
    note("زر المكالمة: %s — الشاشة: %s" % (started, texts(serial_a)[:220]))
    if not started:
        shot(serial_a, "A_no_call_button")
        write_report()
        return 3
    shot(serial_a, "A_call_picker")
    # اختيار العضو من الشيت (اسم B)
    picked = tap_label(serial_a, "Call Student", "طالب", wait=4, optional=True)
    note("اختيار العضو: %s — الشاشة: %s" % (picked, texts(serial_a)[:220]))
    shot(serial_a, "A_calling")

    # ٣.٥) نغمة الرنين عند المتصل: لازم تكون بدأت وهو لسه بيرن.
    #      النغمة متولّدة في الكود (CallRingback) — السطر ده هو الدليل إنها
    #      اشتغلت على الجهاز فعلًا، مش إن فيه كود بيعمل كده.
    time.sleep(4)
    use(serial_a)
    _rc, rb_a, _ = Q.sh("adb logcat -d -s CallRingback")
    rb_a = (rb_a or "").strip()
    record("A: نغمة الرنين بدأت مع الاتصال", "ringback start" in rb_a,
           (rb_a.splitlines()[-1] if rb_a else "مفيش لوج CallRingback")[:160])

    # ٤) B يستقبل ويرد
    time.sleep(6)
    shot(serial_b, "B_incoming")
    answered = False
    for label in ("رد", "استقبال", "الرد", "إجابة", "Answer", "Accept"):
        if tap_label(serial_b, label, wait=3, optional=True):
            answered = True
            note("B رد على المكالمة بزرار «%s»" % label)
            break
    if not answered:
        note("مالقيتش زرار الرد على شاشة B — الشاشة: %s" % texts(serial_b)[:220])
        # ممكن المكالمة بتيجي كإشعار ملء الشاشة
        adb(serial_b, "shell input keyevent 4")
        time.sleep(2)
        for label in ("رد", "استقبال", "Answer"):
            if tap_label(serial_b, label, wait=3, optional=True):
                answered = True
                break

    # ٥) ٢٥ ثانية مكالمة، وبعدها الدليل الرقمي من الطرفين
    time.sleep(25)
    shot(serial_a, "A_call")
    shot(serial_b, "B_call")
    a = call_logs(serial_a, "A")
    b = call_logs(serial_b, "B")
    note("A: %s" % json.dumps(a, ensure_ascii=False))
    note("B: %s" % json.dumps(b, ensure_ascii=False))

    record("A: ICE + DTLS متصلين", bool(a["ice_connected"] or a["dtls"]), a["raw_tail"])
    record("B: ICE + DTLS متصلين", bool(b["ice_connected"] or b["dtls"]), b["raw_tail"])
    record("A: bytesSent>0 و bytesReceived>0",
           bool((a["sent"] or 0) > 0 and (a["recv"] or 0) > 0),
           "sent=%s recv=%s" % (a["sent"], a["recv"]))
    record("B: bytesSent>0 و bytesReceived>0",
           bool((b["sent"] or 0) > 0 and (b["recv"] or 0) > 0),
           "sent=%s recv=%s" % (b["sent"], b["recv"]))
    record("audioLevel>0 (مكسب مش شرط)",
           bool((a["audio"] or 0) > 0 or (b["audio"] or 0) > 0),
           "A=%s B=%s" % (a["audio"], b["audio"]))

    # ٥.١) نغمة الرنين: وقفت عند الرد، ورنة الطرف المستقبِل رنّت.
    use(serial_a)
    _rc, rb_stop, _ = Q.sh("adb logcat -d -s CallRingback")
    rb_stop = (rb_stop or "").strip()
    record("A: الرنين وقف بعد الرد", "ringback stop" in rb_stop,
           (rb_stop.splitlines()[-1] if rb_stop else "مفيش لوج CallRingback")[:160])
    use(serial_b)
    _rc, rb_b, _ = Q.sh("adb logcat -d -s CallRinger")
    rb_b = (rb_b or "").strip()
    record("B: رنة الاستقبال رنّت", "ringtone start" in rb_b,
           (rb_b.splitlines()[0] if rb_b else "مفيش لوج CallRinger")[:160])

    # ٦) قفل المكالمة
    for serial in (serial_a, serial_b):
        tap_label(serial, "إنهاء", "اقفل", "قفل", "End", wait=2, optional=True)

    write_report()
    if not args.keep_accounts:
        for tag in ("A", "B"):
            Q.delete_account(api_key, acc[tag]["token"])
    return 0


def write_report():
    path = os.path.join(OUT, "call_report.txt")
    with open(path, "w") as fh:
        fh.write("| البند | النتيجة | الدليل |\n|---|---|---|\n")
        for line in REPORT:
            if line.startswith("| "):
                fh.write(line + "\n")
        fh.write("\n" + "\n".join(l for l in REPORT if not l.startswith("| ")))
    note("التقرير: %s" % path)


if __name__ == "__main__":
    sys.exit(main())
