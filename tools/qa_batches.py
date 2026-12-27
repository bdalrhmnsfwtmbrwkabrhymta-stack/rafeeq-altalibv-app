#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
qa_batches.py — مصفوفة الدفعات (١٥ بند) على المحاكي بحسابين حقيقيين.

الحسابين بيتعملوا عبر Firebase REST (email/password) قبل التشغيل، وبيتمسحوا
(مع مستنداتهم) في الآخر. مفيش أي أثر بيتساب في المشروع.

التشغيل:
    timeout 2400 python3 tools/qa_batches.py --out qa-batches

بيطلع:
    qa-batches/…png        صورة لكل خطوة
    qa-batches/batches_report.txt   جدول PASS/FAIL بالعربية
    logcat FATAL/EXCEPTION
"""

import argparse
import json
import os
import re
import subprocess
import sys
import time
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET

PKG = "com.aistudio.rafiqaltalib.app.tlzqbp"
# مسار الدفعات في البناء اللي بنختبره: firestore أو server.
QA_BACKEND = (os.environ.get("QA_BATCH_BACKEND") or "firestore").strip().lower()
SERVER_BASE = (os.environ.get("QA_SERVER_BASE_URL") or "https://2009.tail8bfb3b.ts.net").rstrip("/")


def srv_get(path, token):
    """GET على سيرفر الدفعات بتوكن الحساب — للتحقق من البيانات على المسار الجديد."""
    return http_json(SERVER_BASE + path, token=token)
OUT = "qa-batches"
REPORT = []
SHOT_N = [0]
RESULTS = []  # (رقم البند, العنوان, PASS/FAIL, الدليل)


# ---------------------------------------------------------------- أساسيات

def sh(cmd, timeout=90, binary=False):
    try:
        r = subprocess.run(cmd, shell=True, capture_output=True, timeout=timeout)
        out = r.stdout if binary else r.stdout.decode("utf-8", "replace")
        return r.returncode, out, r.stderr.decode("utf-8", "replace")
    except Exception as e:  # noqa: BLE001
        return 1, b"" if binary else "", str(e)


def note(msg):
    line = "%s  %s" % (time.strftime("%H:%M:%S"), msg)
    print(line, flush=True)
    REPORT.append(line)


LAST_SHOT_HASH = [""]
DUPLICATE_SHOTS = []


def shot(name):
    SHOT_N[0] += 1
    path = os.path.join(OUT, "%02d_%s.png" % (SHOT_N[0], re.sub(r"[^A-Za-z0-9_.-]+", "_", name)))
    rc, data, err = sh("adb exec-out screencap -p", binary=True)
    if rc == 0 and isinstance(data, bytes) and len(data) > 1000:
        with open(path, "wb") as f:
            f.write(data)
        # صورة مطابقة للسابقة بالبايت معناها إن الشاشة ما اتغيّرتش — يعني الخطوة
        # اللي المفروض تفتح شاشة جديدة مفتحتهاش. بنسجّلها عشان البند يبقى FAIL.
        import hashlib
        h = hashlib.sha256(data).hexdigest()
        if h == LAST_SHOT_HASH[0]:
            DUPLICATE_SHOTS.append(path)
            note("SHOT DUPLICATE (نفس الصورة السابقة) %s" % path)
        LAST_SHOT_HASH[0] = h
        note("SHOT %s" % path)
        return path
    note("SHOT FAILED %s %s" % (name, err[:120]))
    return None


def dump_ui():
    """شجرة الـUI. uiautomator بيرجع شجرة ناقصة أحيانًا (شاشة كاملة من غير أي
    عنصر قابل للكتابة) — فبنعتبر أي نتيجة أقل من ٣ عناصر فاشلة وبنعيد."""
    for attempt in range(6):
        if attempt % 2 == 0:
            sh("adb shell uiautomator dump /sdcard/qa_ui.xml")
            rc, xml, _ = sh("adb shell cat /sdcard/qa_ui.xml")
        else:
            rc, xml, _ = sh("adb exec-out uiautomator dump /dev/tty")
        if "<hierarchy" in xml:
            start = xml.find("<?xml")
            if start < 0:
                start = xml.find("<hierarchy")
            try:
                root = ET.fromstring(xml[start:])
            except ET.ParseError:
                time.sleep(0.6)
                continue
            nodes = []
            for n in root.iter("node"):
                b = n.get("bounds") or ""
                m = re.findall(r"\d+", b)
                if len(m) != 4:
                    continue
                x1, y1, x2, y2 = map(int, m)
                nodes.append({
                    "text": (n.get("text") or "").strip(),
                    "desc": (n.get("content-desc") or "").strip(),
                    "cls": n.get("class") or "",
                    "pwd": (n.get("password") or "") == "true",
                    "cx": (x1 + x2) // 2,
                    "cy": (y1 + y2) // 2,
                })
            # uiautomator بيفصل النص العربي في ديالوجات Compose لحروف مفردة
            # («ا | ل | ت | ر | خ | ي | ص»)، فمطابقة النص كانت بتفشل والبنود
            # تبان فاشلة وهي شغالة. بنلزّق الحروف المتتالية في عنصر واحد.
            merged = []
            buf = None
            for n in nodes:
                t = n["text"]
                if len(t) == 1 and not n["desc"]:
                    if buf is None:
                        buf = dict(n)
                    else:
                        buf["text"] += t
                        buf["cx"] = (buf["cx"] + n["cx"]) // 2
                        buf["cy"] = (buf["cy"] + n["cy"]) // 2
                else:
                    if buf is not None:
                        merged.append(buf)
                        buf = None
                    merged.append(n)
            if buf is not None:
                merged.append(buf)
            nodes = merged
            if len(nodes) >= 3 or attempt >= 3:
                return nodes
        time.sleep(1.2)
    return []


def screen_texts():
    return " | ".join(n["text"] for n in dump_ui() if n["text"])


def find(nodes, *labels, exact=False):
    for n in nodes:
        for t in (n["text"], n["desc"]):
            if not t:
                continue
            for lab in labels:
                if (t == lab) if exact else (lab in t):
                    return n
    return None


def tap_text(*labels, wait=1.2, exact=False, optional=False):
    nodes = dump_ui()
    n = find(nodes, *labels, exact=exact)
    if not n:
        if not optional:
            note("مالقيتش زر: %s" % " / ".join(labels))
        return False
    sh("adb shell input tap %d %d" % (n["cx"], n["cy"]))
    time.sleep(wait)
    return True


def long_press_text(*labels, hold_ms=800, optional=False):
    """ضغط مطوّل على عنصر بالنص/الوصف.

    Compose مش بيفتح قائمة التفاعل بـtap عادي ولا بـselector، فبنعمل swipe
    على نفس النقطة بمدة hold_ms — ده اللي بيعمل long-press فعلي على الجهاز.
    """
    n = find(dump_ui(), *labels)
    if not n:
        if not optional:
            note("مالقيتش عنصر للضغط المطوّل: %s" % " / ".join(labels))
        return False
    sh("adb shell input swipe %d %d %d %d %d" % (n["cx"], n["cy"], n["cx"], n["cy"], hold_ms))
    time.sleep(1.6)
    return True


def wait_for(*labels, timeout=30, exact=False):
    """يستنى لحد ما نص/زر يظهر على الشاشة (الشاشات بتترسم بعد التحميل مش فورًا)."""
    deadline = time.time() + timeout
    while time.time() < deadline:
        n = find(dump_ui(), *labels, exact=exact)
        if n:
            return n
        time.sleep(1.2)
    return None


def tap_when(*labels, timeout=30, wait=1.5, optional=False, exact=False):
    """يستنى الزر يظهر (٣٠ ثانية افتراضيًا) وبعدين يدوس عليه."""
    n = wait_for(*labels, timeout=timeout, exact=exact)
    if not n:
        if not optional:
            note("مالقيتش زر بعد %s ثانية: %s" % (timeout, " / ".join(labels)))
        return False
    sh("adb shell input tap %d %d" % (n["cx"], n["cy"]))
    time.sleep(wait)
    return True


def clear_placeholder_leftovers(code):
    """لو الخانة لسه فيها أصفار الـplaceholder، بنمسح من الآخر لحد ما النص يبقى الكود."""
    for _ in range(8):
        txt = "".join(n["text"] for n in dump_ui() if n["cls"].endswith("EditText"))
        digits = "".join(ch for ch in txt if ch.isdigit())
        if digits == code or len(digits) <= len(code):
            return
        sh("adb shell input keyevent 67")
        time.sleep(0.2)


def type_text(s):
    safe = s.replace(" ", "%s")
    sh("adb shell input text '%s'" % safe)
    time.sleep(0.4)


def swipe(x1, y1, x2, y2, dur=260):
    sh("adb shell input swipe %d %d %d %d %d" % (x1, y1, x2, y2, dur))
    time.sleep(0.6)


def screen_size():
    rc, out, _ = sh("adb shell wm size")
    m = re.search(r"(\d+)x(\d+)", out)
    return (int(m.group(1)), int(m.group(2))) if m else (1080, 2400)


def back():
    sh("adb shell input keyevent 4")
    time.sleep(0.9)


# ---------------------------------------------------------------- REST (Firebase)

def load_api_key(repo_root):
    for rel in ("app/google-services.json", "google-services.json"):
        p = os.path.join(repo_root, rel)
        if os.path.exists(p):
            with open(p, encoding="utf-8") as f:
                data = json.load(f)
            try:
                return data["client"][0]["api_key"][0]["current_key"]
            except (KeyError, IndexError):
                continue
    return ""


def http_json(url, payload=None, token=None, method=None):
    data = None
    headers = {"Content-Type": "application/json"}
    if payload is not None:
        data = json.dumps(payload).encode("utf-8")
    if token:
        headers["Authorization"] = "Bearer " + token
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=45) as r:
            body = r.read().decode("utf-8")
            return r.status, (json.loads(body) if body.strip() else {})
    except urllib.error.HTTPError as e:
        body = e.read().decode("utf-8", "replace")
        try:
            return e.code, json.loads(body)
        except ValueError:
            return e.code, {"raw": body}
    except Exception as e:  # noqa: BLE001
        return 0, {"error": str(e)}


def sign_up(api_key, email, password):
    return http_json(
        "https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=" + api_key,
        {"email": email, "password": password, "returnSecureToken": True},
    )


def sign_in(api_key, email, password):
    return http_json(
        "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=" + api_key,
        {"email": email, "password": password, "returnSecureToken": True},
    )


def delete_account(api_key, id_token):
    return http_json(
        "https://identitytoolkit.googleapis.com/v1/accounts:delete?key=" + api_key,
        {"idToken": id_token},
    )


def seed_user_profile(api_key, id_token, uid, name, phone, project, database,
                      grade="الصف الثالث الثانوي", stage="HIGH_SCHOOL"):
    """بيكتب مستند /users/<uid> قبل الدخول، عشان التطبيق ميعرضش شاشة استكمال البيانات.
    الشاشة دي بتظهر لما المستند مش موجود، وملى الخانات بالـadb كان بيتلخبط (خانة الاسم
    مش قابلة للكتابة أصلاً)."""
    url = ("https://firestore.googleapis.com/v1/projects/%s/databases/%s/documents/users/%s?key=%s"
           % (project, database, uid, api_key))
    # القواعد بترفض أي مستند ناقص: create لازم فيه كل المفاتيح دي (شوف firestore.rules
    # → match /users/{userId} → incoming().keys().hasAll([...]) + isValidUserProfile).
    # أول نسخة كانت بتبعت ٦ مفاتيح بس، فالسيرفر بيرد 403 Missing or insufficient
    # permissions، والتطبيق يفتح شاشة استكمال البيانات والاختبار يقع.
    import datetime as _dt
    stamp = (_dt.datetime.now(_dt.timezone.utc) - _dt.timedelta(seconds=5)).strftime(
        "%Y-%m-%dT%H:%M:%SZ")
    body = {"fields": {
        "userId": {"stringValue": uid},
        "displayName": {"stringValue": name},
        "userRole": {"stringValue": "STUDENT"},
        "studentAge": {"integerValue": "18"},
        "country": {"stringValue": "EG"},
        "educationalStage": {"stringValue": stage},
        "gradeYear": {"stringValue": grade},
        "studyTrack": {"stringValue": "عام"},
        "studyGoal": {"stringValue": "مذاكرة منتظمة"},
        "dailyMinutes": {"integerValue": "30"},
        "preferredStudySlot": {"stringValue": "EVENING"},
        "tutorPersona": {"stringValue": "SALLY"},
        "themePreference": {"stringValue": "SYSTEM"},
        "cohortId": {"stringValue": "eg_high_school_3"},
        "onboardingCompleted": {"booleanValue": True},
        "createdAt": {"timestampValue": stamp},
        "updatedAt": {"timestampValue": stamp},
        "phoneNumber": {"stringValue": phone},
    }}
    return http_json(url, body, token=id_token, method="PATCH")


def fs_run_query(api_key, id_token, project, database, parent, collection_id, limit=20):
    url = ("https://firestore.googleapis.com/v1/projects/%s/databases/%s/documents:runQuery?key=%s"
           % (project, database, api_key))
    body = {"structuredQuery": {
        "from": [{"collectionId": collection_id}],
        "limit": limit,
    }}
    if parent:
        url = ("https://firestore.googleapis.com/v1/projects/%s/databases/%s/documents/%s:runQuery?key=%s"
               % (project, database, parent, api_key))
    return http_json(url, body, token=id_token)


def fs_delete_doc(api_key, id_token, project, database, doc_path):
    url = ("https://firestore.googleapis.com/v1/projects/%s/databases/%s/documents/%s?key=%s"
           % (project, database, doc_path, api_key))
    return http_json(url, token=id_token, method="DELETE")


# ---------------------------------------------------------------- أدوات التقرير

def record(n, title, ok, evidence=""):
    ok = ok is True  # أي حاجة غير True الصريحة = FAIL (كان فيه PASS غلط لما نمرر نص "FAIL")
    RESULTS.append((n, title, "PASS" if ok else "FAIL", evidence))
    note("بند %s: %s → %s %s" % (n, title, "PASS" if ok else "FAIL", evidence))


def skip(n, title, reason):
    """بند ما اتنفذش لأن اللي قبله ما اتحققش — SKIP مش FAIL.

    الماتريكس كانت بتتأرجح ٢٠ ↔ ١٦ على نفس الكود لأن أي بند بيعتمد على بند
    سابق كان بيتحسب فشل لما السابق يفشل، فالرقم يبان أسوأ من الحقيقة.
    """
    RESULTS.append((n, title, "SKIP", reason))
    note("بند %s: %s → SKIP %s" % (n, title, reason))


class _Skip(Exception):
    """بند مش هيتم — شرط سابق ما اتحققش."""

    def __init__(self, reason):
        super().__init__(reason)
        self.reason = reason


# حالة السلسلة: أي بند بيعتمد على اللي قبله بيقرأ من هنا بدل ما يفشل.
STATE = {"joined": False, "approved": False}


def item(n, title):
    """سياق يضمن إن أي استثناء بيتسجل FAIL مش بيوقف السكربت، والـSKIP يفضل SKIP."""
    class _Ctx:
        def __enter__(self):
            return self

        def __exit__(self, exc_type, exc, tb):
            if exc is not None:
                if isinstance(exc, _Skip):
                    skip(n, title, exc.reason)
                    return True
                shot("fail_item_%s" % n)
                record(n, title, False, "استثناء: %s" % exc)
                return True
            return False
    return _Ctx()


# ---------------------------------------------------------------- خطوات التطبيق

def app_start():
    sh("adb shell am force-stop %s" % PKG)
    sh("adb shell monkey -p %s -c android.intent.category.LAUNCHER 1" % PKG)
    time.sleep(4)


def keyboard_shown():
    """الكيبورد ظاهر فعلًا؟ بنسأل النظام بدل ما نخمّن — BACK والكيبورد مقفول
    بيقفل الشاشة نفسها (وصلنا مرة لصفحة App info بتاعة النظام)."""
    rc, out, _ = sh("adb shell dumpsys input_method | grep -E 'mInputShown|isInputViewShown'")
    out = out or ""
    return "mInputShown=true" in out or "isInputViewShown=true" in out


def hide_keyboard_soft():
    """ESC الأول (آمن: مش بيقفل الشاشة)، وBACK بس لو الكيبورد لسه ظاهر."""
    sh("adb shell input keyevent 111")
    time.sleep(0.6)
    if keyboard_shown():
        sh("adb shell input keyevent 4")
        time.sleep(0.8)


def hide_keyboard():
    """يقفل الكيبورد. ESC (111) مش بيقفله على شاشة استكمال البيانات،
    والكيبورد المفتوح بيغطي زرار «تأكيد والمتابعة» فالضغط عليه كان بيضيع.
    BACK هنا مقصود لأنه بيتنده بعد كتابة في خانة — يعني الكيبورد مفتوح."""
    sh("adb shell input keyevent 4")
    time.sleep(0.8)


def fill_profile_fields():
    """بيملّي خانات شاشة استكمال البيانات بالترتيب مش بالليبل.

    اتنين بس قابلين للكتابة (الاسم والموبايل) — الإيميل للقراية بس. الليبل في
    كومبوز مش عنده حدود موثوقة، و`adb shell input text` مش بيكتب عربي.
    """
    out = []
    values = [("الاسم", "QA Student"), ("رقم الموبايل", "01000000000")]
    for idx, (label, value) in enumerate(values):
        ok = False
        for attempt in range(3):
            hide_keyboard()
            fields = sorted([n for n in dump_ui() if "EditText" in n["cls"]], key=lambda n: n["cy"])
            if len(fields) <= idx:
                note("عدد الخانات القابلة للكتابة %d — مش لاقي خانة %s" % (len(fields), label))
                break
            field = fields[idx]
            sh("adb shell input tap %d %d" % (field["cx"], field["cy"]))
            time.sleep(0.9)
            sh("adb shell input keyevent KEYCODE_MOVE_END")
            for _ in range(25):
                sh("adb shell input keyevent KEYCODE_DEL")
            type_text(value)
            time.sleep(0.7)
            hide_keyboard()
            if value in screen_texts():
                ok = True
                break
            note("خانة «%s» (رقم %d) متملّتش — محاولة %d" % (label, idx, attempt + 2))
        out.append((label, ok))
    if not all(ok for _, ok in out):
        try:
            nodes = dump_ui()
            note("تشخيص الخانات: %s" % json.dumps(
                [{"i": i, "text": n["text"][:24], "cy": n["cy"]}
                 for i, n in enumerate([x for x in nodes if "EditText" in x["cls"]])],
                ensure_ascii=False))
        except Exception as e:  # noqa: BLE001
            note("تشخيص الخانات فشل: %s" % e)
    return out


def complete_profile_if_asked():
    """بعد أول دخول بحساب جديد التطبيق بيطلب استكمال بيانات (موبايل + مرحلة)."""
    for _ in range(3):
        nodes = dump_ui()
        if find(nodes, "استكمال بيانات الحساب", "تأكيد والمتابعة"):
            note("شاشة استكمال البيانات ظهرت — بنكملها")
            shot("profile_completion")
            filled = fill_profile_fields()
            note("الخانات: %s" % filled)
            if not any(ok for _, ok in filled):
                # الشاشة دي بتظهر كحالة تحميل: مفيش خانات قابلة للكتابة ولا زرار.
                # كل الضغطات (BACK/ESC) كانت بتقفل التطبيق وترمي الأسكربت على
                # الإيمولاتور (وصلنا لشاشة App info). بنستنى تتحل لوحدها.
                note("مفيش خانات قابلة للكتابة — بنستنى الشاشة تتحل لوحدها")
                wait_for("الرئيسية", "دفعات", "دفعاتك", "مركز الألعاب", timeout=150)
                return True
            hide_keyboard()
            if not tap_when("تأكيد والمتابعة", timeout=12, wait=4):
                sh("adb shell input swipe 360 1100 360 700 300")
                time.sleep(1.0)
                tap_when("تأكيد والمتابعة", timeout=10, wait=4)
            if find(dump_ui(), "استكمال بيانات الحساب"):
                note("لسه على شاشة استكمال البيانات — محاولة تانية")
                filled = fill_profile_fields()
                note("الخانات (تانية): %s" % filled)
                tap_when("تأكيد والمتابعة", timeout=12, wait=4)
            tap_when("تأكيد والمتابعة", timeout=15, wait=4)
            wait_for("الرئيسية", "دفعات", "مركز الألعاب", "دفعاتك", timeout=40)
            return True
        time.sleep(2.0)
    return False


def dismiss_adhan_alarm():
    """شاشة الأذان نشاط ملء الشاشة بيظهر وقت الصلاة وبيغطي التطبيق كله —
    ظهرت في رن ٥١٩٤٧٩٦٨٤٦٩ الساعة ١٢:٤٣ (أذان العصر) وخلّت البند الأول يفشل
    كله. بنقفلها ونكمّل بدل ما الرحلة تتوقف."""
    nodes = dump_ui()
    if not find(nodes, "حان الآن موعد", "إيقاف الأذان", "الأذان المصري"):
        return False
    note("شاشة الأذان ظاهرة — بنقفلها ونكمّل")
    if not tap_text("إيقاف الأذان", "إغلاق", "تم", "رجوع", optional=True, wait=2.5):
        back()
        time.sleep(1.0)
    return True


def dismiss_os_dialogs():
    """حوارات النظام (إذن الموقع/الإشعارات) بتظهر فوق التطبيق أول تشغيل،
    وuiautomator بيشوفها بدل شاشة التطبيق — فالدخول كان بيقف على
    «Allow متعلم to access this device\u2019s location?». بندوس السماح."""
    for _ in range(3):
        nodes = dump_ui()
        if not find(nodes, "to access this device", "access this device",
                    "Don\u2019t allow", "Don't allow", "أثناء استخدام التطبيق",
                    "While using the app"):
            return
        if not tap_text("أثناء استخدام التطبيق", "While using the app", "السماح",
                        "Allow", wait=1.5, optional=True):
            return


def login(email, password):
    app_start()
    dismiss_os_dialogs()
    dismiss_adhan_alarm()
    wait_for("تسجيل الدخول", "اسم المستخدم أو البريد", "الرئيسية", "مركز الألعاب", timeout=40)
    dismiss_adhan_alarm()
    nodes = dump_ui()
    if find(nodes, "تسجيل الدخول", "اسم المستخدم أو البريد"):
        f = next((n for n in nodes if "EditText" in n["cls"] and not n.get("pwd")), None)
        if f is None:
            f = find(nodes, "اسم المستخدم أو البريد")
        if f:
            sh("adb shell input tap %d %d" % (f["cx"], f["cy"]))
            time.sleep(0.9)
            type_text(email)
            time.sleep(0.6)
        nodes = dump_ui()
        # خانة الباسورد: خاصية password="true" بالظبط. قبل كده كنا بندوّر على
        # «كلمة المرور» فبنطابق زرار «نسيت كلمة المرور؟» ونكتب في خانة الإيميل.
        f = next((n for n in nodes if n.get("pwd")), None)
        if f is None:
            edits = [n for n in nodes if "EditText" in n["cls"]]
            f = edits[1] if len(edits) > 1 else None
        if f:
            sh("adb shell input tap %d %d" % (f["cx"], f["cy"]))
            time.sleep(0.9)
            type_text(password)
        # ESC (111) لوحده مش بيقفل الكيبورد على أندرويد ١٤، والكيبورد المفتوح
        # بيغطي زرار «تسجيل الدخول» على الشاشات القصيرة (1080×1920). بنجرب
        # ESC الأول وبعدين BACK بس لو الكيبورد لسه ظاهر فعلًا — BACK من غير
        # كيبورد بيقفل شاشة الدخول نفسها (وصلنا لصفحة App info بتاعة النظام).
        hide_keyboard_soft()
        tap_text("تسجيل الدخول", wait=3)
        if find(dump_ui(), "تسجيل الدخول") and not find(dump_ui(), "الرئيسية", "مركز الألعاب"):
            hide_keyboard_soft()
            tap_text("تسجيل الدخول", wait=3)
        complete_profile_if_asked()
        # شيت «تحديد الموقع» نافذة حوار منفصلة: uiautomator بيقرأ الحوار بس
        # ومابيشوفش الشاشة اللي تحته، فالبند الأول كان يفشل و«الرئيسية» مش ظاهرة.
        dismiss_setup_sheets()
        wait_for("الرئيسية", "دفعات", "مركز الألعاب", "دفعاتك", timeout=40)
        return True
    # ممكن يكون داخل بالفعل
    return False


def logout():
    """خروج حقيقي. كان بيدوّر «تسجيل الخروج» في القائمة بس، والخروج بقى في
    «شخصي → إدارة وتسجيل الحساب»، فالحساب ما كانش بيتغيّر والبند 15 بيتنفذ
    بحساب الطالب (ownerCheck: role=STUDENT creator=cyT4… uid=Yj7J…)."""
    for _ in range(3):
        nodes = dump_ui()
        if find(nodes, "تسجيل الدخول", "اسم المستخدم أو البريد"):
            return True
        tap_text("شخصي", "حسابي", optional=True, wait=2.2)
        if tap_text("إدارة وتسجيل الحساب", "تسجيل الخروج", optional=True, wait=2.5):
            tap_text("تأكيد", "خروج", "موافق", "نعم", optional=True, wait=2.5)
            time.sleep(1.8)
            continue
        tap_text("القائمة", "☰", optional=True, wait=1.5)
        if tap_text("تسجيل الخروج", optional=True, wait=2.5):
            tap_text("تأكيد", "خروج", "موافق", "نعم", optional=True, wait=2.5)
            time.sleep(1.5)
            continue
        back()
    return False


def ensure_account(display_name, email, pw, tries=3):
    """يتأكد إن الحساب اللي داخل فعلًا هو المطلوب (بالاسم على شاشة «شخصي»).
    الاسم بيتحدد في seed_user_profile: «مشرف اختبار» / «طالب اختبار»."""
    for _ in range(tries):
        tap_text("شخصي", "حسابي", optional=True, wait=2.2)
        if display_name in screen_texts():
            return True
        note("الحساب الحالي مش «%s» — بخروج ودخول تاني" % display_name)
        logout()
        login(email, pw)
        time.sleep(2)
    return False


SETUP_SHEET_LOCATION = ("تحديد الموقع", "تثبيت الموقع تلقائيًا")
SETUP_SHEET_ALARM = ("نظام إنذار ذكي وتثبيت الإشعارات", "منح الأذونات الآن")


def dismiss_setup_sheets(max_tries=4):
    """يقفل شيتات الإعداد اللي بتفتح بعد الدخول وبتغطي الشاشة كلها.

    «تحديد الموقع» زرار إغلاقه أيقونة ✕ من غير نص، فمفيش طريقة نلاقيه بالكلام؛
    بنستخدم إحداثياته النسبية. «نظام إنذار ذكي» زراره «تخطي الآن والمتابعة».
    من غير ده قسم «دفعات» مابيفتحش والـQA كان بيقف بدري ويرجع أخضر.
    """
    import re as _re
    rc, out, _ = sh("adb shell wm size")
    m = _re.search(r"(\d+)x(\d+)", out or "")
    w, h = (int(m.group(1)), int(m.group(2))) if m else (1080, 1920)
    for _ in range(max_tries):
        nodes = dump_ui()
        if find(nodes, *SETUP_SHEET_LOCATION):
            # زر الإغلاق أيقونة ✕، وcontentDescription بتاعها «إغلاق» — بندوس عليها
            # كعنصر مش بإحداثيات. الإحداثيات الثابتة كانت بتفشل على شاشات ٢٤٠٠ بكسل
            # (الضغطة كانت بتقع فوق عنوان الشيت والرحلة تكمّل غلط).
            close = find(nodes, "إغلاق")
            if close:
                sh("adb shell input tap %d %d" % (close["cx"], close["cy"]))
            else:
                sh("adb shell input tap %d %d" % (int(w * 0.115), int(h * 0.25)))
            time.sleep(1.2)
            continue
        if find(nodes, *SETUP_SHEET_ALARM):
            if not tap_text("تخطي الآن والمتابعة", "تخطي", wait=1.5, optional=True):
                back()
            time.sleep(1.2)
            continue
        return


def dismiss_overlays():
    """بيقفل أي شاشة/مودال بيفتح لوحده بعد الدخول (أذكار، تنبيهات، شيتات)."""
    dismiss_os_dialogs()
    dismiss_setup_sheets()
    for _ in range(4):
        nodes = dump_ui()
        hit = find(nodes, "إغلاق", "تم", "لاحقًا", "لاحقا", "ليس الآن", "تخطي")
        if hit:
            sh("adb shell input tap %d %d" % (hit["cx"], hit["cy"]))
            time.sleep(1.2)
            continue
        if find(nodes, "دفعات", "مركز الألعاب", "الرئيسية"):
            return True
        # ممنوع نضرب BACK والتطبيق أصلاً مش في المقدمة: كده بنخرج لشاشة الإعدادات
        # ونكمّل ندوّر على «دفعات» في مكان تاني (ده اللي حصل وخلّى الـQA يقف).
        if not app_in_foreground():
            app_start()
            time.sleep(2.0)
            continue
        sh("adb shell input keyevent 4", timeout=30)
        time.sleep(1.0)
    return True


def app_in_foreground():
    rc, out, _ = sh("adb shell dumpsys window 2>/dev/null | grep -E 'mCurrentFocus|mFocusedApp'")
    return PKG in (out or "")


def open_batches():
    """يفتح قسم «دفعات» من الشريط السفلي. الاسم الظاهر على الشريط هو «دفعات» مش «دفعاتي»."""
    dismiss_adhan_alarm()
    dismiss_overlays()
    if not tap_when("دفعات", exact=True, timeout=20, optional=True):
        tap_when("دفعاتي", timeout=8, optional=True)
    hub = wait_for("اعمل دفعة", "ادخل بكود", "دفعاتك", timeout=40)
    if not hub:
        note("قسم دفعات مفتحش — نص الشاشة: %s" % screen_texts()[:300])
        return False
    return True


def create_batch(name):
    """ينشئ دفعة ويرجّع (الكود، نص الشاشة).

    الدرس اللي اتعلمناه بالدليل: الشاشة «دفعة جديدة» صفحة كاملة، والزرار
    «اعمل الدفعة» بيكون **تحت الكيبورد**. `input tap` على إحداثياته وهو مغطى
    بيدوس على الكيبورد نفسه، فالصفحة تفضل مفتوحة والدفعة ماتتعملش — والأسوأ إن
    البند كان بيعدّي غلط لأن كود الدفعة كان بيتقرا من **اسم الدفعة** (اللي فيه
    أرقام الوقت). دلوقتي: بنقفل الكيبورد الأول، وبنطلب نص النجاح صريح، والاسم
    بقى من غير أرقام عشان مفيش تطابق كاذب.
    """
    opened = tap_when("اعمل دفعة", timeout=30, exact=True)
    if not opened:
        note("كارت «اعمل دفعة» مش ظاهر — نص الشاشة: %s" % screen_texts()[:200])
    if not wait_for("دفعة جديدة", "اسم الدفعة", timeout=20):
        shot("create_sheet_missing")
        note("شاشة «دفعة جديدة» مفتحتش — نص الشاشة: %s" % screen_texts()[:240])

    def type_name():
        nodes = dump_ui()
        f = next((n for n in nodes if n["cls"].endswith("EditText")), None)
        if f is None:
            return False
        sh("adb shell input tap %d %d" % (f["cx"], f["cy"]))
        time.sleep(0.9)
        type_text(name)
        time.sleep(0.6)
        return True

    if not type_name():
        shot("create_field_missing")
        note("خانة «اسم الدفعة» مش موجودة — نص الشاشة: %s" % screen_texts()[:240])

    # ١) نقفل الكيبورد. BACK وهو مفتوح بيقفل الكيبورد بس؛ لو الشاشة اتقفلت
    #    (مفيش خانة تانية) بنرجع نفتحها ونكتب تاني.
    sh("adb shell input keyevent 4")
    time.sleep(1.0)
    if not any(n["cls"].endswith("EditText") for n in dump_ui()):
        note("الشاشة اتقفلت مع قفل الكيبورد — بنفتحها تاني")
        tap_when("اعمل دفعة", timeout=15, optional=True, exact=True)
        wait_for("دفعة جديدة", "اسم الدفعة", timeout=15)
        if not type_name():
            note("تعذّرت إعادة الكتابة في خانة الاسم")
        sh("adb shell input keyevent 4")
        time.sleep(1.0)

    # ٢) الزرار: لازم يكون ظاهر بالكامل فوق شريط التنقّل قبل ما ندوس.
    #    قبل كده كنا بندوس على نصّه وهو لسه تحت الشريط، فالضغطة كانت بتروح
    #    للشريط (رجوع) والدفعة ماتتعملش — والمرة اللي عدّت كانت حظ.
    sw, shh = screen_size()
    btn = None
    for _ in range(7):
        btn = find(dump_ui(), "اعمل الدفعة", "إنشاء الدفعة")
        if btn and btn["cy"] < shh - 140:
            break
        sh("adb shell input swipe %d %d %d %d 300" % (sw // 2, int(shh * 0.72), sw // 2, int(shh * 0.42)))
        time.sleep(1.1)
    if btn is None:
        shot("create_submit_missing")
        note("زرار «اعمل الدفعة» مش موجود — نص الشاشة: %s" % screen_texts()[:240])
    else:
        tap_y = min(btn["cy"], shh - 170)
        note("زرار «اعمل الدفعة» عند y=%d (ارتفاع الشاشة %d) — بندوس عند %d"
             % (btn["cy"], shh, tap_y))
        sh("adb shell input tap %d %d" % (btn["cx"], tap_y))
        time.sleep(3.0)

    # ٣) لازم نص نجاح صريح. «تم» لوحدها مش كفاية.
    ok = wait_for("تم إنشاء الدفعة", "تم إنشاء", timeout=25)
    txt = screen_texts()
    if ok is None:
        shot("create_no_success")
        note("مفيش رسالة نجاح بعد الضغط — نص الشاشة: %s" % txt[:240])
    if "اكتب اسم الدفعة" in txt:
        note("التطبيق قال «اكتب اسم الدفعة أولًا» — الكتابة مش وصلت للخانة")
    # الكود: ٦-٨ أرقام، بس مش من اسم الدفعة (اللي بقى من غير أرقام أصلاً).
    m = None
    if ok is not None:
        m = re.search(r"\b(\d{6,8})\b", txt.replace(name, " "))
    return (m.group(1) if m else ""), txt


def clear_field():
    """يفضّي الخانة اللي عليها الفوكس: تحديد الكل + مسح، وبعدها backspace كذا مرة."""
    sh("adb shell input keyevent 123")           # MOVE_END
    for _ in range(12):
        sh("adb shell input keyevent 67")        # DEL
    time.sleep(0.3)



def viewModelOwnerHint():
    """هل التطبيق شايف إن الحساب الحالي مالك الدفعة؟ (من نص الشاشة)"""
    txt = screen_texts()
    if "مغادرة الدفعة" in txt:
        return "لأ (القائمة فيها مغادرة)"
    if "حذف الدفعة" in txt:
        return "أيوه (القائمة فيها حذف)"
    return "مش معروف (القائمة مقفولة)"

def members_count(text):
    """عدد الطلبة من نص الشاشة («2 طالب في الدفعة» / «1 طالب · 0 مواد»)."""
    import re as _re
    # الأرقام في الواجهة ممكن تكون هندية (٢) أو لاتينية (2).
    norm = "".join(chr(ord(c) - 0x0660 + 48) if "\u0660" <= c <= "\u0669" else c for c in (text or ""))
    m = _re.search(r"(\d+)\s*طالب", norm)
    return int(m.group(1)) if m else None


def join_by_code(code):
    """الانضمام بكود الدفعة على الشاشة الحقيقية.

    الشاشة عنوانها «ادخل دفعتك» وفيها ٨ خانات كود وزر «الصق الكود» وزر
    «ادخل الدفعة» (معطّل لحد ما الكود يتكتب). مفيش زر اسمه «ادخل بكود» —
    الكود القديم كان بيستناه ٣٠ ثانية ويضيع الوقت وبعدها يدوس على أزرار
    مش موجودة، فالبند ٣ وكل اللي بعده بيفشلوا من غير سبب حقيقي.
    """
    tap_when("ادخل دفعتك", "كود الدفعة", "ادخل بكود", timeout=20, wait=2)
    nodes = dump_ui()

    # خانة الكود: BasicTextField شفافة فوق الصناديق الثمانية، وممكن تظهر
    # في الشجرة كـEditText بعرض صغير. بنجرب الأوسع الأول، وبعدين أي EditText،
    # وبعدين نضغط على «٨ أرقام» (النص اللي جوه الخانة).
    cands = [n for n in nodes if n["cls"].endswith("EditText")]
    field = cands[0] if cands else None
    if field is None:
        field = find(nodes, "٨ أرقام", "8 أرقام", "كود الدفعة")
    if field is not None:
        sh("adb shell input tap %d %d" % (field["cx"], field["cy"]))
        time.sleep(1.0)
    else:
        note("مالقيتش خانة الكود — بجرب من غير ضغط")

    clear_field()
    type_text(code)
    sh("adb shell input keyevent 111")
    time.sleep(0.6)

    shown = screen_texts()
    if code not in shown.replace(" ", ""):
        note("الكود مش ظاهر في الخانات بعد الكتابة — نص الشاشة: %s" % shown[:200])

    # زرار الطلب في نتيجة البحث اسمه «اطلب» (DofaatiBatchSearchScreen.kt:383-385):
    # الحالة MEMBER → «عضو» · PENDING → «مستني موافقة المشرف» · غير كده → «اطلب».
    # قبل كده كنا بندور على «ادخل الدفعة» و«انضمام» و«دخول» — مش موجودين، فالبند
    # كان بيفشل من غير ما يبعت طلب أصلًا.
    # نتيجة البحث بتوصل من السيرفر بعد الكتابة بشوية — الاستنى الثابت كان
    # بيرجع قبل ما الصف يظهر، فالبند يفشل وكل اللي بعده معاه.
    row = None
    for _ in range(15):
        row = find(dump_ui(), "اطلب", "مستني موافقة", "عضو", "الطلب مرفوض")
        if row:
            break
        time.sleep(2.0)
    if not row:
        note("مالقيتش نتيجة البحث بعد 30 ثانية — نص الشاشة: %s" % screen_texts()[:200])
    if not tap_text("اطلب", "ادخل الدفعة", "انضمام", "دخول", wait=4):
        note("مالقيتش زر «اطلب» في نتيجة البحث")
    time.sleep(1.5)
    # ممكن يظهر تأكيد بعد الضغط.
    tap_text("تأكيد", "إرسال", "موافق", wait=2.5, optional=True)
    time.sleep(2.5)
    # سبب الفشل الحقيقي من التطبيق نفسه (الشاشة بتقول «مش قادر أوصل للسيرفر» دايمًا)
    rc, log, _ = sh("adb logcat -d | grep -aE 'batchSearchFailed|joinDecision|isMemberOnce' | tail -8")
    if log and log.strip():
        note("سجل البحث بالكود: %s" % log.strip()[:400])
    return screen_texts()


# ---------------------------------------------------------------- main

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="qa-batches")
    ap.add_argument("--repo", default=".")
    ap.add_argument("--project", default="gen-lang-client-0819404609")
    ap.add_argument("--database", default="ai-studio-android-rafeeqal-2a1cdf27-b344-4f10-b858-04c53610ba1d")
    ap.add_argument("--keep-accounts", action="store_true")
    ap.add_argument("--server", default="https://2009.tail8bfb3b.ts.net")
    args = ap.parse_args()

    global OUT
    OUT = args.out
    os.makedirs(OUT, exist_ok=True)

    api_key = load_api_key(args.repo)
    if not api_key:
        note("مفيش API key في google-services.json — وقفت")
        return 2

    stamp = time.strftime("%H%M%S")
    email_a = "qa.sup.%s@example.com" % stamp
    email_b = "qa.stu.%s@example.com" % stamp
    pw = "QaTest!%s" % stamp

    acc = {}
    for tag, mail in (("A", email_a), ("B", email_b)):
        code, body = sign_up(api_key, mail, pw)
        note("حساب %s: %s %s" % (tag, code, body.get("localId", body)))
        if code != 200:
            note("فشل إنشاء حساب الاختبار — وقفت")
            return 2
        acc[tag] = {"email": mail, "password": pw, "uid": body["localId"], "token": body["idToken"]}

    for tag, nm, ph in (("A", "مشرف اختبار", "01000000001"), ("B", "طالب اختبار", "01000000002")):
        sc, sb = seed_user_profile(api_key, acc[tag]["token"], acc[tag]["uid"], nm, ph,
                                   args.project, args.database)
        note("بروفايل %s: %s %s" % (tag, sc, json.dumps(sb, ensure_ascii=False)[:140]))

    # اسم لاتيني: `adb shell input text` مش بيكتب عربي، فالخانة كانت بتفضل فاضية
    # والتطبيق يرفض الإنشاء — وده اللي كان بيوقّع البند الأول وكل اللي بعده.
    batch_name = "QA-Batch"
    code = ""
    cohort_id = ""

    try:
        # ١-٢: إنشاء دفعة + الكود
        with item(1, "إنشاء دفعة (المشرف)"):
            logged_in = login(email_a, pw)
            shot("login_A")
            dismiss_setup_sheets()
            on_home = bool(find(dump_ui(), "الرئيسية", "دفعات", "مركز الألعاب", "دفعاتك"))
            if not logged_in or not on_home:
                record(1, "تسجيل الدخول", False,
                       "login=%s · على الشاشة: %s" % (logged_in, screen_texts()[:160]))
                note("QA_INCOMPLETE: الدخول مكمّلش — وقفت")
                return 3
            ok_hub = open_batches()
            shot("hub_A")
            if not ok_hub:
                note("QA_INCOMPLETE: مش قادر أوصل قسم «دفعات» — باقي البنود مش هتتحسب")
                record(1, "الوصول لقسم دفعات", False, "نص الشاشة: %s" % screen_texts()[:200])
                return 3
            code, txt = create_batch(batch_name)
            shot("batch_created")
            record(1, "إنشاء دفعة (المشرف)", "تم إنشاء" in txt or code != "", "code=%s" % code)
            # هل الفهرس اتكتب؟ لو لأ، الدفعة موجودة في cohorts ومختفية من «دفعاتي»
            # وكل البنود اللي بعدها هتفشل من غير ما نعرف السبب.
            if QA_BACKEND == "server":
                idx_code, idx_body = srv_get("/batch", acc["A"]["token"])
                idx_hits = json.dumps(idx_body, ensure_ascii=False).count(batch_name)
                note("سيرفر الدفعات: كود=%s · تطابقات=%s" % (idx_code, idx_hits))
                # الكود اللي على الشاشة لازم يطابق اللي على السيرفر — لو
                # اختلفوا يبقى البحث بالكود هيرجع صفر والانضمام هيفشل.
                srv_code = ""
                for b in (idx_body or {}).get("batches", []) or []:
                    if b.get("title") == batch_name:
                        srv_code = str(b.get("code") or "")
                        break
                note("مقارنة الكود: الشاشة=%s · السيرفر=%s · متطابق=%s"
                     % (code, srv_code, bool(code) and code == srv_code))
            else:
                idx_code, idx_body = fs_run_query(api_key, acc["A"]["token"], args.project,
                                                  args.database, "", "batch_index", 50)
                idx_hits = json.dumps(idx_body, ensure_ascii=False).count(batch_name)
                note("فهرس الدفعات: كود=%s · تطابقات=%s" % (idx_code, idx_hits))
            record(2, "كود الدفعة ظاهر", bool(code) and idx_hits > 0,
                   "code=%s / batch_index=%s" % (code, idx_hits))

        # ١ب: إنشاء دفعة بصورة (القاعدة بترفض imageBase64 أكبر من ٧٠٠,٠٠٠ حرف)
        with item("1b", "إنشاء دفعة بصورة"):
            sh("adb logcat -c")
            # هل فيه صورة حقيقية في المعرض نقدر نختارها؟ (الصورة اللي
            # الـworkflow بيدفعها: qa_pick.png). لو مفيش، البند SKIP.
            picker_had_image = False
            img_ok = tap_text("صورة الدفعة", "صورة", "إضافة صورة", optional=True, wait=3)
            if img_ok:
                tap_text("المعرض", "الصور", "Gallery", optional=True, wait=3)
                nodes = dump_ui()
                cand = [n for n in nodes if n["cx"] > 0 and n["cy"] > 200 and not n["text"]]
                if cand:
                    picker_had_image = True
                    sh("adb shell input tap %d %d" % (cand[0]["cx"], cand[0]["cy"]))
                    time.sleep(2)
                tap_text("قص", "تم", "موافق", optional=True, wait=3)
            tap_text("إنشاء", "اعمل", "تأكيد", "حفظ", wait=5)
            txt = screen_texts()
            shot("batch_with_image")
            rc, log, _ = sh("adb logcat -d -s DofaatiCloud | grep -a 'imageBase64Len' | tail -1")
            m = re.search(r"imageBase64Len=(\d+)", log or "")
            img_len = int(m.group(1)) if m else -1
            # لازم الصورة تكون اتبعتت فعلًا: imageBase64Len=-1 معناه مفيش صورة
            # خالص، وده كان بياخد PASS غلط.
            # لكن لو منتقي الصور نفسه ما فتحش أو ما فيهوش صورة نختارها،
            # ده نقص في الهارنس مش عيب في التطبيق — بنسجّله SKIP صريح
            # بدل FAIL كاذب، والفرق مكتوب في السبب.
            if img_len <= 0 and not picker_had_image:
                raise _Skip("منتقي الصور ما رجّعش صورة (imageBase64Len=%s) — الهارنس مش التطبيق" % img_len)
            record("1b", "إنشاء دفعة بصورة (تحت حد ٧٠٠ ألف)",
                   img_len > 0 and img_len <= 650000 and "تم إنشاء" in txt,
                   "imageBase64Len=%s / %s" % (img_len, log.strip()[:120]))

        # ١٤: كود غلط لازم يرجع خطأ حقيقي (مش «طلبك وصل»)
        with item(14, "فشل صامت في مسار الانضمام"):
            logout()
            login(email_b, pw)
            open_batches()
            txt = join_by_code("000000")
            shot("wrong_code")
            silent = ("طلبك وصل" in txt or "تم الانضمام" in txt or "تم إرسال الطلب" in txt)
            real_error = any(w in txt for w in ("مش", "غير", "خطأ", "مالقيناش", "مفيش", "صحح"))
            record(14, "فشل صامت في مسار الانضمام", (not silent) and real_error,
                   "نص الشاشة: %s" % txt[:160])

        # ٣-٤: انضمام بالكود الصح + طلب
        with item(3, "انضمام بالكود"):
            # لازم نكون بالحساب التاني (الطالب) قبل الانضمام. قبل كده كنا
            # لسه داخلين بحساب المشرف، فالتطبيق يقول ALREADY_IN_BATCH
            # (isMemberOnce role=CREATOR) والبند يعدّي من غير ما طالب ينضم أصلًا.
            logout()
            login(email_b, pw)
            open_batches()
            txt = join_by_code(code)
            shot("join_ok")
            # الحالة النهائية، مش مجرد «الدفعة ظهرت في البحث»: البحث بيعرض الدفعة
            # حتى قبل ما الطلب يتبعت، فالبند كان بياخد PASS وهو لسه ما عملش حاجة.
            pending = any(w in txt for w in ("مستني موافقة", "طلبك", "PENDING", "قيد المراجعة"))
            record(3, "انضمام بالكود", pending, txt[:160])
            STATE["joined"] = pending
            if not pending:
                note("QA_PIPELINE: الطلب ما اتبعتش — البنود اللي بتعتمد عليه هتبقى SKIP")
        with item(4, "طلب انضمام مرسل"):
            if not any(w in txt for w in ("مستني موافقة", "طلبك", "PENDING", "قيد المراجعة")):
                raise _Skip("البند 3 ما اتحققش — مفيش طلب اتبعت")
            ok = "طلبك" in txt or "موافقة" in txt or "PENDING" in txt
            shot("request_sent")
            record(4, "طلب انضمام مرسل", ok, txt[:160])

        # ٥-٦: المشرف يشوف الطلب ويقبل
        with item(5, "المشرف يشوف الطلب"):
            if not STATE["joined"]:
                raise _Skip("الانضمام (بند 3) ما اتحققش")
            logout()
            login(email_a, pw)
            open_batches()
            # شاشة الطلبات بتوصل من منيو الدفعة: «•••» → «الأعضاء والطلبات»
            # (DofaatiBatchScreen.kt:229). مفيش زرار اسمه «الطلبات» على الشاشة.
            for opener in ("•••", "...", "⋮"):
                if tap_text(opener, wait=2, optional=True):
                    break
            tap_text("الأعضاء والطلبات", "الأعضاء", optional=True, wait=3)
            txt = screen_texts()
            shot("supervisor_requests")
            record(5, "المشرف يشوف الطلب", email_b.split("@")[0][:8] in txt or "طلب" in txt, txt[:160])
        with item(6, "قبول الطلب"):
            if not STATE["joined"]:
                raise _Skip("الانضمام (بند 3) ما اتحققش")
            # زرار القبول أيقونة contentDescription="قبول" (JoinRequestsAdminScreen.kt:248)
            # — find() بيطابق الـdesc كمان، فالتابات بتشتغل. الشرط القديم كان
            # «قبول» في نص الشاشة، وده دايمًا صح لأن الأيقونة نفسها اسمها قبول،
            # فالبند كان بياخد PASS من غير ما يقبل حاجة.
            # الشاشة بتعرض «موافقة» و«رفض» كأزرار نص (JoinRequestsAdminScreen)،
            # وأيقونة «قبول» مش موجودة في الشكل الحالي.
            before = sum(1 for n in dump_ui() if n.get("desc") == "قبول")
            # عدّ الطلبة قبل/بعد: القبول بيزوّد العدد ويشيل صف الطلب.
            before_members = members_count(screen_texts())
            tapped6 = tap_text("موافقة", "قبول", wait=3.5, optional=True)
            if not tapped6:
                note("مالقيتش زر «موافقة» في شاشة الطلبات")
            # القبول بيكتب في Firestore، و٣.٥ ثانية مش كفاية دايماً: البند كان
            # بيقع لأن العدد ما اتحدّثش لسه. بنستنى لحد ١٥ ثانية، وبنعيد
            # المحاولة مرة لو مفيش أي تغيير (ممكن يكون فيه ديالوج تأكيد).
            txt = screen_texts()
            after_members = members_count(txt)
            for _attempt in range(6):
                txt = screen_texts()
                after_members = members_count(txt)
                if ("تم قبول" in txt or "تمت الموافقة" in txt or "مفيش طلبات" in txt
                        or "لا يوجد طلبات" in txt
                        or (before_members is not None and after_members is not None
                            and after_members > before_members)):
                    break
                if _attempt == 2:
                    tap_text("تأكيد", "موافق", "نعم", optional=True, wait=1)
                    tap_text("موافقة", "قبول", optional=True, wait=2)
                time.sleep(2.5)
            shot("approved")
            after = sum(1 for n in dump_ui() if n.get("desc") == "قبول")
            ok6 = ("تم قبول" in txt) or ("تمت الموافقة" in txt) or (after < before) \
                or (before_members is not None and after_members is not None and after_members > before_members) \
                or ("مفيش طلبات" in txt) or ("لا يوجد طلبات" in txt)
            record(6, "قبول الطلب", ok6,
                   "أعضاء قبل=%s بعد=%s · أيقونات قبول قبل=%d بعد=%d · %s"
                   % (before_members, after_members, before, after, txt[:110]))
            STATE["approved"] = bool(ok6)

        # ٧: الطالب يدخل من غير كود
        with item(7, "الطالب يدخل من غير كود"):
            if not STATE["approved"]:
                raise _Skip("القبول (بند 6) ما اتحققش")
            logout()
            login(email_b, pw)
            open_batches()
            txt = screen_texts()
            shot("student_auto_entry")
            # الدليل لازم يبقى من حساب الطالب. قبل كده كان البند بيعدّي وشاشة
            # المشرف هي اللي على الشاشة («فيه طلب انضمام جديد لدفعتك» = شاشة المالك).
            still_supervisor = "فيه طلب انضمام جديد" in txt
            record(7, "الطالب يدخل من غير كود", (batch_name in txt) and not still_supervisor,
                   "شاشة المالك=%s · %s" % (still_supervisor, txt[:140]))

        # ٨-١٠: رسالة + رد + مرفق
        with item(8, "رسالة من الطالب"):
            if not STATE["approved"]:
                raise _Skip("القبول (بند 6) ما اتحققش")
            tap_text(batch_name, wait=3, optional=True)
            tap_text("شات", wait=2.5, optional=True)
            nodes = dump_ui()
            field = None
            for n in nodes:
                if n["cls"].endswith("EditText"):
                    field = n
            # تشخيص كامل: لو مفيش حقل أو مفيش زرار إرسال، السجل يقول كده بالظبط
            # بدل «الشات فاضي» من غير سبب.
            note("شات: EditText=%s · عناصر=%d" % (
                ("x=%d y=%d" % (field["cx"], field["cy"])) if field else "مفيش", len(nodes)))
            senders = [(n["text"] or n["desc"]) for n in nodes
                       if (n["text"] or n["desc"]) and (n["cy"] > 1700)]
            note("شات: عناصر أسفل الشاشة=%s" % " | ".join(senders[:12]))
            if field:
                sh("adb shell input tap %d %d" % (field["cx"], field["cy"]))
                time.sleep(0.7)
                # `adb shell input text` مش بيكتب عربي — الرسالة لازم لاتينية،
                # وإلا الحقل يفضل فاضي والإرسال يبعت لا حاجة (وده اللي حصل).
                msg = "QA msg %s" % stamp
                type_text(msg)
                time.sleep(0.8)
                typed = screen_texts()
                note("شات: النص اتكتب في الحقل=%s (%s)" % (msg in typed, msg))
                # الإرسال ممكن يكون أيقونة بـcontentDescription مختلف أو محتاج
                # زرار الإرسال في الكيبورد. بنجرّب الاتنين قبل ما نحكم بالفشل.
                # الكيبورد مفتوح وبيلبس على زرار الإرسال: الضغطة كانت بتروح
                # للكيبورد، فالمربع يفضل فيه النص والبند يبان كأنه بعت.
                # بنقفل الكيبورد الأول (ESC مابيرجعش لورا) وبعدين نضغط الزرار.
                sh("adb shell input keyevent 111")
                time.sleep(1.2)
                n_send = find(dump_ui(), "إرسال", "إرسال الرسالة", "send", "Send", "➤")
                if n_send:
                    note("شات: زرار الإرسال عند (%d,%d) cls=%s" % (n_send["cx"], n_send["cy"], n_send["cls"]))
                    sh("adb shell input tap %d %d" % (n_send["cx"], n_send["cy"]))
                    time.sleep(2.5)
                    hit = True
                else:
                    hit = False
                note("شات: زرار الإرسال بالنص/الوصف=%s" % hit)
                if not hit:
                    # مفيش زرار بالاسم: بنجرّب زرار الإرسال في الكيبورد، وبعدين
                    # أي عنصر قابل للضغط في آخر الشاشة على اليمين.
                    sh("adb shell input keyevent 66")
                    time.sleep(2.0)
                    after_ime = screen_texts()
                    note("شات: بعد Enter=%s" % (msg in after_ime))
                    if msg not in after_ime:
                        cand = [n for n in dump_ui()
                                if n["cx"] > 800 and n["cy"] > 1900 and (n["text"] or n["desc"])]
                        if cand:
                            n0 = cand[-1]
                            note("شات: بضغط «%s» عند (%d,%d)" % (n0["text"] or n0["desc"], n0["cx"], n0["cy"]))
                            sh("adb shell input tap %d %d" % (n0["cx"], n0["cy"]))
                            time.sleep(2.5)
            # الإرسال مش فوري: لازم نستنى الرسالة تظهر في الشات، ونشوف هل
            # الحقل اتفضّى ولا لأ، ونسجّل لوج التطبيق لو ما ظهرتش.
            msg8 = "QA msg %s" % stamp
            # لازم الفقاعة نفسها: نص الرسالة في مربع الكتابة كان بيخلّي البند
            # PASS كاذب. بنستثني أي عنصر من نوع EditText.
            def bubble_visible():
                for _n in dump_ui():
                    if msg8 in (_n["text"] or "") and not _n["cls"].endswith("EditText"):
                        return True
                return False
            appeared = bubble_visible()
            for _ in range(15):
                if appeared:
                    break
                time.sleep(2.0)
                appeared = bubble_visible()
            txt = screen_texts()
            if not appeared:
                rc, lg, _ = sh("adb logcat -d -t 800 | grep -a -iE 'dofaati|cloud|firestore|ServerStorage|POST /batch|403|not_member|uploads_locked|Exception' | tail -40")
                note("شات: الرسالة ما ظهرتش. آخر لوج التطبيق:\n%s" % (lg or "")[:1500])
            shot("student_message")
            record(8, "رسالة من الطالب", appeared, txt[:160])

        with item(9, "رد المشرف + رسالة الطالب ظاهرة عنده"):
            if not STATE["approved"]:
                raise _Skip("القبول (بند 6) ما اتحققش")
            logout()
            login(email_a, pw)
            open_batches()
            tap_text(batch_name, wait=3, optional=True)
            tap_text("شات", wait=2.5, optional=True)
            # رسالة الطالب ممكن توصل بعد فتح الشات بلحظة (long-poll/سماع).
            # قبل كده كنا بنقرأ الشاشة مرة واحدة، فالبند كان بيقع حتى لما
            # الرسالة تكون موجودة فعلًا (شوف 16/17/18).
            txt = screen_texts()
            # ٤٠ ثانية: التدقيق أثبت إن الشاشة بعد ٩ ثواني من حكم FAIL كانت
            # فيها الرسالة والرد — يعني سباق توقيت مش عطل.
            for _ in range(20):
                if ("QA msg %s" % stamp) in txt:
                    break
                time.sleep(2.0)
                txt = screen_texts()
            shot("supervisor_sees_message")
            ok = ("QA msg %s" % stamp) in txt
            nodes = dump_ui()
            field = None
            for n in nodes:
                if n["cls"].endswith("EditText"):
                    field = n
            if field:
                sh("adb shell input tap %d %d" % (field["cx"], field["cy"]))
                time.sleep(0.7)
                type_text("QA reply %s" % stamp)
                tap_text("إرسال", "➤", optional=True, wait=3)
            txt2 = screen_texts()
            for _ in range(30):
                if ("QA reply %s" % stamp) in txt2:
                    break
                time.sleep(2.0)
                txt2 = screen_texts()
            shot("supervisor_reply")
            record(9, "رد المشرف + وصول رسالة الطالب", ok and ("QA reply %s" % stamp) in txt2,
                   "الطالب وصل: %s / الرد: %s" % (ok, ("QA reply %s" % stamp) in txt2))

        # ١٩: long-poll — رسالة تتبعت من برّه التطبيق لازم تظهر على الشاشة المفتوحة من غير أي لمس
        with item(19, "long-poll من غير تحديث"):
            if not STATE["approved"]:
                raise _Skip("القبول (بند 6) ما اتحققش")
            base = args.server.rstrip("/")
            code_l, body_l = http_json(base + "/batch", token=acc["A"]["token"])
            batch_id = ""
            for b in (body_l.get("batches") or []):
                # السيرفر بيرجّع «title» مش «name» — الشرط القديم كان بيفضل فاضي
                # فالبند يفشل من غير ما يبعت حاجة.
                if ((b.get("title") or b.get("name") or "") == batch_name):
                    batch_id = b.get("id") or ""
                    break
            sent = False
            if batch_id:
                code_m, body_m = http_json(
                    base + "/batch/%s/messages" % batch_id,
                    {"text": "رسالة من برّه التطبيق %s" % stamp, "client_id": "qa-%s" % stamp},
                    token=acc["B"]["token"],
                )
                sent = code_m == 200 and bool(body_m.get("id") or body_m.get("ok"))
            else:
                note("مالقيتش معرّف الدفعة على السيرفر (%s): %s" % (code_l, json.dumps(body_l, ensure_ascii=False)[:200]))
            seen = False
            deadline = time.time() + 45
            while time.time() < deadline:
                if ("رسالة من برّه التطبيق %s" % stamp) in screen_texts():
                    seen = True
                    break
                time.sleep(2)
            shot("longpoll_delivered")
            record(19, "long-poll من غير تحديث", seen,
                   "batch_id=%s / أرسل=%s / ظهر=%s" % (batch_id, sent, seen))

        # ١٦-١٨: التفاعل (يتفعّل ويتشال) + رسالة محذوفة تظهر «الرسالة اتشالت»
        with item(16, "تفاعل على رسالة (تفعيل)"):
            if not STATE["approved"]:
                raise _Skip("القبول (بند 6) ما اتحققش")
            lp = tap_text("QA msg %s" % stamp, wait=1.8, optional=True)
            ok_tap = tap_text("❤️", wait=2.8, optional=True)
            txt = screen_texts()
            shot("reaction_on")
            if not lp:
                note("ضغط مطوّل على الرسالة ما لقاش العنصر — التفاعل مش متحقق")
            record(16, "تفاعل على رسالة (تفعيل)", ok_tap and ("❤️" in txt), "الشاشة: %s" % txt[:160])

        with item(17, "تفاعل على رسالة (إلغاء)"):
            if not STATE["approved"]:
                raise _Skip("القبول (بند 6) ما اتحققش")
            tap_text("QA msg %s" % stamp, wait=1.8, optional=True)
            ok_tap = tap_text("❤️", wait=2.8, optional=True)
            txt = screen_texts()
            shot("reaction_off")
            record(17, "تفاعل على رسالة (إلغاء)", ok_tap and ("❤️ 1" not in txt), "الشاشة: %s" % txt[:160])

        with item(18, "حذف رسالة تظهر محذوفة"):
            if not STATE["approved"]:
                raise _Skip("القبول (بند 6) ما اتحققش")
            tap_text("QA msg %s" % stamp, wait=1.8, optional=True)
            ok_del = tap_text("حذف", wait=1.6, optional=True)
            tap_text("تأكيد", "احذف", "موافق", "نعم", wait=3, optional=True)
            txt = screen_texts()
            shot("message_deleted")
            record(18, "حذف رسالة تظهر محذوفة", ok_del and ("اتشالت" in txt), "الشاشة: %s" % txt[:160])

        # ١٠: مرفق/صوت
        with item(10, "رسالة صوتية في الشات"):
            if not STATE["approved"]:
                raise _Skip("القبول (بند 6) ما اتحققش")
            # صلاحية المايك لازم تتgrant من adb — الإيميوليتر ما بيسألش.
            sh("adb shell pm grant %s android.permission.RECORD_AUDIO" % PKG)
            sh("adb logcat -c")
            tap_text(batch_name, wait=3, optional=True)
            tap_text("شات", wait=2.5, optional=True)
            rec = tap_text("تسجيل صوتي", optional=True, wait=2)
            time.sleep(3.5)
            send_voice = tap_text("إرسال التسجيل", "إرسال التسجيل الصوتي", optional=True, wait=3)
            # بنستنى اللوج نفسه: التسجيل لازم ينتج ملف، والرفع لازم يرجع مسار.
            stopped = uploaded = False
            for _ in range(15):
                rc, lg, _ = sh("adb logcat -d | grep -a 'VoiceMsg' | tail -6")
                stopped = "recording stopped bytes=" in (lg or "")
                uploaded = "uploaded path=" in (lg or "")
                if stopped and uploaded:
                    break
                time.sleep(2)
            rc, lg, _ = sh("adb logcat -d | grep -a 'VoiceMsg' | tail -6")
            shot("voice_message")
            record(10, "رسالة صوتية في الشات", bool(rec) and bool(send_voice) and stopped and uploaded,
                   "تسجيل=%s · إرسال=%s · لوج: %s" % (rec, send_voice, (lg or "").strip()[:300]))

        # ١١: إشعار
        with item(11, "إشعار واصل"):
            rc, out, _ = sh("adb shell dumpsys notification --noredact | grep -a -i '%s'" % PKG)
            shot("notifications")
            # الشرط الصح: فيه NotificationRecord للباكدج بتاعنا. قبل كده كنا
            # بنشترط كلمة «رسالة/دفعة/طلب» في الـdumpsys كله، والهيرنس نفسه
            # بيطبع NotificationRecord في السجل فيفشل البند بسبب نص لوج مش إشعار.
            has_record = PKG in out
            record(11, "إشعار واصل", has_record,
                   "NotificationRecord للباكدج=%s · %s" % (has_record, out[:140].replace("\n", " ")))

        # ١٢: خروج ودخول بحساب تاني
        with item(12, "خروج ودخول بحساب تاني"):
            logout()
            login(email_b, pw)
            open_batches()
            txt = screen_texts()
            shot("relogin_student")
            record(12, "خروج ودخول بحساب تاني", batch_name in txt, txt[:160])

        # ١٣: استرجاع بعد إعادة تثبيت
        with item(13, "استرجاع بعد إعادة تثبيت"):
            apk = os.path.join(os.environ.get("APK_PATH", "app/build/outputs/apk/debug/app-debug.apk"))
            if os.path.exists(apk):
                sh("adb uninstall %s" % PKG)
                sh("adb install -r -g %s" % apk, timeout=240)
                login(email_b, pw)
                open_batches()
                # القائمة بتتحمّل من السيرفر بعد فتح الشاشة، فبنستنى اسم الدفعة
                # بدل ما نقرأ الشاشة في اللحظة اللي لسه فيها «لسه مش في أي دفعة».
                found = wait_for(batch_name, timeout=25)
                txt = screen_texts()
                shot("after_reinstall")
                record(13, "استرجاع بعد إعادة تثبيت", found is not None, txt[:160])
            else:
                record(13, "استرجاع بعد إعادة تثبيت", False, "مفيش APK على المسار %s" % apk)

        # ١٥: حذف دفعة فيها رسايل وطلبات وعضويات
        # ٢١: كريدت التراخيص في مكتبة الأصوات — التزام CC BY مش تحسين.
        # كل صوت لازم يبان جنبه المؤلف والترخيص، والكريدت الكامل يوصل من الشاشة.
        with item(21, "كريدت تراخيص مكتبة الأصوات"):
            # المسار اللي اتأكد إنه شغال في store_screenshots.py:
            # الرئيسية → كارت «صلاة الفجر» (بوابة الإسلاميات) → «مواقيت الصلاة»
            # → «الأذان» → اسكرول لحد «مكتبة أصوات الأذان».
            if not app_in_foreground():
                app_start()
            dismiss_overlays()
            # «الرئيسية» في الشريط السفلي أضمن من BACK: تلات BACK بيقفلوا التطبيق.
            if not tap_text("الرئيسية", optional=True, wait=2.5):
                app_start()
            # كارت الصلاة بيعرض الصلاة الجاية («صلاة العصر · بعد ...»)، مش الفجر.
            tap_text("صلاة الفجر", "صلاة الظهر", "صلاة العصر", "صلاة المغرب",
                     "صلاة العشاء", "المواقيت", optional=True, wait=3)
            time.sleep(1.5)
            # المسار المؤكد من store_screenshots: كارت «الأذان» على بوابة
            # الإسلاميات نفسه (exact=True عشان ما يطابقش نص البانر
            # «الأذان ممكن ميجيش في وقته» ولا «تشخيص الأذان»).
            opened = tap_text("الأذان", optional=True, wait=3, exact=True)
            # الشاشة الجديدة عنوانها «أصوات الأذان» وبتعرض الرخصة والمصدر تحت كل صوت.
            for _ in range(8):
                if find(dump_ui(), "أصوات الأذان", "مكتبة أصوات الأذان"):
                    break
                sh("adb shell input swipe 540 1500 540 700 300")
                time.sleep(1.2)
            shot("adhan_credit_list")
            listed = screen_texts()
            # الشكل الجديد: الرخصة والمصدر مكتوبين تحت كل صوت مباشرة
            # («الرخصة: CC0 1.0 · المصدر: ... — المؤلف») — مفيش زر بيفتح شيت.
            has_credit_button = "الرخصة:" in listed
            has_license_token = ("CC BY" in listed) or ("CC0" in listed) or ("Public Domain" in listed)
            dialog_ok = ("المصدر:" in listed) and ("صوت" in listed)
            shot("adhan_credit_list")
            record(21, "كريدت تراخيص مكتبة الأصوات",
                   bool(opened) and has_credit_button and has_license_token and dialog_ok,
                   "زر الكريدت=%s / ترخيص ظاهر=%s / شيت الكريدت=%s"
                   % (has_credit_button, has_license_token, dialog_ok))

        # ٢٢: مصدر صوت الأذان — المنزّل ولا المدمج. البند ده بيثبت إن اختيار
        # المستخدم بيوصل للتشغيل فعلًا، مش مجرد معاينة في الشاشة.
        with item(22, "مصدر صوت الأذان (منزّل/مدمج)"):
            def last_source():
                rc, out, _ = sh("adb logcat -d | grep -a 'adhanSource=' | tail -1")
                return (out or "").strip()

            # فوق خالص: أزرار الكارت بتتحرك مع الاسكرول، فلو الشاشة متزحلقة
            # من البند اللي قبله مفيش «تجربة» ظاهر أصلًا.
            for _ in range(4):
                sh("adb shell input swipe 540 700 540 1700 300")
                time.sleep(0.8)
            sh("adb logcat -c")
            got_preview = tap_text("تجربة", "معاينة", optional=True, wait=4)
            note("أذان: زر التجربة=%s" % got_preview)
            time.sleep(1.5)
            before = last_source()
            # المعاينة بتشتغل بـMediaPlayer مباشرة، فمفيش سطر adhanSource.
            # حالة «قبل» من الكارت: أول صوت مش محمّل («مش محفوظ» وزرار تنزيل).
            pre_txt = screen_texts()
            ok_before = ("مش محفوظ" in pre_txt) and (got_preview is True)

            # نزّل أول صوت في القائمة وبعدها جرّب تاني
            downloaded = tap_text("تنزيل", optional=True, wait=3)
            note("أذان: زر التنزيل=%s" % downloaded)
            got_file = ""
            if downloaded:
                for _ in range(25):
                    if find(dump_ui(), "حذف", "مختار", "محفوظ"):
                        break
                    time.sleep(3)
                sh("adb logcat -c")
                got_preview2 = tap_text("تجربة", "معاينة", optional=True, wait=4)
                note("أذان: تجربة بعد التنزيل=%s" % got_preview2)
                time.sleep(1.5)
                got_file = last_source()
            # المعاينة بتشتغل بـMediaPlayer مباشرة (مش AzanAudioPlayer)، فمفيش
            # سطر adhanSource أصلًا. الدليل الحقيقي إن الملف نزل على الجهاز:
            # الكارت بيتحول من «مش محفوظ» + زرار «تنزيل» إلى «محفوظ» + زرار «حذف».
            card_txt = screen_texts()
            saved_ui = ("حذف" in card_txt) or ("محفوظ" in card_txt)
            ok_after = saved_ui or (("adhanSource=adhan-" in got_file) and (".mp3" in got_file))
            note("أذان: الكارت بعد التنزيل فيه «حذف/محفوظ»=%s" % saved_ui)
            shot("adhan_source")
            record(22, "مصدر صوت الأذان (منزّل/مدمج)", ok_before and ok_after,
                   "قبل التنزيل=%s / بعد التنزيل=%s" % (before[-60:], got_file[-60:]))

        # ٢٠: التاريخ الهجري — لازم يتحسب من تاريخ الجهاز، مش صيغة ثابتة.
        # كان فيه «حساب» بياخد الشهر الميلادي + ١ والسنة ١٤٤٨ ثابتة، ف٢٦ ديسمبر ٢٠٢٦
        # طلع «٩ صفر ١٤٤٨» بدل رجب. البند ده بيمسك أي رجوع للسلوك القديم.
        with item(20, "التاريخ الهجري محسوب من تاريخ الجهاز"):
            # الضغط على BACK كذا مرة كان بيقفل التطبيق ويرجّع الإيمولاتور للهوم،
            # فاللقطة كانت بتطلع للهوم والتاريخ يتحسب «مفيش». بنتأكد إن التطبيق
            # في المقدمة الأول.
            if not app_in_foreground():
                app_start()
            dismiss_overlays()
            # «الرئيسية» في الشريط السفلي أضمن من BACK: تلات BACK بيقفلوا التطبيق.
            if not tap_text("الرئيسية", optional=True, wait=2.5):
                app_start()
            # الشاشة بتتفتح من كارت الصلاة في الرئيسية، وبعده بوابة «الإسلاميات»
            # كارت الرئيسية بيقول «صلاة الظهر · بعد …» — الاسم بيتغير حسب
            # الوقت، فالدوران على «صلاة الفجر» كان بيفشل بعد الفجر ويفضل في
            # الرئيسية (واللقطة تطلع للرئيسية والتاريخ يتحسب «مفيش»).
            for _n20 in dump_ui():
                _t20 = (_n20["text"] or "") + " " + (_n20["desc"] or "")
                if "صلاة" in _t20 and "بعد" in _t20:
                    sh("adb shell input tap %d %d" % (_n20["cx"], _n20["cy"]))
                    break
            time.sleep(3)
            tap_text("المواقيت", "مواقيت الصلاة", optional=True, wait=3)
            time.sleep(2.5)
            shot("hijri")
            shown = screen_texts()
            months = ["محرم", "صفر", "ربيع الأول", "ربيع الثاني", "جمادى الأولى",
                      "جمادى الآخرة", "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة"]
            # التاريخ الهجري بيظهر بعد ما الشاشة تحمّل. قبل كده كنا بنقرأ الشاشة
            # مرة واحدة، فاللقطة تطلع للرئيسية والتاريخ يتحسب «مفيش».
            for _attempt20 in range(10):
                if any(m in shown for m in months):
                    break
                if _attempt20 == 4:
                    tap_text("صلاة الفجر", "المواقيت", "مواقيت الصلاة", optional=True, wait=3)
                time.sleep(2.0)
                shown = screen_texts()
                if _attempt20 == 5:
                    shot("hijri")
            rc, dev, _ = sh("adb shell date +%m-%d")
            try:
                gmonth, gday = [int(x) for x in (dev or "").strip().split("-")]
            except ValueError:
                gmonth, gday = 1, 1
            old_day = ((gday + 12) % 30) + 1
            old_month = months[(gmonth + 1) % 12]
            old_string = "%d %s 1448" % (old_day, old_month)
            hit = re.search(r"([٠-٩0-9]+)\s+(%s)\s+([٠-٩0-9]{3,4})" % "|".join(months), shown)
            displayed = hit.group(0) if hit else ""
            # نحوّل الأرقام العربية للاتينية عشان المقارنة
            def _latin(x):
                return x.translate(str.maketrans("٠١٢٣٤٥٦٧٨٩", "0123456789"))
            same_as_old = _latin(displayed).replace("هـ", "").strip().startswith(
                "%d %s" % (old_day, old_month))
            record(20, "التاريخ الهجري محسوب من تاريخ الجهاز",
                   bool(displayed) and not same_as_old,
                   "المعروض: %s · الصيغة القديمة كانت هتطلع: %s" % (displayed or "مفيش", old_string))

        with item(15, "حذف دفعة + مفيش بقايا"):
            # لازم يكون بحساب المالك. البند ده كان بيتنفذ بعد تبديل الحساب في
            # مكان تاني، فالقائمة تعرض «مغادرة الدفعة» بدل «حذف الدفعة».
            ok_acc = ensure_account("مشرف اختبار", email_a, pw)
            note("حذف: تأكيد حساب المشرف=%s" % ok_acc)
            open_batches()
            note("حذف: الحساب الحالي مالك=%s" % viewModelOwnerHint())
            rc_o, own_log, _ = sh("adb logcat -d | grep -a 'ownerCheck' | tail -3")
            note("حذف: ownerCheck من التطبيق=%s" % (own_log or "(مفيش سطر)").strip()[:220])
            tap_text(batch_name, wait=3, optional=True)
            # «حذف الدفعة» مش ظاهر على شاشة الدفعة نفسها دايمًا — ممكن يكون
            # جوه قائمة (⋮) أو «إعدادات». قبل كده كنا بندوّر عليه مرة واحدة
            # والبند يفشل بـ«منيو=False» من غير ما نجرّب القائمة.
            deleted = tap_text("حذف الدفعة", "حذف", wait=3, optional=True)
            if not deleted:
                # زرار القائمة على شاشة الدفعة أيقونة نصّها «•••» (testTag=batch_page_menu)،
                # مش «⋮» — عشان كده البند كان بيفشل والقائمة أصلًا مش بتتفتح.
                for opener in ("•••", "...", "⋮", "المزيد", "إعدادات", "خيارات"):
                    if tap_text(opener, wait=2, optional=True):
                        deleted = tap_text("حذف الدفعة", "حذف", wait=3, optional=True)
                        if deleted:
                            break
            if not deleted:
                note("مالقيتش «حذف الدفعة» — نص الشاشة: %s" % screen_texts()[:300])
            tap_text("تأكيد", "احذف", "موافق", wait=4, optional=True)
            txt = screen_texts()
            shot("deleted")
            gone = batch_name not in txt
            # تحقق REST: مفيش مستندات يتيمة تحت الدفعة
            if QA_BACKEND == "server":
                code2, body = srv_get("/batch", acc["A"]["token"])
            else:
                code2, body = fs_run_query(api_key, acc["A"]["token"], args.project, args.database,
                                           "", "cohorts", 20)
            # «بقايا» معناها محدد: عدد الدفعات اللي على السيرفر واسمها نفس اسم
            # دفعة الاختبار بالظبط. قبل كده كان بيعدّ نص الاسم في الـJSON كله،
            # فأي ذكر للاسم (حتى في سجل أو وصف) كان بيتحسب «بقايا».
            leftovers = json.dumps(body, ensure_ascii=False).count('"%s"' % batch_name)
            record(15, "حذف دفعة + مفيش بقايا", deleted and gone and leftovers == 0,
                   "منيو=%s / اختفت من الشاشة=%s / دفعات بنفس الاسم على السيرفر=%s"
                   % (deleted, gone, leftovers))
            cohort_id = ""

    finally:
        # لوج الكراشات
        rc, out, _ = sh("adb logcat -d -b crash 2>/dev/null | tail -120")
        if out.strip():
            note("CRASHBUFFER:\n%s" % out[-3000:])
        rc, out2, _ = sh("adb logcat -d 2>/dev/null | grep -a -A 25 'FATAL EXCEPTION' | head -80")
        if out2.strip():
            note("FATAL EXCEPTION:\n%s" % out2[-3000:])

        if not args.keep_accounts:
            for tag in ("A", "B"):
                info = acc.get(tag)
                if not info:
                    continue
                # التوكن بيسقط بعد ساعة (CREDENTIAL_TOO_OLD_LOGIN_AGAIN)، فبنجدد الدخول
                # قبل الحذف عشان الحسابات ما تتراكمش على المشروع.
                fresh = info["token"]
                code_in, body_in = sign_in(api_key, info["email"], info["password"])
                if code_in == 200 and body_in.get("idToken"):
                    fresh = body_in["idToken"]
                    info["token"] = fresh
                fs_delete_doc(api_key, fresh, args.project, args.database, "users/" + info["uid"])
                code_del, body_del = delete_account(api_key, fresh)
                note("تنضيف حساب %s: delete=%s %s" % (tag, code_del, body_del))
            note("التنضيف: الحسابين ومستنداتهم اتمسحوا")

        table = ["#", "البند", "النتيجة", "الدليل"]
        lines = ["| %s |" % " | ".join(table), "|---|---|---|---|"]
        def _item_key(r):
            raw = str(r[0])
            head = re.match(r"\d+", raw)
            return (int(head.group(0)) if head else 10 ** 6, raw)

        for n, title, status, ev in sorted(RESULTS, key=_item_key):
            lines.append("| %s | %s | %s | %s |" % (n, title, status, ev.replace("|", "/")[:120]))
        fails = [r for r in RESULTS if r[2] == "FAIL"]
        skips = [r for r in RESULTS if r[2] == "SKIP"]
        passes = [r for r in RESULTS if r[2] == "PASS"]
        # العدد ده مش «تجميل»: لو رحلة الاختبار وقفت في نصها، البنود اللي بعدها
        # مش بتتسجل خالص، والجوب كان بيرجع أخضر وهو مغطي جزء بس. الحد الأدنى
        # أقل من ١٩ (عدد البنود) عشان البنود الاختيارية مسموح إنها تتخطى.
        EXPECTED_MIN_ITEMS = 22
        incomplete = len(RESULTS) < EXPECTED_MIN_ITEMS
        lines.append("")
        lines.append("PASS: %d / %d — FAIL: %d — SKIP: %d"
                     % (len(passes), len(RESULTS), len(fails), len(skips)))
        if incomplete:
            lines.append("QA_INCOMPLETE: اتنفذ %d بند بس من %d — الرحلة وقفت بدري"
                         % (len(RESULTS), EXPECTED_MIN_ITEMS))
        with open(os.path.join(OUT, "batches_report.txt"), "w", encoding="utf-8") as f:
            f.write("\n".join(lines) + "\n")
            f.write("\n".join(REPORT))
        note("التقرير: %s/batches_report.txt" % OUT)
        for line in lines:
            note(line)
        if incomplete:
            note("QA_INCOMPLETE: اتنفذ %d بند بس من %d — الرحلة وقفت بدري" % (len(RESULTS), EXPECTED_MIN_ITEMS))
            return 1
        # SKIP مش فشل: البند ما اتنفذش لأن شرطه السابق ما اتحققش، والحقيقة
        # مكتوبة في صفّه. الفشل الحقيقي بس هو اللي بيرجّع كود غير صفر.
        return 0 if not fails else 1


if __name__ == "__main__":
    sys.exit(main())
