#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
qa_chat.py — شات دفعة حقيقي بين إيميوليترين: نص + صورة + صوت + ملف.

المعيار: الرسالة لازم توصل للطرف التاني **بنوعها**، مش نص بس.
لكل نوع: A يبعته، B يستقبله، ولقطة من شاشة B + فحص نص الشاشة.

التشغيل (بعد ما الإيموليترين يقلعوا):
  python3 tools/qa_chat.py --apk app/build/outputs/apk/store/app-store.apk --out qa-chat
"""

import argparse
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import qa_batches as Q  # noqa: E402
import qa_call as C  # noqa: E402

OUT = "qa-chat"
REPORT = []
A = ""
B = ""


def note(msg):
    line = "%s  %s" % (time.strftime("%H:%M:%S"), msg)
    print(line, flush=True)
    REPORT.append(line)


def record(item, ok, evidence):
    REPORT.append("| %s | %s | %s |" % (item, "PASS" if ok else "FAIL", evidence))
    note("%s → %s (%s)" % (item, "PASS" if ok else "FAIL", evidence))


def tap_tag_or_text(serial, tag, *labels, wait=2.0):
    C.use(serial)
    node = Q.find_tag(Q.dump_ui(), tag)
    if node is not None:
        Q.sh("adb shell input tap %d %d" % (node["cx"], node["cy"]))
        time.sleep(wait)
        return True
    for label in labels:
        if Q.find(Q.dump_ui(), label) is not None:
            return C.tap_label(serial, label, wait=wait, optional=True)
    return False


def open_chat(serial, batch_name):
    C.use(serial)
    Q.open_batches()
    time.sleep(2)
    if not C.tap_label(serial, batch_name, wait=3, optional=True):
        return False
    C.tap_label(serial, "شات", "الشات", "المحادثة", wait=3, optional=True)
    time.sleep(2)
    return True


def type_and_send(serial, text):
    C.use(serial)
    node = Q.find_tag(Q.dump_ui(), "cloud_chat_message_input")
    if node is None:
        node = Q.find(Q.dump_ui(), "اكتب رسالة")
    if node is None:
        note("خانة الكتابة مش ظاهرة")
        return False
    Q.sh("adb shell input tap %d %d" % (node["cx"], node["cy"]))
    time.sleep(0.8)
    Q.type_text(text)
    time.sleep(0.6)
    if not tap_tag_or_text(serial, "cloud_chat_send_btn", "إرسال", wait=3):
        note("زرار الإرسال مش موجود")
        return False
    return True


def b_sees(marker, tries=6):
    """B يشوف النص marker في الشات (بعد poll)."""
    for _ in range(tries):
        C.use(B)
        txt = C.texts(B)
        if marker in txt:
            return True
        time.sleep(3)
    return False


def main():
    global A, B
    ap = argparse.ArgumentParser()
    ap.add_argument("--apk", default="app/build/outputs/apk/store/app-store.apk")
    ap.add_argument("--out", default="qa-chat")
    ap.add_argument("--repo", default=".")
    ap.add_argument("--project", default="gen-lang-client-0819404609")
    ap.add_argument("--database",
                    default="ai-studio-android-rafeeqal-2a1cdf27-b344-4f10-b858-04c53610ba1d")
    ap.add_argument("--batch", default="QA Chat")
    args = ap.parse_args()

    global OUT
    OUT = args.out
    os.makedirs(OUT, exist_ok=True)

    serials = C.devices()
    note("الأجهزة: %s" % serials)
    if len(serials) < 2:
        note("محتاج إيموليترين — لقيت %d" % len(serials))
        return 2
    A, B = serials[0], serials[1]

    for s in (A, B):
        if not C.wait_boot(s):
            note("الجهاز %s ما قلعش" % s)
            return 2
        C.adb(s, "install -r %s" % args.apk, timeout=300)
        for perm in ("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "POST_NOTIFICATIONS"):
            C.adb(s, "shell pm grant %s android.permission.%s" % (Q.PKG, perm))
        C.adb(s, "shell settings put system accelerometer_rotation 0")

    api_key = Q.load_api_key(args.repo)
    if not api_key:
        note("مفيش API key — وقفت")
        return 2
    stamp = time.strftime("%H%M%S")
    pw = "QaChat!%s" % stamp
    acc = {}
    for tag in ("A", "B"):
        mail = "qa.chat.%s.%s@example.com" % (tag.lower(), stamp)
        code, body = Q.sign_up(api_key, mail, pw)
        note("حساب %s: %s" % (tag, code))
        if code != 200:
            return 2
        acc[tag] = {"email": mail, "uid": body["localId"], "token": body["idToken"]}
        Q.seed_user_profile(api_key, body["idToken"], body["localId"],
                            "Chat %s" % tag, "0100000002%s" % ("1" if tag == "A" else "2"),
                            args.project, args.database)

    for serial, tag in ((A, "A"), (B, "B")):
        C.use(serial)
        note("دخول %s: %s" % (tag, Q.login(acc[tag]["email"], pw)))
        C.shot(serial, "%s_login" % tag)

    # A يعمل دفعة وB ينضم بالكود
    C.use(A)
    Q.open_batches()
    try:
        code, _ = Q.create_batch(args.batch)
    except Exception as exc:  # noqa: BLE001
        note("إنشاء الدفعة وقع: %s" % exc)
        code = ""
    note("كود الدفعة: %s" % (code or "مفيش"))
    if not code:
        C.shot(A, "A_no_batch")
        write_report()
        return 3
    C.use(B)
    Q.open_batches()
    Q.join_by_code(code)
    time.sleep(4)
    C.shot(B, "B_joined")

    if not open_chat(A, args.batch):
        C.shot(A, "A_no_chat")
        write_report()
        return 3
    open_chat(B, args.batch)
    C.shot(B, "B_chat_open")

    # ١) نص
    marker = "نص-%s" % stamp[-4:]
    sent = type_and_send(A, marker)
    ok = sent and b_sees(marker)
    C.shot(B, "B_got_text")
    record("نص: A بعت وB استقبل", ok, "marker=%s sent=%s" % (marker, sent))

    # ٢) صورة
    Q.ensure_gallery_image()
    C.use(A)
    picked = tap_tag_or_text(A, "cloud_chat_attach_photo_btn", "صورة", wait=3)
    if picked:
        C.tap_label(A, "المعرض", "الصور", "Gallery", wait=3, optional=True)
        time.sleep(2)
        nodes = Q.dump_ui()
        cand = [n for n in nodes if Q.is_real(n) and (n["clickable"] or n["cls"].endswith("ImageView"))
                and n["cy"] > 300 and n["w"] > 100 and n["h"] > 100]
        if cand:
            cand.sort(key=lambda n: (n["cy"], -n["w"]))
            Q.sh("adb shell input tap %d %d" % (cand[0]["cx"], cand[0]["cy"]))
            time.sleep(3)
    C.shot(A, "A_image_picked")
    sent_img = tap_tag_or_text(A, "cloud_chat_send_btn", "إرسال", wait=4)
    time.sleep(8)
    C.shot(B, "B_got_image")
    C.use(B)
    btxt = C.texts(B)
    record("صورة: A بعت وB استقبل", bool(sent_img) and ("صورة" in btxt or "IMG" in btxt),
           "picked=%s sent=%s" % (picked, sent_img))

    # ٣) صوت
    C.use(A)
    rec = tap_tag_or_text(A, "cloud_chat_record_btn", "تسجيل", wait=2)
    if rec:
        time.sleep(4)
        tap_tag_or_text(A, "cloud_chat_voice_stop_btn", "إيقاف", "وقف", wait=2)
        time.sleep(2)
        tap_tag_or_text(A, "cloud_chat_voice_send_btn", "إرسال", wait=4)
    time.sleep(10)
    C.shot(B, "B_got_voice")
    C.use(B)
    btxt = C.texts(B)
    record("صوت: A سجّل وبعت وB استقبل", bool(rec) and ("تسجيل صوتي" in btxt or "صوت" in btxt),
           "rec=%s" % rec)

    # ٤) ملف
    C.use(A)
    fpick = tap_tag_or_text(A, "cloud_chat_attach_file_btn", "ملف", wait=3)
    time.sleep(3)
    C.shot(A, "A_file_picker")
    if fpick:
        C.tap_label(A, "qa_seed", "Downloads", "التنزيلات", wait=3, optional=True)
        time.sleep(2)
        C.shot(A, "A_file_picked")
        tap_tag_or_text(A, "cloud_chat_send_btn", "إرسال", wait=4)
    time.sleep(10)
    C.shot(B, "B_got_file")
    C.use(B)
    btxt = C.texts(B)
    record("ملف: A بعت وB استقبل", bool(fpick) and ("ملف" in btxt or ".pdf" in btxt or ".png" in btxt),
           "fpick=%s" % fpick)

    write_report()
    return 0


def write_report():
    path = os.path.join(OUT, "chat_report.txt")
    with open(path, "w", encoding="utf-8") as fh:
        fh.write("| البند | النتيجة | الدليل |\n|---|---|---|\n")
        for line in REPORT:
            if line.startswith("| "):
                fh.write(line + "\n")
        fh.write("\n" + "\n".join(l for l in REPORT if not l.startswith("| ")))
    note("التقرير: %s" % path)


if __name__ == "__main__":
    sys.exit(main())
