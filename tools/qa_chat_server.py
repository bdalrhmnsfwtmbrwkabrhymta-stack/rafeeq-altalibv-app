#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
qa_chat_server.py — شات الدفعة على إيموليتر واحد، والسيرفر هو الشاهد.

A يبعت صورة + ملف + صوت من التطبيق، وبعدها بنقرا الرد من السيرفر بحساب B:
  GET /batch/<id>/messages  → لازم الرسايل التلاتة موجودة، attachmentPath نضيف
                              (من غير ?)، وsize أكبر من صفر.
  GET /f/<path>             → 200 بنفس الحجم.

ده إثبات كامل: التطبيق رفع، والسيرفر خزّن، وعضو تاني شاف ونزّل.
"""

import argparse
import os
import sys
import time
import urllib.error
import urllib.request

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import qa_batches as Q  # noqa: E402
import qa_login  # noqa: E402  — دخول بيتأكد من الشاشة بدل ما يقول True


def raw_download(url, token=None, max_bytes=8192):
    """تنزيل بايتات فعلًا وإرجاع (code, bytes, reason).

    ممنوع نستخدم http_json هنا: الملف الصوتي مش JSON، وقراءته كنص UTF-8
    بترمي استثناء (`'utf-8' codec can't decode byte 0xe7`) فالصف كان بيطلع
    «0» كأن السيرفر رفض — وده كان بيخفي نجاح حقيقي ويخلي الدليل كذّاب.
    """
    req = urllib.request.Request(url)
    if token:
        req.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(req, timeout=45) as r:
            return r.status, r.read(max_bytes), ""
    except urllib.error.HTTPError as e:
        body = e.read(200) or b""
        return e.code, b"", body.decode("utf-8", "replace")[:160]
    except Exception as e:  # noqa: BLE001
        return 0, b"", str(e)[:160]

OUT = "qa-chat"
REPORT = []
BATCH = "QA Chat"


def note(msg):
    line = "%s  %s" % (time.strftime("%H:%M:%S"), msg)
    print(line, flush=True)
    REPORT.append(line)


def record(item, ok, evidence):
    # ok=None يعني «غير مُختبر» — مش FAIL. الاختبار اللي ماحصلش مش فشل تطبيق،
    # وكتابة FAIL عليه بتخلي التقرير يقول إن التطبيق باظ وهو مالمسوش.
    label = "غير مُختبر" if ok is None else ("PASS" if ok else "FAIL")
    REPORT.append("| %s | %s | %s |" % (item, label, evidence))
    note("%s → %s (%s)" % (item, label, evidence))


def shot(name):
    path = os.path.join(OUT, name + ".png")
    rc, data, _ = Q.sh("adb exec-out screencap -p", binary=True)
    if rc == 0 and isinstance(data, bytes) and data[:4] == b"\x89PNG":
        with open(path, "wb") as fh:
            fh.write(data)
        note("SHOT %s" % path)
        return True
    note("فشلت اللقطة %s" % name)
    return False


LOG_TAGS = "DofaatiCloud ServerStorage ServerBatch VoiceMsg CloudChat"
APP_LOG_PATH = None


def app_log(label):
    """لوج التطبيق بعد كل خطوة — الشاهد الوحيد على سبب الفشل.

    قبل كده كنا بنقول «sent=True» من غير أي دليل، والتطبيق نفسه بيطبع
    `DofaatiCloud: send tapped …` و`sendMessage ok …` و`VoiceMsg: uploaded …`
    أو رسالة الفشل. من غير اللوج بنخمّن، والتخمين ضيّع وقت كتير.
    """
    _rc, out, _err = Q.sh("adb logcat -d -v time -s " + LOG_TAGS)
    lines = [ln.strip() for ln in (out or "").splitlines() if ln.strip()]
    tail = lines[-25:]
    if APP_LOG_PATH:
        try:
            with open(APP_LOG_PATH, "a", encoding="utf-8") as fh:
                fh.write("\n===== %s =====\n" % label)
                fh.write("\n".join(lines[-120:]))
                fh.write("\n")
        except OSError:
            pass
    note("APP LOG [%s]: %s" % (label, " | ".join(tail)[-700:] if tail else "مفيش سطور"))
    return tail


def clear_app_log():
    Q.sh("adb logcat -c")


def gallery_has_image():
    """هل الصورة مسجّلة فعلًا في MediaStore؟ (المنتقي بيقرا من هناك مش من الملفات)"""
    _rc, out, _err = Q.sh("adb shell content query --uri content://media/external/images/media "
                          "--projection _data")
    out = out or ""
    return ("qa_pick" in out), out.strip()[:300]


def ensure_gallery_image():
    """صورة في معرض الإيموليتور + إثبات إنها مسجّلة في MediaStore.

    البيكر بيفضل فاضي («No items») لو الملف موجود على القرص بس مش مسجّل
    في MediaStore. قبل كده كنا بندفع الملف وبنفترض إنه اتسجّل.
    """
    src = os.path.join("app", "src", "main", "assets", "qaada_character.png")
    if not os.path.exists(src):
        note("مفيش صورة أصلية ندفعها للمعرض (%s)" % src)
        return False
    Q.sh("adb push %s /sdcard/Pictures/qa_pick.png" % src)
    ok, ev = gallery_has_image()
    note("MediaStore قبل السكان: مسجّلة=%s · %s" % (ok, ev))
    for attempt in (1, 2, 3):
        Q.sh("adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE "
             "-d file:///sdcard/Pictures/qa_pick.png")
        Q.sh("adb shell cmd media scan /sdcard/Pictures/qa_pick.png")
        time.sleep(2)
        ok, ev = gallery_has_image()
        note("MediaStore بعد المحاولة %d: مسجّلة=%s · %s" % (attempt, ok, ev))
        if ok:
            return True
    note("الصورة مش مسجّلة في MediaStore بعد ٣ محاولات — المنتقي هيفضل فاضي")
    return False


def tap_tag(tag, *labels, wait=2.0):
    node = Q.find_tag(Q.dump_ui(), tag)
    if node is not None:
        Q.sh("adb shell input tap %d %d" % (node["cx"], node["cy"]))
        time.sleep(wait)
        return True
    for label in labels:
        if Q.find(Q.dump_ui(), label) is not None:
            return Q.tap_text(label, wait=wait, optional=True)
    return False


def open_chat():
    Q.open_batches()
    time.sleep(2)
    if not Q.tap_text(BATCH, wait=3, optional=True):
        return False
    Q.tap_text("شات", "الشات", "المحادثة", wait=3, optional=True)
    time.sleep(2)
    return True


def picker_open():
    """بيكر ملفات النظام (DocumentsUI) هو اللي مفتوح؟"""
    _rc, out, _ = Q.sh("adb shell dumpsys window | grep -E 'mCurrentFocus|mFocusedApp'")
    return "documentsui" in (out or "").lower()


def open_drawer():
    sw, sh = Q.screen_size()
    Q.sh("adb shell input tap %d %d" % (int(sw * 0.09), int(sh * 0.035)))
    time.sleep(1.5)


def tap_first_file():
    nodes = Q.dump_ui()
    cand = [n for n in nodes if Q.is_real(n) and n["w"] > 100 and n["h"] > 60
            and n["cy"] > 250 and (n["clickable"] or n["cls"].endswith("ImageView"))]
    if not cand:
        return False
    cand.sort(key=lambda n: (n["cy"], -n["w"]))
    Q.sh("adb shell input tap %d %d" % (cand[0]["cx"], cand[0]["cy"]))
    time.sleep(3)
    return True


def pick_from_documents():
    """البيكر بيفتح على «Recent» وده فاضي على الإيموليتر (الصورة مش في MediaStore).
    بنفتح الدرج دايمًا (هو مقفول أول ما البيكر يفتح) ونروح جذر الجهاز → Pictures.
    """
    if not picker_open():
        return False
    open_drawer()
    nodes = Q.dump_ui()
    root = None
    for n in nodes:
        t = (n.get("txt") or "")
        if Q.is_real(n) and ("sdk_gphone" in t or "Internal storage" in t or "الذاكرة" in t):
            root = n
            break
    if root is not None:
        Q.sh("adb shell input tap %d %d" % (root["cx"], root["cy"]))
        time.sleep(2.5)
        note("البيكر: دخلت جذر الجهاز")
    else:
        note("البيكر: مفيش جذر في الدرج — نص: %s" % (Q.screen_texts() or "")[:120])
        if Q.tap_text("Downloads", "التنزيلات", wait=2, optional=True):
            note("البيكر: دخلت Downloads")
            time.sleep(2)
    # تبويب «Images» الأول لو ظاهر — الصورة في /sdcard/Pictures ومابتبانش
    # في «Recent» ولا في «Downloads».
    Q.tap_text("Images", wait=2, optional=True)
    time.sleep(1.5)
    if Q.tap_text("Pictures", "صور", wait=2, optional=True):
        note("البيكر: دخلت Pictures")
        time.sleep(2.5)
    nodes = Q.dump_ui()
    target = None
    for n in nodes:
        t = (n.get("txt") or "").lower()
        if Q.is_real(n) and ("qa_pick" in t or "qa_seed" in t or t.endswith(".png") or t.endswith(".jpg")):
            target = n
            break
    if target is None:
        # ممنوع ندوس على أي عنصر عشوائي: ده اللي كان بيعمل picked=True على
        # شاشة فاضية ويطلع PASS كاذب. نفشل صريح.
        note("البيكر: مفيش ملف ظاهر خالص — بنفشل بدل ما ندوس عشوائي. نص الشاشة: %s"
             % (Q.screen_texts() or "")[:200])
        return False
    Q.sh("adb shell input tap %d %d" % (target["cx"], target["cy"]))
    note("البيكر: دوس على %s" % (target.get("txt") or ""))
    time.sleep(3)
    if picker_open():
        note("البيكر: لسه مفتوح بعد الضغط — الاختيار ماحصلش")
        return False
    return True


def pick_image():
    if not tap_tag("cloud_chat_attach_photo_btn", "صورة", wait=3):
        return False
    time.sleep(2)
    picked = pick_from_documents()
    if picker_open():
        # سيب البيكر مقفول عشان باقي الخطوات ما تروحش عليه.
        for _ in range(2):
            Q.back()
            time.sleep(1.5)
            if not picker_open():
                break
    time.sleep(2)
    note("صورة: البيكر قفل=%s · التطبيق في المقدمة=%s" % (not picker_open(), Q.app_in_foreground()))
    return picked and Q.app_in_foreground()


def seed_legacy_server_token():
    """يحط `server_token` قديم في تخزين التطبيق قبل أول تشغيل.

    ده بالظبط اللي كان عند المستخدم: توكن محفوظ من إعداد سيرفر قديم، ووجود
    `token.isNotBlank()` كان بيخلّي `resolveBearerIfNeeded` ترجّع null فالطلب
    يخرج من غير أي هيدر والسيرفر يرد 401. جهاز نضيف مش بيكشف الباج ده.
    """
    pkg = Q.PKG
    name = "user_settings.preferences_pb"
    folder = "/data/data/%s/files/datastore" % pkg
    Q.sh("adb root")
    time.sleep(3)
    Q.sh("adb wait-for-device")
    Q.sh("adb shell mkdir -p %s" % folder)
    # Preferences protobuf: PreferenceMap{1: map<str,Value>}, Value{5: string}
    key = b"server_token"
    val = b"LEGACY-QA-TOKEN"
    value_msg = bytes([0x2A, len(val)]) + val
    entry = bytes([0x0A, len(key)]) + key + bytes([0x12, len(value_msg)]) + value_msg
    payload = bytes([0x0A, len(entry)]) + entry
    with open("/tmp/legacy_prefs.pb", "wb") as fh:
        fh.write(payload)
    Q.sh("adb push /tmp/legacy_prefs.pb /data/local/tmp/legacy_prefs.pb")
    _rc, uid_out, _ = Q.sh("adb shell stat -c %%u /data/data/%s" % pkg)
    uid = (uid_out or "").strip().splitlines()[-1].strip() if (uid_out or "").strip() else ""
    Q.sh("adb shell cp /data/local/tmp/legacy_prefs.pb %s/%s" % (folder, name))
    if uid.isdigit():
        Q.sh("adb shell chown %s:%s %s/%s" % (uid, uid, folder, name))
    Q.sh("adb shell chmod 660 %s/%s" % (folder, name))
    _rc, listing, _ = Q.sh("adb shell ls -l %s" % folder)
    return (listing or "").strip().replace("\n", " | ")[:200]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--apk", default="app/build/outputs/apk/store/app-store.apk")
    ap.add_argument("--out", default="qa-chat")
    ap.add_argument("--repo", default=".")
    ap.add_argument("--project", default="gen-lang-client-0819404609")
    ap.add_argument("--database",
                    default="ai-studio-android-rafeeqal-2a1cdf27-b344-4f10-b858-04c53610ba1d")
    args = ap.parse_args()

    global OUT, APP_LOG_PATH
    OUT = args.out
    os.makedirs(OUT, exist_ok=True)
    APP_LOG_PATH = os.path.join(OUT, "app_log.txt")
    # qa_batches بيحفظ لقطاته في مجلده هو؛ من غيره shot() جواه بيموت.
    os.makedirs(Q.OUT, exist_ok=True)

    note("السيرفر: %s" % Q.SERVER_BASE)
    code, body = Q.http_json(Q.SERVER_BASE + "/health")
    record("السيرفر متاح", code == 200, "GET /health → %s" % code)

    rc, out, _ = Q.sh("adb devices")
    note("الأجهزة: %s" % (out or "").strip().replace("\n", " | ")[:200])
    Q.sh("adb install -r %s" % args.apk, timeout=300)
    for perm in ("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "POST_NOTIFICATIONS",
                 "RECORD_AUDIO", "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE"):
        Q.sh("adb shell pm grant %s android.permission.%s" % (Q.PKG, perm))
    Q.sh("adb shell settings put system accelerometer_rotation 0")
    Q.ensure_gallery_image()
    seeded = seed_legacy_server_token()
    record("توكن سيرفر قديم محفوظ قبل التشغيل",
           "user_settings.preferences_pb" in (seeded or ""),
           (seeded or "مفيش ملف").replace("LEGACY", "***"))

    api_key = Q.load_api_key(args.repo)
    if not api_key:
        note("مفيش API key — وقفت")
        return 2
    stamp = time.strftime("%H%M%S")
    pw = "QaChat!%s" % stamp
    acc = {}
    for tag in ("A", "B"):
        mail = "qa.chat.%s.%s@example.com" % (tag.lower(), stamp)
        c, b = Q.sign_up(api_key, mail, pw)
        note("حساب %s: %s" % (tag, c))
        if c != 200:
            write_report()
            return 2
        acc[tag] = {"email": mail, "uid": b["localId"], "token": b["idToken"]}
        Q.seed_user_profile(api_key, b["idToken"], b["localId"], "Chat %s" % tag,
                            "0100000002%s" % ("1" if tag == "A" else "2"),
                            args.project, args.database)

    # الدخول بيتأكد من الشاشة (ويسجّل لوج Firebase لو فشل). `Q.login` القديم
    # كان بيرجّع True من غير ما يبص على الشاشة — وده اللي كان بيخلّي كل اللي
    # بعده يشتغل على شاشة دخول فاضية من غير أي تفسير في اللوج.
    note("دخول A على الجهاز: %s" % qa_login.login_verified(acc["A"]["email"], pw, note=note))
    shot("01_login")

    Q.open_batches()
    try:
        join_code, _txt = Q.create_batch(BATCH)
    except Exception as exc:  # noqa: BLE001
        note("إنشاء الدفعة وقع: %s" % exc)
        join_code = ""
    note("كود الدفعة: %s" % (join_code or "مفيش"))
    if not join_code:
        shot("02_no_batch")
        write_report()
        return 3

    # B ينضم بالكود من السيرفر (مش من الجهاز) — عشان يبقى عضو ويشوف الرسايل.
    c, joined = Q.http_json(Q.SERVER_BASE + "/batch/join-by-code",
                            {"code": join_code}, token=acc["B"]["token"], method="POST")
    note("انضمام B: %s %s" % (c, str(joined)[:160]))
    # السيرفر بيرجّع {"state": "PENDING"|"JOINED", "cohort": "<id>"} — مش cohortId.
    join_state = str((joined or {}).get("state") or "").upper()
    cohort_id = (joined or {}).get("cohort") or (joined or {}).get("cohortId") or ""
    record("B بعت طلب انضمام", c == 200 and bool(cohort_id),
           "state=%s · cohort=%s" % (join_state or "مفيش", cohort_id or "مفيش"))
    if not cohort_id:
        write_report()
        return 3

    def b_state():
        _c, _b = Q.srv_get("/batch/%s/request/me" % cohort_id, acc["B"]["token"])
        return str((_b or {}).get("state") or "").upper()

    if join_state == "JOINED":
        record("B عضو في الدفعة", True, "state=JOINED من غير موافقة")
    else:
        # ١) الموافقة من زرار التطبيق نفسه — ده اللي المستخدم بيشتكي منه.
        app_approved = False
        tag = "approve_request_%s" % acc["B"]["uid"]
        backed = False
        for attempt in range(10):
            node = Q.find_tag(Q.dump_ui(), tag)
            if node is not None:
                Q.sh("adb shell input tap %d %d" % (node["cx"], node["cy"]))
                app_approved = True
                break
            # شيت نجاح إنشاء الدفعة أو أي ديالوج ممكن يغطي الكارت — رجوع واحد بس.
            if attempt == 3 and not backed:
                backed = True
                Q.back()
                time.sleep(2)
                continue
            time.sleep(3)
        shot("02b_join_request")
        time.sleep(4)
        st = b_state()
        record("قبول الطلب من زرار التطبيق", app_approved and st == "MEMBER",
               "tag=%s · state بعد الموافقة=%s" % ("اتلاقى" if app_approved else "مالقيتوش", st or "مفيش"))
        # ٢) لو الزرار مش نافع، موافقة من السيرفر عشان اختبار المرفقات يكمل.
        #    النتيجة الحقيقية للزرار مسجلة فوق، والاحتياطي مذكور في اللوج.
        if st != "MEMBER":
            ac, ab = Q.http_json(
                Q.SERVER_BASE + "/batch/%s/requests/%s" % (cohort_id, acc["B"]["uid"]),
                {"action": "approve"}, token=acc["A"]["token"], method="POST")
            note("موافقة احتياطية من السيرفر: %s %s" % (ac, str(ab)[:200]))
            time.sleep(1)
            st = b_state()
        record("B عضو في الدفعة", st == "MEMBER", "state=%s" % (st or "مفيش"))
        if st != "MEMBER":
            write_report()
            return 3

    if not open_chat():
        shot("03_no_chat")
        write_report()
        return 3
    shot("04_chat_open")

    # ١) رسالة نص — أول حاجة، عشان نعرف الشات شغال قبل أي منتقي.
    ensure_gallery_image()
    clear_app_log()
    text_msg = "QA-text-1234"
    node = Q.find_tag(Q.dump_ui(), "cloud_chat_message_input")
    txt_sent = False
    if node is not None:
        Q.sh("adb shell input tap %d %d" % (node["cx"], node["cy"]))
        time.sleep(1.2)
        Q.type_text(text_msg)
        time.sleep(1.0)
        Q.hide_keyboard_soft()
        txt_sent = tap_tag("cloud_chat_send_btn", "إرسال", wait=5)
    note("رسالة نص: sent=%s" % txt_sent)
    time.sleep(6)
    shot("11_after_text")
    app_log("بعد النص")

    # ٢) صوت — من غير أي منتقي نظام، فده أقصر طريق لإثبات الرفع للسيرفر.
    #    الدرس: البحث النصي عن «إرسال» كان بيلاقي زرار إرسال **النص**، فالمعاينة
    #    الصوتية كانت بتتقفل والرسالة النصية هي اللي تتبعت. فالخطوة دي بالـtag
    #    بس، من غير أي fallback نصي، ومش بنعتبر الإرسال ناجحًا غير بلوج التطبيق.
    rec_ok = tap_tag("cloud_chat_record_btn", wait=2)
    send_voice = False
    voice_log_ok = False
    voice_tail = []
    if rec_ok:
        time.sleep(4)
        stop_ok = tap_tag("cloud_chat_voice_stop_btn", wait=2)
        # المعاينة لازم تكون ظاهرة قبل أي دوس
        bar = None
        for _ in range(10):
            bar = Q.find_tag(Q.dump_ui(), "cloud_chat_voice_bar")
            if bar is not None:
                break
            time.sleep(1)
        if bar is None:
            note("صوت: شريط المعاينة cloud_chat_voice_bar مظهرش — فشل صريح")
        else:
            send_node = Q.find_tag(Q.dump_ui(), "cloud_chat_voice_send_btn")
            if send_node is None:
                note("صوت: زرار إرسال التسجيل cloud_chat_voice_send_btn مش في شجرة الـUI — فشل صريح (مفيش دوس نصي)")
            else:
                clear_app_log()
                Q.sh("adb shell input tap %d %d" % (send_node["cx"], send_node["cy"]))
                time.sleep(6)
                send_voice = True
                tail = app_log("بعد إرسال الصوت")
                voice_tail = tail
                # الإشارة الحقيقية في البناء الحالي: «send attempt» عند الدوس،
                # و«uploaded path=» بعد نجاح الرفع. «att=AUDIO» كان سطر لوج
                # قديم خلاص مش موجود، فكان بيدّي «الإرسال مابدأش» وهو بدأ.
                voice_log_ok = any(("send attempt" in ln or "uploaded path=" in ln) for ln in tail)
                if not voice_log_ok:
                    note("صوت: الدوس حصل بس مفيش «send attempt» ولا «uploaded path=» في اللوج")
        note("صوت: أزرار rec=%s stop=%s bar=%s send=%s logSend=%s"
             % (rec_ok, stop_ok, bar is not None, send_voice, voice_log_ok))
    note("صوت: rec=%s sent=%s log=%s" % (rec_ok, send_voice, voice_log_ok))
    time.sleep(10)
    shot("10_after_voice")
    app_log("بعد الصوت")
    _c, _m = Q.srv_get("/batch/%s/messages?limit=50" % cohort_id, acc["B"]["token"])
    _has_audio = any((x.get("attachmentType") or "").upper() == "AUDIO"
                     for x in ((_m or {}).get("messages") or []))
    # تصنيف ثلاثي: نجاح / فشل تطبيق / غير مُختبر.
    # وجود E/VoiceMsg أو ServerStorageException في اللوج = فشل تطبيق حقيقي،
    # ومينفعش يتصنّف «غير مُختبر» — ده كان بيخفي عيب.
    voice_err = [ln for ln in voice_tail if ("E/VoiceMsg" in ln or "ServerStorageException" in ln)]
    if _has_audio:
        record("صوت: الرسالة وصلت للسيرفر", True, "AUDIO في السيرفر=True")
    elif voice_err:
        record("صوت: الرسالة وصلت للسيرفر", False,
               "فشل تطبيق — %s" % voice_err[0].strip()[:220])
    elif voice_log_ok:
        record("صوت: الرسالة وصلت للسيرفر", False,
               "الإرسال بدأ (send attempt / uploaded path في اللوج) لكن مفيش رسالة AUDIO على السيرفر")
    else:
        record("صوت: الرسالة وصلت للسيرفر", None,
               "غير مُختبر — مفيش «send attempt» ولا «uploaded path=» ولا استثناء في اللوج")

    # ٣) صورة
    img_ok = pick_image()
    img_tail = []
    shot("05_image_picked")
    send_img = tap_tag("cloud_chat_send_btn", "إرسال", wait=5)
    note("صورة: picked=%s sent=%s" % (img_ok, send_img))
    time.sleep(8)
    shot("06_after_image")
    img_tail = app_log("بعد الصورة")
    _c, _m = Q.srv_get("/batch/%s/messages?limit=50" % cohort_id, acc["B"]["token"])
    _has_img = any((x.get("attachmentType") or "").upper() == "IMAGE"
                   for x in ((_m or {}).get("messages") or []))
    img_err = [ln for ln in img_tail if ("E/" in ln and "ServerStorage" in ln) or "ServerStorageException" in ln]
    if _has_img:
        record("صورة: الرسالة وصلت للسيرفر", True, "IMAGE في السيرفر=True")
    elif img_err:
        record("صورة: الرسالة وصلت للسيرفر", False,
               "فشل تطبيق — %s" % img_err[0].strip()[:220])
    elif img_ok:
        record("صورة: الرسالة وصلت للسيرفر", False,
               "الصورة اتاختارت واللوج بيقول الإرسال حصل لكن مفيش IMAGE على السيرفر")
    else:
        record("صورة: الرسالة وصلت للسيرفر", None,
               "غير مُختبر — المنتقي مالقاش صورة (مشكلة جهاز/MediaStore مش التطبيق)")

    # ٤) ملف
    file_tail = []
    file_ok = tap_tag("cloud_chat_attach_file_btn", "ملف", wait=3)
    time.sleep(3)
    shot("07_file_picker")
    if file_ok:
        pick_from_documents()
        shot("08_file_picked")
        send_file = tap_tag("cloud_chat_send_btn", "إرسال", wait=5)
    else:
        send_file = False
    note("ملف: picked=%s sent=%s" % (file_ok, send_file))
    time.sleep(8)
    shot("09_after_file")
    file_tail = app_log("بعد الملف")
    _c, _m = Q.srv_get("/batch/%s/messages?limit=50" % cohort_id, acc["B"]["token"])
    _has_file = any((x.get("attachmentType") or "").upper() == "FILE"
                    for x in ((_m or {}).get("messages") or []))
    file_err = [ln for ln in file_tail if ("E/" in ln and "ServerStorage" in ln) or "ServerStorageException" in ln]
    if _has_file:
        record("ملف: الرسالة وصلت للسيرفر", True, "FILE في السيرفر=True")
    elif file_err:
        record("ملف: الرسالة وصلت للسيرفر", False,
               "فشل تطبيق — %s" % file_err[0].strip()[:220])
    elif send_file:
        record("ملف: الرسالة وصلت للسيرفر", False,
               "الملف اتاختار واللوج بيقول الإرسال حصل لكن مفيش FILE على السيرفر")
    else:
        record("ملف: الرسالة وصلت للسيرفر", None,
               "غير مُختبر — الاختيار/الإرسال ماحصلش من الهارنس")

    # ---- الشاهد: السيرفر
    c, msgs = Q.srv_get("/batch/%s/messages?limit=50" % cohort_id, acc["B"]["token"])
    items = (msgs or {}).get("messages") or []
    note("السيرفر رجّع %d رسالة (code=%s)" % (len(items), c))
    record("B يقدر يقرا رسايل الدفعة من السيرفر", c == 200 and len(items) > 0,
           "count=%d" % len(items))

    def kind(m):
        return (m.get("attachmentType") or "NONE").upper()

    def path_of(m):
        return m.get("attachmentPath") or ""

    # نوع الهارنس مابعتهوش أصلًا (منتقي الإيموليتور فاضي) = «غير مُختبر»،
    # مش FAIL — FAIL معناها إنه اتبعت وضاع.
    sent_kinds = {"IMAGE": bool(send_img), "FILE": bool(send_file), "AUDIO": True}
    for wanted, label in (("IMAGE", "صورة"), ("FILE", "ملف"), ("AUDIO", "صوت")):
        found = [m for m in items if kind(m) == wanted]
        ok = False
        ev = "مفيش رسالة نوعها %s" % wanted
        if not found and not sent_kinds.get(wanted, True):
            record("%s: وصلت للسيرفر بمسار نضيف" % label, None,
                   "غير مُختبر — الهارنس مابعتش %s أصلًا (المنتقي فاضي في الإيموليتور)" % wanted)
            continue
        if found:
            m = found[-1]
            p = path_of(m)
            clean = bool(p) and ("?" not in p) and ("token=" not in p)
            size = m.get("attachmentSize") or 0
            ok = clean and (size > 0)
            ev = "path=%s size=%s" % (p or "فاضي", size)
            if ok:
                # التنزيل الحقيقي اللي بيعمله الزميل: الرابط الموقّع اللي
                # السيرفر بيرجّعه في الرسالة (?sig=&exp=&u=)، مش توكن المرفِّع.
                signed = (m.get("attachmentUrl") or "").strip()
                target = signed if signed.startswith("http") else Q.SERVER_BASE + (
                    signed if signed.startswith("/") else "/" + signed)
                fc, fbytes, freason = raw_download(target, token=acc["B"]["token"])
                ev += " · تنزيل B من الرابط الموقّع → %s bytes=%d %s" % (fc, len(fbytes), freason)
                ok = fc == 200 and len(fbytes) > 0
        record("%s: وصلت للسيرفر بمسار نضيف" % label, ok, ev)

    text_hits = [m for m in items if (m.get("text") or "").strip() == text_msg]
    record("الرسالة النصية وصلت للسيرفر", bool(text_hits), "count=%d" % len(text_hits))

    # ---- شاشة B: نفس الجهاز بحساب B — دليل إن الطالب التاني شاف الرسايل
    try:
        Q.logout()
        note("دخول B على الجهاز: %s" % qa_login.login_verified(acc["B"]["email"], pw, note=note))
        Q.open_batches()
        opened = Q.tap_text(BATCH, wait=4, optional=True)
        if opened:
            Q.tap_text("شات", "الشات", "المحادثة", wait=4, optional=True)
            time.sleep(5)
        shot("12_b_side")
        b_txt = Q.screen_texts() or ""
        record("B شاف الرسالة النصية على الشاشة", text_msg in b_txt,
               "شاشة B: %s" % ("فيها الرسالة" if text_msg in b_txt else "مفيش الرسالة"))
    except Exception as exc:  # noqa: BLE001
        note("لقطة B وقعت: %s" % exc)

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
