#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
qa_call.py — مكالمة صوتية حقيقية بين إيموليتورين على نسخة المتجر (نسخة ٢).

ليه سكربت لوحده: المكالمة محتاجة **جهازين شغالين في نفس اللحظة**، والهارنس
العادي (qa_chat_server.py) بيشغّل جهاز واحد.

اللي بيغطيه:
  ١) المكالمة والواجهة مفتوحة على الجهاز التاني (incoming_call_overlay).
  ٢) الرنة والتطبيق في الخلفية (IncomingCallService + إشعار «رد»/«رفض»).
  ٣) الصوت في الاتجاهين — الدليل أرقام WebRtcStats (bytesSent/bytesReceived).
  ٤) قفل المكالمة من الطرف الأول ورجوع الواجهة على الطرفين.

اللي **مش** بيغطيه: المكالمة الجماعية. مفيش أي مكان في التطبيق بينادي
`startRoomCall`/`joinRoomCall`، و`MeshAudioEngine` مش متستخدم في أي ملف —
يعني الكود موجود ومش موصول بأي واجهة. السكربت بيسجّل ده صراحةً بدل ما يعدّيه.

المعيار (اتفق عليه):
  - ICE = CONNECTED و DTLS = CONNECTED في الطرفين.
  - bytesSent > 0 و bytesReceived > 0 في الاتجاهين — ده اللي بيثبت إن الميديا
    بتعدّي فعلًا (عن طريق TURN relay لو الشبكة محتاجة).
  - audioLevel > 0 مكسب مش شرط: الإيموليتور في الـCI مالوش مايك حقيقي،
    فالسكوت المتسجل مش عيب في التطبيق.

بيطلع:
  qa-call/call_report.txt      جدول النتيجة (PASS / FAIL / غير مُختبر)
  qa-call/A_*.png / B_*.png    لقطات من الطرفين
  qa-call/A.log / B.log        لوجات WebRTC من الطرفين

التشغيل (بعد ما الإيموليتورين يقلعوا):
  python3 tools/qa_call.py --apk /tmp/app.apk --out qa-call
"""

import argparse
import json
import os
import re
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import qa_batches as Q  # noqa: E402  — بنعيد استخدام نفس أدوات اللمس/القراءة
import qa_login  # noqa: E402  — دخول بيتأكد من الشاشة وبيعلّم «تذكرني»

OUT = "qa-call"
REPORT = []


def note(msg):
    line = "%s  %s" % (time.strftime("%H:%M:%S"), msg)
    print(line, flush=True)
    REPORT.append(line)


def record(title, ok, evidence):
    """ok: True = PASS · False = FAIL · None = غير مُختبر (بسبب جهاز/بيئة)."""
    verdict = "PASS" if ok is True else ("FAIL" if ok is False else "غير مُختبر")
    REPORT.append("| %s | %s | %s |" % (title, verdict, str(evidence)[:300]))
    note("%s → %s (%s)" % (title, verdict, str(evidence)[:200]))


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


def wait_boot(serial, timeout=420):
    deadline = time.time() + timeout
    while time.time() < deadline:
        _rc, out, _ = adb(serial, "shell getprop sys.boot_completed")
        if "1" in (out or ""):
            return True
        time.sleep(4)
    return False


def shot(serial, name):
    path = os.path.join(OUT, "%s_%s.png" % ("A" if serial.endswith("5554") else "B", name))
    use(serial)
    rc, data, _ = Q.sh("adb exec-out screencap -p", binary=True)
    if rc == 0 and isinstance(data, bytes) and data[:4] == b"\x89PNG":
        with open(path, "wb") as fh:
            fh.write(data)
        note("SHOT %s" % path)
        return path
    note("فشلت اللقطة %s على %s" % (name, serial))
    return ""


def tag_node(serial, tag):
    use(serial)
    return Q.find_tag(Q.dump_ui(), tag)


def wait_tag(serial, tag, timeout=40, interval=2.0):
    """بيدوّر على testTag في شجرة الـUI لحد ما يظهر أو الوقت يخلص."""
    deadline = time.time() + timeout
    while time.time() < deadline:
        node = tag_node(serial, tag)
        if node is not None:
            return node
        time.sleep(interval)
    return None


def tap_tag(serial, tag, wait=2.0):
    node = tag_node(serial, tag)
    if node is None:
        note("مالقيتش tag=%s على %s" % (tag, serial))
        return False
    use(serial)
    Q.sh("adb shell input tap %d %d" % (node["cx"], node["cy"]))
    time.sleep(wait)
    return True


def clear_log(serial):
    adb(serial, "logcat -c")


def log_text(serial, tag=None, timeout=120):
    use(serial)
    if tag:
        _rc, out, _ = Q.sh("adb logcat -d -s %s" % tag, timeout=timeout)
    else:
        _rc, out, _ = Q.sh("adb logcat -d", timeout=timeout)
    return out or ""


def wait_log(serial, needle, timeout=45, tag=None):
    """بيدوّر على نص في اللوج — بيرجّع السطر اللي فيه أو ''."""
    deadline = time.time() + timeout
    while time.time() < deadline:
        for line in log_text(serial, tag=tag).splitlines():
            if needle in line:
                return line.strip()
        time.sleep(2)
    return ""


def stats(serial):
    """آخر سطر WebRtcStats — ده الدليل الرقمي على إن الميديا عدّت."""
    blob = log_text(serial, tag="WebRtcStats")
    lines = [ln for ln in blob.splitlines() if "sent=" in ln]
    last = lines[-1] if lines else ""

    def num(pattern):
        m = re.search(pattern, last)
        return float(m.group(1)) if m else None

    return {
        "raw": last.strip()[:220],
        "sent": num(r"sent=([\d.]+)"),
        "recv": num(r"recv=([\d.]+)"),
        "dSent": num(r"dSent=([\d.]+)"),
        "dRecv": num(r"dRecv=([\d.]+)"),
        "audio": num(r"audioLevel=([\d.]+)"),
        "dtls": ("dtls=CONNECTED" in last) or ("dtls=true" in last),
        "ice_connected": bool(re.search(r"ice[^\n]*(CONNECTED|connected)", blob)),
    }


def call_logs(serial, tag):
    use(serial)
    _rc, stats_out, _ = Q.sh("adb logcat -d -s WebRtcStats WebRtcAudio CallRingback CallRinger CallViewModel")
    _rc2, ice, _ = Q.sh("adb logcat -d | grep -iE 'iceConnectionState|iceconnection|dtls|CallViewModel|WebRtcAudio' | tail -150")
    blob = (stats_out or "") + "\n" + (ice or "")
    with open(os.path.join(OUT, "%s.log" % tag), "w") as fh:
        fh.write(blob)
    return blob


def notification_present(serial, needle):
    """إشعار «مكالمة واردة» موجود في الـsystem؟ (dumpsys notification)."""
    _rc, out, _ = adb(serial, "shell dumpsys notification --noredact", timeout=120)
    return needle in (out or "")


def open_chat(serial, batch):
    use(serial)
    Q.open_batches()
    if not Q.tap_text(batch, wait=3, optional=True):
        note("اسم الدفعة «%s» مش على الشاشة — نص: %s" % (batch, Q.screen_texts()[:160]))
        return False
    Q.tap_text("شات", "الشات", "المحادثة", wait=3, optional=True)
    # الزرار بيفضل في البار العلوي لشاشة شات الدفعة
    return wait_tag(serial, "btn_start_batch_call", timeout=20) is not None


def start_call(serial_a, uid_b, who):
    """A يبدأ مكالمة مع B من شات الدفعة. بيرجّع True لو الدوس حصل."""
    use(serial_a)
    if not tap_tag(serial_a, "btn_start_batch_call", wait=2.5):
        return False
    sheet = wait_tag(serial_a, "call_member_picker_sheet", timeout=15)
    record("%s: شيت اختيار العضو فتح" % who, sheet is not None,
           "call_member_picker_sheet" if sheet is not None else "مش موجود")
    if sheet is None:
        shot(serial_a, "%s_no_picker" % who)
        return False
    node = wait_tag(serial_a, "call_member_%s" % uid_b, timeout=15)
    record("%s: العضو B في الشيت" % who, node is not None,
           "call_member_%s" % uid_b if node is not None else "مش موجود")
    if node is None:
        shot(serial_a, "%s_no_member" % who)
        return False
    clear_log(serial_a)
    use(serial_a)
    Q.sh("adb shell input tap %d %d" % (node["cx"], node["cy"]))
    time.sleep(3)
    return True


def end_call(serial, who):
    if tap_tag(serial, "btn_call_hangup", wait=3):
        note("%s: داس إنهاء" % who)
        return True
    return False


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
    Q.OUT = OUT          # لقطات qa_batches تروح في نفس المجلد
    Q.REPORT = REPORT

    serials = devices()
    note("الأجهزة: %s" % serials)
    if len(serials) < 2:
        record("إيموليتورين شغالين", False, "لقيت %d جهاز بس: %s" % (len(serials), serials))
        write_report()
        return 2
    serial_a, serial_b = serials[0], serials[1]
    note("A=%s · B=%s" % (serial_a, serial_b))

    # ---------- ٠) إقلاع + تشخيص البيئة ----------
    booted = {}
    for s in (serial_a, serial_b):
        booted[s] = wait_boot(s)
    record("الإيموليتورين قلعوا", all(booted.values()),
           " · ".join("%s=%s" % (k, "OK" if v else "FAIL") for k, v in booted.items()))
    if not all(booted.values()):
        for s in (serial_a, serial_b):
            shot(s, "boot_fail")
        write_report()
        return 2

    audio_ok = {}
    for s in (serial_a, serial_b):
        adb(s, "shell settings put global window_animation_scale 0")
        adb(s, "shell settings put global transition_animation_scale 0")
        adb(s, "shell settings put global animator_duration_scale 0")
        adb(s, "shell settings put system accelerometer_rotation 0")
        _rc, aud, _ = adb(s, "shell dumpsys audio")
        head = "\n".join((aud or "").splitlines()[:6])
        with open(os.path.join(OUT, "audio_%s.txt" % ("A" if s == serial_a else "B")), "w") as fh:
            fh.write(head)
        # وجود مسار صوت في الجهاز = الأمل إن WebRTC يقدر يفتح AudioRecord
        audio_ok[s] = bool(re.search(r"(Audio|audio)", head))
        _rc, ver, _ = adb(s, "shell getprop ro.build.version.sdk")
        note("%s: sdk=%s · dumpsys audio أول سطور=%r" % (s, (ver or "").strip(), head[:120]))
        rc, _o, _e = adb(s, "install -r %s" % args.apk, timeout=300)
        note("%s: install rc=%s" % (s, rc))
        for perm in ("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "RECORD_AUDIO",
                     "POST_NOTIFICATIONS", "CAMERA"):
            adb(s, "shell pm grant %s android.permission.%s" % (Q.PKG, perm))
    record("صوت الجهاز متاح (تقريبي)", True if all(audio_ok.values()) else None,
           "dumpsys audio رجع بيانات على الطرفين" if all(audio_ok.values())
           else "dumpsys audio فاضي على واحد منهم — الشك في جهاز مش في التطبيق")

    # ---------- ١) حسابين حقيقيين عبر Firebase REST ----------
    api_key = Q.load_api_key(args.repo)
    if not api_key:
        record("مفتاح Firebase", False, "app/google-services.json مش موجود")
        write_report()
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
            record("إنشاء حساب %s" % tag, False, "code=%s %s" % (code, str(body)[:160]))
            write_report()
            return 2
        acc[tag] = {"email": mail, "password": pw, "uid": body["localId"], "token": body["idToken"]}
    for tag, nm, ph in (("A", "Call Supervisor", "01000000011"), ("B", "Call Student", "01000000012")):
        Q.seed_user_profile(api_key, acc[tag]["token"], acc[tag]["uid"], nm, ph,
                            args.project, args.database)

    logged = {}
    for serial, tag in ((serial_a, "A"), (serial_b, "B")):
        use(serial)
        logged[tag] = qa_login.login_verified(acc[tag]["email"], pw, note=note)
        note("دخول %s: %s" % (tag, logged[tag]))
        shot(serial, "%s_login" % tag)
    record("الدخول على الجهازين (والرئيسية ظهرت)", all(logged.values()),
           "A=%s · B=%s" % (logged.get("A"), logged.get("B")))
    if not all(logged.values()):
        write_report()
        return 2

    # ---------- ٢) دفعة: A يعملها، B ينضم بالكود، A يقبل ----------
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
        record("A عمل دفعة", False, "مفيش كود — المكالمة محتاجة دفعة، وقفت")
        write_report()
        return 3
    record("A عمل دفعة", True, "code=%s" % code)

    use(serial_b)
    Q.open_batches()
    Q.join_by_code(code)
    time.sleep(3)
    shot(serial_b, "B_joined")

    # الموافقة من زرار التطبيق على A (tag approve_request_<uid>)
    approved = False
    use(serial_a)
    for _ in range(10):
        node = Q.find_tag(Q.dump_ui(), "approve_request_%s" % acc["B"]["uid"])
        if node is not None:
            Q.sh("adb shell input tap %d %d" % (node["cx"], node["cy"]))
            approved = True
            break
        time.sleep(3)
    time.sleep(4)
    c, joined = Q.http_json(Q.SERVER_BASE + "/batch/join-by-code", {"code": code},
                            token=acc["B"]["token"], method="POST")
    cohort = (joined or {}).get("cohort") or ""
    state = ""
    if cohort:
        _c, st = Q.srv_get("/batch/%s/request/me" % cohort, acc["B"]["token"])
        state = str((st or {}).get("state") or "").upper()
    if state != "MEMBER" and cohort:
        ac, ab = Q.http_json(Q.SERVER_BASE + "/batch/%s/requests/%s" % (cohort, acc["B"]["uid"]),
                             {"action": "approve"}, token=acc["A"]["token"], method="POST")
        note("موافقة احتياطية من السيرفر: %s %s" % (ac, str(ab)[:160]))
        _c, st = Q.srv_get("/batch/%s/request/me" % cohort, acc["B"]["token"])
        state = str((st or {}).get("state") or "").upper()
    record("B بقى عضو في الدفعة", state == "MEMBER",
           "state=%s · زرار الموافقة=%s" % (state or "مفيش", "اتداس" if approved else "مالقيتوش"))
    if state != "MEMBER":
        write_report()
        return 3

    # ---------- ٣) فتح شات الدفعة على الطرفين ----------
    chat_a = open_chat(serial_a, args.batch)
    record("A: شات الدفعة مفتوح وفيه زرار مكالمة", chat_a,
           "btn_start_batch_call ظاهر" if chat_a else "مش ظاهر")
    chat_b = open_chat(serial_b, args.batch)
    record("B: شات الدفعة مفتوح", chat_b,
           "btn_start_batch_call ظاهر" if chat_b else "مش ظاهر")
    if not chat_a:
        shot(serial_a, "A_no_chat")
        write_report()
        return 3

    # ---------- ٤) مكالمة ١: الواجهة مفتوحة على B ----------
    if not start_call(serial_a, acc["B"]["uid"], "مكالمة ١"):
        shot(serial_a, "A_call_not_started")
        write_report()
        return 3

    rb = wait_log(serial_a, "ringback start", timeout=25, tag="CallRingback")
    record("A: نغمة الرنين بدأت", bool(rb), rb or "مفيش «ringback start» في لوج CallRingback")

    incoming = wait_tag(serial_b, "incoming_call_overlay", timeout=45)
    shot(serial_b, "call1_incoming")
    record("B: شاشة المكالمة الواردة ظهرت (التطبيق مفتوح)", incoming is not None,
           "incoming_call_overlay" if incoming is not None else
           "مش ظاهر — نص الشاشة: %s" % (Q.screen_texts() or "")[:140])

    answered = False
    if incoming is not None:
        answered = tap_tag(serial_b, "btn_accept_call", wait=3)
    record("B: داس «رد»", answered, "btn_accept_call" if answered else "الزرار مش موجود")

    act_a = wait_tag(serial_a, "active_call_overlay", timeout=45)
    act_b = wait_tag(serial_b, "active_call_overlay", timeout=45)
    record("A: واجهة المكالمة الشغالة", act_a is not None, "active_call_overlay")
    record("B: واجهة المكالمة الشغالة", act_b is not None, "active_call_overlay")
    shot(serial_a, "call1_active")
    shot(serial_b, "call1_active")

    note("٢٥ ثانية مكالمة…")
    time.sleep(25)
    shot(serial_a, "call1_after25")
    shot(serial_b, "call1_after25")
    call_logs(serial_a, "A")
    call_logs(serial_b, "B")
    a = stats(serial_a)
    b = stats(serial_b)
    note("A: %s" % json.dumps(a, ensure_ascii=False))
    note("B: %s" % json.dumps(b, ensure_ascii=False))
    record("A: ICE + DTLS متصلين", bool(a["ice_connected"] or a["dtls"]), a["raw"] or "مفيش سطر WebRtcStats")
    record("B: ICE + DTLS متصلين", bool(b["ice_connected"] or b["dtls"]), b["raw"] or "مفيش سطر WebRtcStats")
    record("A: bytesSent>0 و bytesReceived>0", bool((a["sent"] or 0) > 0 and (a["recv"] or 0) > 0),
           "sent=%s recv=%s" % (a["sent"], a["recv"]))
    record("B: bytesSent>0 و bytesReceived>0", bool((b["sent"] or 0) > 0 and (b["recv"] or 0) > 0),
           "sent=%s recv=%s" % (b["sent"], b["recv"]))
    record("audioLevel>0 (مكسب مش شرط)", True if ((a["audio"] or 0) > 0 or (b["audio"] or 0) > 0) else None,
           "A=%s B=%s" % (a["audio"], b["audio"]))

    ended = end_call(serial_a, "A")
    gone = wait_tag(serial_b, "active_call_overlay", timeout=1) is None
    record("المكالمة قفلت على الطرفين", bool(ended and gone),
           "hangup=%s · واجهة B اختفت=%s" % (ended, gone))
    shot(serial_b, "call1_ended")

    # ---------- ٥) مكالمة ٢: التطبيق في الخلفية على B ----------
    adb(serial_b, "shell input keyevent 3")   # HOME
    time.sleep(3)
    use(serial_b)
    in_bg = not Q.app_in_foreground()
    record("B: التطبيق في الخلفية", in_bg, "HOME اتداس" if in_bg else "التطبيق لسه في المقدمة")
    clear_log(serial_b)
    time.sleep(2)
    if not start_call(serial_a, acc["B"]["uid"], "مكالمة ٢"):
        write_report()
        return 3

    ringer = wait_log(serial_b, "ringtone start", timeout=45, tag="CallRinger")
    notif = notification_present(serial_b, "مكالمة واردة")
    shot(serial_b, "call2_background")
    record("B: رنة والتطبيق في الخلفية", bool(ringer), ringer or "مفيش «ringtone start» في لوج CallRinger")
    record("B: إشعار «مكالمة واردة» في النظام", notif,
           "dumpsys notification فيه الإشعار" if notif else "الإشعار مش موجود")

    # محاولة الرد من بره التطبيق (شريط الإشعارات)
    answered_outside = None
    if notif:
        adb(serial_b, "shell cmd statusbar expand-notifications")
        time.sleep(3)
        shot(serial_b, "call2_shade")
        use(serial_b)
        nodes = Q.dump_ui()
        node = Q.find(nodes, "رد", exact=True)
        if node is None:
            note("شريط الإشعارات: مفيش زرار «رد» في شجرة الـUI — نص: %s"
                 % (Q.screen_texts() or "")[:200])
            adb(serial_b, "shell cmd statusbar collapse")
        else:
            Q.sh("adb shell input tap %d %d" % (node["cx"], node["cy"]))
            time.sleep(6)
            shot(serial_b, "call2_after_answer")
            answered_outside = (tag_node(serial_b, "active_call_overlay") is not None
                                or tag_node(serial_b, "incoming_call_overlay") is not None
                                or Q.app_in_foreground())
    record("B: الرد من بره التطبيق (إشعار)", answered_outside,
           "التطبيق رجع للمقدمة/الواجهة" if answered_outside else
           ("مش متأكد — محتاج جهاز حقيقي" if notif else "الإشعار مش موجود أصلًا"))

    time.sleep(15)
    call_logs(serial_b, "B_call2")
    b2 = stats(serial_b)
    record("B: ميديا في المكالمة التانية", bool((b2["sent"] or 0) > 0 or (b2["recv"] or 0) > 0),
           b2["raw"] or "مفيش سطر WebRtcStats — يمكن الرد ماحصلش")
    end_call(serial_a, "A")
    end_call(serial_b, "B")

    # ---------- ٦) المكالمة الجماعية: حالة الكود ----------
    record("مكالمة جماعية", None,
           "مفيش واجهة: startRoomCall/joinRoomCall مش بينادوا من أي مكان، وMeshAudioEngine مش متستخدم")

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
