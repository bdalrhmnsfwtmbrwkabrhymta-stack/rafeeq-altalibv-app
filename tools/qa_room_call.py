#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
qa_room_call.py — مكالمة قاعة التحديات (mesh) بين إيموليتورين.

ليه: بند ٤ عند المستخدم «الصوت مش متواصل». القاعة بقت بتوصل الـmesh عبر
`/call/sr`، والدليل الوحيد الصادق إن الصوت بيعدّي هو أرقام WebRTC:
`bytesSent > 0` و`bytesReceived > 0` على **الاتنين**، مع `call_id` واحد مشترك.

الصوت نفسه مش بيتسمع في المحاكي (مالوش audio input في الـCI)، فالتقرير
بيفرّق بين:
  - مسار الإشارات: call_id مشترك + ICE متبادل + bytesSent طالع من الطرفين.
  - الصوت المسموع: بيتأكد على جهاز حقيقي في بناء التسليم.

التشغيل (بعد ما الإيموليتورين يقلعوا):
  python3 tools/qa_room_call.py --apk app/build/outputs/apk/debug/app-debug.apk --out qa-room-call
"""

import argparse
import os
import re
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import qa_batches as Q  # noqa: E402
import qa_call as C  # noqa: E402  — use/adb/devices/shot/tap_tag/log_text
import qa_login  # noqa: E402

OUT = "qa-room-call"
REPORT = []
# أي صف FAIL = الرن فاشل. قبل كده الرن رجع ٠ وهو فاشل، وده أخطر من الفشل
# نفسه لأنه بيخلينا نصدّق إننا جربنا.
FAILS = 0


def note(msg):
    line = "%s  %s" % (time.strftime("%H:%M:%S"), msg)
    print(line, flush=True)
    REPORT.append(line)


def record(title, ok, evidence):
    global FAILS
    if ok is False:
        FAILS += 1
    verdict = "PASS" if ok is True else ("FAIL" if ok is False else "غير مُختبر")
    REPORT.append("| %s | %s | %s |" % (title, verdict, str(evidence)[:400]))
    note("%s → %s (%s)" % (title, verdict, str(evidence)[:220]))


def screen_now(serial):
    C.use(serial)
    try:
        return (Q.screen_texts() or "").replace("\n", " | ")[:400]
    except Exception:  # noqa: BLE001
        return ""


def tap_node(nodes, n, serial, wait=2.0):
    """ضغطة حقيقية على مركز bounds بتاع العنصر.

    `Q.tap_point_of` بيرجّع نقطة بس — **مش بيدوس**. الكود القديم كان بينادي
    عليها وينسى النتيجة، فمفيش ضغطة بتحصل خالص. ده سبب «مالقيتش tag» في
    رن #17/#18.
    """
    pt = Q.tap_point_of(nodes, n)
    if not pt:
        return False
    C.use(serial)
    Q.sh("adb shell input tap %d %d" % (pt[0], pt[1]))
    time.sleep(wait)
    return True


def tap_text(serial, *labels, wait=2.0):
    C.use(serial)
    for label in labels:
        nodes = Q.dump_ui()
        n = Q.find(nodes, label)
        if n is not None and Q.is_real(n):
            return tap_node(nodes, n, serial, wait)
    return False


def account(serial, tag, stamp, apk, key):
    """حساب جديد + تسجيل دخول على الجهاز ده."""
    mail = "qa.roomcall.%s.%s@example.com" % (stamp, tag)
    pw = "QaRoomCall!%s" % stamp
    code, body = Q.sign_up(key, mail, pw)
    if code != 200:
        record("إنشاء حساب %s" % tag, False, "code=%s" % code)
        return None
    Q.seed_user_profile(key, body["idToken"], body["localId"], "Room %s" % tag,
                        "0100000009%s" % ("1" if tag == "A" else "2"),
                        "gen-lang-client-0819404609",
                        "ai-studio-android-rafeeqal-2a1cdf27-b344-4f10-b858-04c53610ba1d")
    C.use(serial)
    Q.sh("adb install -r %s" % apk, timeout=300)
    for perm in ("RECORD_AUDIO", "MODIFY_AUDIO_SETTINGS"):
        Q.sh("adb shell pm grant %s android.permission.%s" % (Q.PKG, perm))
    ok = qa_login.login_verified(mail, pw, note=note)
    record("دخول حساب %s" % tag, ok, "login_verified=%s" % ok)
    return {"email": mail, "pw": pw, "uid": body["localId"], "ok": ok}


def visible_tags(serial):
    C.use(serial)
    out = []
    for n in Q.dump_ui():
        res = n.get("res") or ""
        if res:
            out.append(res.split("/")[-1])
    return sorted(set(out))


def ensure_home(serial, tries=6):
    """بيوصل للرئيسية بعد الدخول.

    عيب حقيقي في التطبيق (اتشاف في لوج رن #17): بعد الدخول بيفضل واقف بين
    شيت تحديد الموقع وشيت إذن الإشعارات — «مارجعش للرئيسية». الهارنس بيحاول
    يقفلهم (لاحقًا/تخطي/بعدين) أو يضغط رجوع، وبيتحقق بظهور كارت القاعات.
    """
    C.use(serial)
    for _ in range(tries):
        nodes = Q.dump_ui()
        # البار السفلي بيبان دايمًا في الرئيسية، والكارت ممكن يكون تحت الشاشة
        # فمش دليل موثوق على إننا في الرئيسية.
        if Q.find(nodes, "الرئيسية") is not None and Q.find(nodes, "أفكار متعلم") is not None:
            return True
        for label in ("إغلاق", "لاحقًا", "لاحقا", "تخطي", "بعدين", "مش دلوقتي",
                      "ليس الآن", "تحديد الموقع الآن"):
            n = Q.find(nodes, label)
            if n is not None and Q.is_real(n):
                tap_node(nodes, n, serial, 2.0)
                break
        else:
            Q.back()
            time.sleep(1.5)
    nodes = Q.dump_ui()
    return Q.find(nodes, "الرئيسية") is not None and Q.find(nodes, "أفكار متعلم") is not None


def open_rooms_hub(serial):
    """بيفتح مدخل «قاعة التحديات» — والنجاح بيتقاس بظهور `btn_create_room`.

    النسخة القديمة كانت بترجع True بمجرد ما تدوس الكارت، فسجّلت PASS والـhub
    مش مفتوح، وبعدها `btn_create_room` ما اتلقاش. النجاح هنا = الشاشة نفسها.
    """
    C.use(serial)
    for attempt in range(10):
        nodes = Q.dump_ui()
        if Q.find_tag(nodes, "btn_create_room") is not None:
            return True
        card = Q.find_tag(nodes, "home_challenge_rooms_card")
        target = card if (card is not None and Q.is_real(card)) else Q.find(nodes, "قاعة التحديات")
        if target is not None and Q.is_real(target):
            pt = Q.tap_point_of(nodes, target)
            note("محاولة %d: دوسة على (%s,%s)" % (attempt + 1, pt[0] if pt else None, pt[1] if pt else None))
            if pt:
                tap_node(nodes, target, serial, 3.0)
            # استنى لحد ١٠ ثواني ظهور زر «اعمل قعدة»
            deadline = time.time() + 10
            while time.time() < deadline:
                if Q.find_tag(Q.dump_ui(), "btn_create_room") is not None:
                    return True
                time.sleep(1.0)
            continue
        Q.swipe(540, 1600, 540, 700, 300)
        time.sleep(1.2)
    note("شجرة الشاشة الأخيرة: %s" % visible_tags(serial))
    return Q.find_tag(Q.dump_ui(), "btn_create_room") is not None


def read_code_digits(serial):
    """كود القعدة من شاشة «القعدة جاهزة! ده الكود».

    الكود بيتعرض ٦ صناديق، كل واحد فيه Text برقم واحد. فبنلم أي رتل من ٦
    نصوص كل واحدة رقم واحد ورا بعض في الشجرة. الـregex القديم
    (`\b[A-Z0-9]{4,8}\b`) ما كانش بيلاقي حاجة أبدًا لأن الأرقام عقد منفصلة
    ومفصولة بـ« | » في نص الشاشة.
    """
    C.use(serial)
    run = []
    for n in Q.dump_ui():
        t = (n.get("text") or "").strip()
        if re.fullmatch(r"\d", t):
            run.append(t)
            if len(run) == 6:
                return "".join(run)
        else:
            run = []
    return None


def create_room(serial, stamp):
    """A: معالج الإنشاء (٤ خطوات) → كود القعدة → دخول.

    المعالج: ١ القعدة (اسم + مادة) ← ٢ الصحاب (عدد الكراسي) ← ٣ شخصيتك ←
    ٤ الكود. النسخة القديمة كانت بتدوس «التالي» مرتين على التوالي وتقف في
    خطوة ٢ لأن `seats` افتراضيًا ٠ و«التالي» مقفول لحد ما تختار كرسي. ده سبب
    «القعدة اتعملت → FAIL» في رن #19.
    """
    C.use(serial)
    if not C.tap_tag(serial, "btn_create_room", wait=3.0):
        return None

    # ---- خطوة ١ من ٤: القعدة ----
    nodes = Q.dump_ui()
    node = Q.find_tag(nodes, "input_room_name")
    if node is None:
        note("خطوة ١: مفيش input_room_name — الشاشة: %s" % screen_now(serial))
        return None
    tap_node(nodes, node, serial, 1.0)
    Q.type_text("QA Room %s" % stamp)
    time.sleep(1.0)
    note("خطوة ١: %s" % screen_now(serial))
    tap_text(serial, "التالي", wait=2.5)

    # ---- خطوة ٢ من ٤: الصحاب — لازم كرسي قبل «التالي» ----
    note("خطوة ٢: %s" % screen_now(serial))
    picked = False
    nodes = Q.dump_ui()
    seat = Q.find_tag(nodes, "seat_2")
    if seat is not None and Q.is_real(seat):
        picked = tap_node(nodes, seat, serial, 1.5)
    if not picked:
        picked = tap_text(serial, "2", wait=1.5)
    note("اختيار الكراسي: %s · الشاشة: %s" % (picked, screen_now(serial)))
    tap_text(serial, "التالي", wait=2.5)

    # ---- خطوة ٣ من ٤: شخصيتك — «احفظ شخصيتي» بينشئ القعدة على السيرفر ----
    note("خطوة ٣: %s" % screen_now(serial))
    tap_text(serial, "احفظ شخصيتي", wait=9.0)

    # ---- خطوة ٤ من ٤: الكود ----
    note("خطوة ٤: %s" % screen_now(serial))
    code = read_code_digits(serial)
    note("الكود من الشاشة: %s" % code)
    tap_text(serial, "ادخل القعدة", wait=8.0)

    # تأكيد من جوه القعدة: كبسولة «ادعي صحابك · CODE»
    C.use(serial)
    for n in Q.dump_ui():
        t = (n.get("text") or "")
        if "ادعي صحابك" in t:
            mm = re.search(r"·\s*([A-Za-z0-9]{4,8})", t)
            if mm:
                note("الكود من كبسولة القعدة: %s" % mm.group(1))
                return mm.group(1)
    return code


def find_join_edit(nodes):
    """خانة الكود جوه شيت «ادخل بكود».

    الشيت `Dialog` بتاع Compose — نافذة منفصلة عن نافذة التطبيق، و
    `testTagsAsResourceId` متظبّط على نافذة التطبيق بس، فـ`input_join_code`
    و`btn_join_confirm` مش بيظهروا في `uiautomator dump` خالص. ده سبب فشل
    «B: انضم للقاعة» في رن #20: `find_tag` رجّع None والهارنس خرج من غير ما
    يكتب الكود ولا يدوس «دخول». نفس اللي عالجناه في `qa_feed_post.py`.
    """
    for n in nodes:
        if "edittext" in (n.get("cls") or "").lower() and Q.is_real(n):
            return n
    return Q.find(nodes, "كود القعدة")


def join_room(serial, code):
    """B: انضمام بالكود → دخول القاعة."""
    C.use(serial)
    if not C.tap_tag(serial, "btn_join_room", wait=3.0):
        tap_text(serial, "انضم بكود", "عندي كود", wait=3.0)
    nodes = Q.dump_ui()
    node = Q.find_tag(nodes, "input_join_code") or find_join_edit(nodes)
    if node is None:
        note("شيت «ادخل بكود»: مفيش EditText ولا input_join_code — الشاشة: %s" % screen_now(serial))
        return False
    tap_node(nodes, node, serial, 1.0)
    Q.type_text(code)
    time.sleep(1.2)
    note("بعد كتابة الكود: %s" % screen_now(serial))
    sent = C.tap_tag(serial, "btn_join_confirm", wait=4.0) or tap_text(serial, "دخول", wait=4.0)
    note("دوسة «دخول»: %s · الشاشة: %s" % (sent, screen_now(serial)))
    # لو الشيت لسه مفتوح، دوس «دخول» تاني — مش بنضغط رجوع عشان ما نقفلش الشيت.
    if Q.find(Q.dump_ui(), "كود القعدة") is not None:
        note("الشيت لسه مفتوح بعد الدوسة الأولى — محاولة تانية")
        tap_text(serial, "دخول", wait=4.0)
    return tap_text(serial, "ادخل القعدة", wait=8.0)


def mesh_lines(serial):
    """سطور MeshStats/RoomCall من لوج الجهاز."""
    C.use(serial)
    _rc, out, _ = Q.sh("adb logcat -d -v time -t 4000")
    keep = []
    for line in (out or "").splitlines():
        if "MeshStats" in line or "RoomCall" in line:
            keep.append(line.strip())
    return keep


def ice_counts(lines, serial_tag):
    """عدد مرشّحي ICE الطالعين والداخلين على الجهاز ده."""
    out_ = sum(1 for l in lines if "ice-out" in l)
    in_ = sum(1 for l in lines if "ice-in" in l)
    note("%s: ICE out=%d in=%d" % (serial_tag, out_, in_))
    return out_, in_


def parse_mesh(lines):
    """آخر قراءة لكل peer: (call_id, {peer: (sent, recv)})"""
    call_id = None
    peers = {}
    for line in lines:
        m = re.search(r"مكالمة قاعة (\d+)|call_id=(\d+)|فيه مكالمة شغالة \((\d+)\)", line)
        if m:
            call_id = next((g for g in m.groups() if g), call_id)
        p = re.search(r"peer=(\S+) sent=(-?\d+) recv=(-?\d+)", line)
        if p:
            peers[p.group(1)] = (int(p.group(2)), int(p.group(3)))
    return call_id, peers


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--apk", default="app/build/outputs/apk/debug/app-debug.apk")
    ap.add_argument("--out", default="qa-room-call")
    ap.add_argument("--repo", default=".")
    args = ap.parse_args()

    global OUT
    OUT = args.out
    os.makedirs(OUT, exist_ok=True)
    Q.OUT = OUT
    Q.REPORT = REPORT
    C.OUT = OUT
    C.REPORT = REPORT

    serials = C.devices()
    note("الأجهزة: %s" % serials)
    if len(serials) < 2:
        record("إيموليتورين شغالين", False, "لقيت %d بس" % len(serials))
        write_report()
        return 2
    a, b = serials[0], serials[1]

    key = Q.load_api_key(args.repo)
    if not key:
        record("مفتاح Firebase", False, "google-services.json مش موجود")
        write_report()
        return 2
    stamp = time.strftime("%H%M%S")

    for serial in (a, b):
        C.use(serial)
        Q.sh("adb logcat -c")

    acc_a = account(a, "A", stamp, args.apk, key)
    acc_b = account(b, "B", stamp, args.apk, key)
    if not acc_a or not acc_b or not acc_a["ok"] or not acc_b["ok"]:
        write_report()
        return 2

    # ---- A يعمل القاعة ----
    home_a = ensure_home(a)
    record("A: وصل للرئيسية", home_a, "الشاشة: %s" % screen_now(a))
    hub_a = open_rooms_hub(a)
    record("A: مدخل قاعة التحديات", hub_a, "الشاشة: %s" % screen_now(a))
    if hub_a:
        code = create_room(a, stamp)
    else:
        note("tags الظاهرة على شاشة A: %s" % visible_tags(a))
        note("الشاشة: %s" % screen_now(a))
        code = None
    record("A: القعدة اتعملت", bool(code), "كود القعدة: %s · الشاشة: %s" % (code, screen_now(a)))
    if not code:
        write_report()
        return 2
    C.shot(a, "01_room_owner")

    # ---- B ينضم ----
    home_b = ensure_home(b)
    record("B: وصل للرئيسية", home_b, "الشاشة: %s" % screen_now(b))
    hub_b = open_rooms_hub(b)
    record("B: مدخل قاعة التحديات", hub_b, "الشاشة: %s" % screen_now(b))
    joined = join_room(b, code) if hub_b else False
    record("B: انضم للقاعة", joined, "الشاشة: %s" % screen_now(b))
    C.shot(b, "02_room_guest")

    # ---- نسيب الـmesh يشتغل ----
    note("بستنى ٣٥ ثانية عشان الـmesh يفتح الاتصالات ويبعت ميديا")
    time.sleep(35)

    la = mesh_lines(a)
    lb = mesh_lines(b)
    ca, pa = parse_mesh(la)
    cb, pb = parse_mesh(lb)
    note("A: call_id=%s peers=%s" % (ca, pa))
    note("B: call_id=%s peers=%s" % (cb, pb))

    record("call_id واحد على الاتنين", bool(ca) and ca == cb, "A=%s B=%s" % (ca, cb))
    sent_a = any(s > 0 for s, _ in pa.values())
    recv_a = any(r > 0 for _, r in pa.values())
    sent_b = any(s > 0 for s, _ in pb.values())
    recv_b = any(r > 0 for _, r in pb.values())
    record("A بيبعت (bytesSent > 0)", sent_a if pa else False, "peers=%s" % pa)
    record("A بيستقبل (bytesReceived > 0)", recv_a if pa else False, "peers=%s" % pa)
    record("B بيبعت (bytesSent > 0)", sent_b if pb else False, "peers=%s" % pb)
    record("B بيستقبل (bytesReceived > 0)", recv_b if pb else False, "peers=%s" % pb)

    with open(os.path.join(OUT, "A.log"), "w", encoding="utf-8") as fh:
        fh.write("\n".join(la))
    with open(os.path.join(OUT, "B.log"), "w", encoding="utf-8") as fh:
        fh.write("\n".join(lb))

    ice_a = ice_counts(la, "A")
    ice_b = ice_counts(lb, "B")
    record("مرشّحي ICE (طالع/داخل)", bool(ice_a[0] and ice_b[0]),
           "A out=%d in=%d · B out=%d in=%d" % (ice_a[0], ice_a[1], ice_b[0], ice_b[1]))

    record("الصوت نفسه مسموع", None,
           "المحاكي مالوش audio input — الدليل هنا على مستوى المسار (bytesSent/Received)")

    record("حسابات الاختبار", None,
           "A=%s · B=%s (بيتمسحوا في الآخر)" % (acc_a["email"], acc_b["email"]))
    write_report()

    # تنضيف: مسح الحسابين عشان ما يفضلوش في قاعدة المستخدمين
    for tag, acc in (("A", acc_a), ("B", acc_b)):
        try:
            c, _ = Q.sign_in(key, acc["email"], acc["pw"])
            if c == 200:
                rc_del, _ = Q.delete_account(key, _["idToken"])
                note("مسح حساب %s: rc=%s" % (tag, rc_del))
        except Exception as exc:  # noqa: BLE001
            note("مسح حساب %s فشل: %s" % (tag, exc))

    if FAILS:
        note("الرن فاشل: %d صف FAIL" % FAILS)
        return 1
    ok = sent_a and recv_a and sent_b and recv_b
    if not ok:
        note("الأرقام مش مكتملة في الاتجاهين — مسار أحادي أو مش قياس")
        return 1
    return 0


def write_report():
    path = os.path.join(OUT, "room_call_report.txt")
    with open(path, "w", encoding="utf-8") as fh:
        fh.write("| البند | النتيجة | الدليل |\n|---|---|---|\n")
        for line in REPORT:
            if line.startswith("| "):
                fh.write(line + "\n")
    print("\n".join(l for l in REPORT if l.startswith("| ")))


if __name__ == "__main__":
    sys.exit(main())
