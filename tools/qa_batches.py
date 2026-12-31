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
import hashlib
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

# مين الحساب اللي مسجل على الجهاز دلوقتي. الهارنس كان بيفترض إن `logout`
# نجح، ولو مالقاش زر الخروج بيفضل على نفس الحساب — فبند ٣ (الانضمام) كان
# بيتنفّذ بحساب المشرف نفسه ويطلع «already=true» وكل اللي بعده يقع.
CURRENT_EMAIL = [""]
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

# الجهاز اللي الأوامر بتتنفّذ عليه. فاضي = الجهاز الوحيد (زي ما كان).
# سكربت المكالمة بيغيّره بين إيموليترين، فكل أوامر adb لازم تعدّي من هنا.
DEVICE = [""]


def sh(cmd, timeout=90, binary=False):
    if DEVICE[0] and cmd.startswith("adb ") and (" -s " not in cmd[:20]):
        cmd = "adb -s " + DEVICE[0] + " " + cmd[4:]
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


_LAST_SHOT_HASH = [""]
SHOT_PREFIX = ""


def shot(name):
    SHOT_N[0] += 1
    os.makedirs(OUT, exist_ok=True)
    path = os.path.join(OUT, "%s%02d_%s.png" % (SHOT_PREFIX, SHOT_N[0], re.sub(r"[^A-Za-z0-9_.-]+", "_", name)))
    # رن ٤١: `account` و`onboarding` لسه من غير ملف. بنجرّب مسارين وبنطبع
    # نتيجة screencap على الجهاز نفسه (`ls -l`) عشان نعرف: الملف اتعمل وضاع
    # في السحب، ولا screencap فشل من الأصل.
    ok = False
    for attempt in range(2):
        # (أ) تحويل مباشر
        rc1, _out1, err1 = sh("adb exec-out screencap -p > '%s'" % path, timeout=30)
        if os.path.exists(path) and os.path.getsize(path) > 5000:
            ok = True
            break
        # (ب) على الجهاز ثم سحب
        sh("adb shell screencap -p /data/local/tmp/qa_shot.png", timeout=30)
        _rc_ls, ls_out, _e = sh("adb shell ls -l /data/local/tmp/qa_shot.png", timeout=15)
        note("SHOT LS %s: %s" % (name, (ls_out or "").strip()[:90]))
        sh("adb pull /data/local/tmp/qa_shot.png '%s'" % path, timeout=15)
        if os.path.exists(path) and os.path.getsize(path) > 5000:
            ok = True
            break
        note("SHOT RETRY %s (محاولة %d) rc1=%s %s" % (name, attempt + 1, rc1, (err1 or "").strip()[:60]))
        time.sleep(1.2)
    if not ok:
        note("SHOT FAILED %s — المسارين ما كتبوش ملف أكبر من ٥ ك.ب" % name)
        return None
    with open(path, "rb") as f:
        data = f.read()
    digest = hashlib.sha1(data).hexdigest()
    if digest == _LAST_SHOT_HASH[0]:
        note("SHOT DUPLICATE %s — نفس الشاشة اللي قبلها" % name)
        dup = path.replace(".png", "_DUPLICATE.png")
        os.replace(path, dup)
        path = dup
    _LAST_SHOT_HASH[0] = digest
    note("SHOT %s" % path)
    return path

def dump_ui():
    """شجرة الـUI. uiautomator بيرجع شجرة ناقصة أحيانًا (شاشة كاملة من غير أي
    عنصر قابل للكتابة) — فبنعتبر أي نتيجة أقل من ٣ عناصر فاشلة وبنعيد.

    كل عنصر بيحمل كمان أبعاده (w/h) و`clickable`/`enabled`/`visible` ورقم
    الأب. السبب: بعض النصوص بترجع بأبعاد صفرية `[0,0][0,0]` — زي زرار
    «اعمل الدفعة» جوه الـLazyColumn — والضغط على مركزها بيروح لـ(0,0) في
    الستاتس بار ومفيش حاجة بتحصل. شوف qa-batches/03_create_tap_dead.png.
    """
    for attempt in range(3):
        if attempt % 2 == 0:
            sh("adb shell uiautomator dump /sdcard/qa_ui.xml", timeout=15)
            rc, xml, _ = sh("adb shell cat /sdcard/qa_ui.xml", timeout=15)
        else:
            rc, xml, _ = sh("adb exec-out uiautomator dump /dev/tty", timeout=20)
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

            def walk(el, parent):
                idx = len(nodes)
                b = el.get("bounds") or ""
                m = re.findall(r"\d+", b)
                x1 = y1 = x2 = y2 = 0
                if len(m) == 4:
                    x1, y1, x2, y2 = map(int, m)
                nodes.append({
                    "text": (el.get("text") or "").strip(),
                    "desc": (el.get("content-desc") or "").strip(),
                    # testTag بيوصل هنا كـ«package:id/btn_join_with_code» لما
                    # التطبيق يفعّل testTagsAsResourceId.
                    "res": (el.get("resource-id") or ""),
                    "cls": el.get("class") or "",
                    "pwd": (el.get("password") or "") == "true",
                    "clickable": (el.get("clickable") or "") == "true",
                    "enabled": (el.get("enabled") or "true") == "true",
                    "visible": (el.get("visible-to-user") or "true") == "true",
                    "cx": (x1 + x2) // 2,
                    "cy": (y1 + y2) // 2,
                    "w": x2 - x1,
                    "h": y2 - y1,
                    "parent": parent,
                })
                for ch in list(el):
                    walk(ch, idx)

            walk(root, None)
            if len(nodes) >= 3 or attempt >= 3:
                return nodes
        time.sleep(1.2)
    return []


def is_real(n):
    """عنصر ليه مساحة على الشاشة فعلًا (مش [0,0][0,0])."""
    return bool(n) and n.get("w", 0) > 0 and n.get("h", 0) > 0 and n.get("visible", True)


def point_inside_button(nodes, n, max_h=420):
    """نقطة الضغط الحقيقية للزر نفسه، مش للأب الكبير اللي حواليه.

    الدرس: `resolve_point` بيرجع أول أب بحجم حقيقي، ولو الزر نفسه جه من شجرة
    السيمانتكس بأبعاد صفرية، أول أب حقيقي ممكن يكون **القايمة كلها** — ومركزها
    نص الشاشة. النتيجة إن `input tap` بيروح على نص الفورم (y≈1263 من ٢٤٠٠)
    والزر تحت خالص عند ٢٣٤٠، فالضغطة مابتوصلش والطلب مابيتنفّذش، والرن يقول
    «الضغطة مش واصلة للزر» وهو مش عارف إنه داس في المكان الغلط.
    الحل: نمشي في السلسلة وناخد أول عنصر ارتفاعه بين ٤٠ وmax_h بكسل — الزر
    ٥٢dp ≈ ١٣٠-٢٠٠ بكسل — وبنفضّل القابل للضغط.
    """
    if n is None:
        return None
    chain = []
    cur, hops = n, 0
    while cur is not None and hops < 12:
        chain.append(cur)
        p = cur.get("parent")
        cur = nodes[p] if isinstance(p, int) and 0 <= p < len(nodes) else None
        hops += 1
    small = [c for c in chain if is_real(c) and 40 <= (c.get("h") or 0) <= max_h]
    for c in small:
        if c.get("clickable"):
            return (c["cx"], c["cy"])
    if small:
        return (small[0]["cx"], small[0]["cy"])
    return None


def resolve_point(nodes, n):
    """(x, y, clickable) لأقرب عنصر بحجم حقيقي من n طالعًا للأب.

    النص نفسه ممكن يكون بأبعاد صفرية (شوف dump_ui)، وممكن يكون نص وصفي جوه
    كارت — فبنطلع لحد أول عنصر ليه مساحة، وبنفضّل القابل للضغط.
    """
    if n is None:
        return None, None, False
    chain = []
    cur, hops = n, 0
    while cur is not None and hops < 12:
        chain.append(cur)
        p = cur.get("parent")
        cur = nodes[p] if isinstance(p, int) and 0 <= p < len(nodes) else None
        hops += 1
    for c in chain:
        if is_real(c) and c.get("clickable"):
            return c["cx"], c["cy"], True
    for c in chain:
        if is_real(c):
            return c["cx"], c["cy"], False
    return None, None, False


def tap_point_of(nodes, n):
    """نقطة الضغط الحقيقية لعنصر نصّي، أو None لو مالوش أي أب بحجم حقيقي."""
    x, y, _clickable = resolve_point(nodes, n)
    return (x, y) if x is not None else None


def screen_texts():
    return " | ".join(n["text"] for n in dump_ui() if n["text"])


# اللوج هو الشاهد الوحيد على إن الضغطة وصلت: بصمة الشاشة بتفضل زي ما هي
# لو التطبيق طلع توست، فكان الرن بيقول «الضغطة مروّحتش» وهو غلط.
LOG_TAGS = "BatchCreate ServerBatch ServerStorage DofaatiCloud DofaatiViewModel ServerEndpoint"
LOG_TAP_SIGNS = ("BatchCreate", "POST /", "ConnectException", "UnknownHost", "SocketTimeout",
                 "DofaatiCloud", "batchCreate")
LOG_SERVER_DOWN = ("ConnectException", "UnknownHost", "SocketTimeout", "ECONNREFUSED",
                   "Failed to connect", "failed to connect", "timeout", "Timeout")


def logcat_clear():
    sh("adb logcat -c")


def logcat_since():
    _rc, out, _err = sh("adb logcat -d -v time -s " + LOG_TAGS)
    return out or ""


def wait_for_log(seconds=5.0):
    """(السطر، server_down) — أول لوج بيقول إن الطلب اتطلق، أو (None, False)."""
    deadline = time.time() + seconds
    while time.time() < deadline:
        cur = logcat_since()
        for line in cur.splitlines():
            if any(sig in line for sig in LOG_TAP_SIGNS):
                down = any(sig in line for sig in LOG_SERVER_DOWN)
                return line.strip()[:220], down
        time.sleep(0.5)
    return None, False


def find(nodes, *labels, exact=False):
    """أول عنصر نصّه فيه واحد من اللواقل — بترتيب أفضلية صريح:

    ١) عنصر بيوصّل لعنصر **قابل للضغط** (هو نفسه أو أبوه).
    ٢) عنصر ليه مساحة حقيقية.
    ٣) أي عنصر.

    الترتيب ده مش ترف: في بوابة «دفعات» أول نص فيه «ادخل بكود» هو **الوصف**
    «اعمل دفعة لسكشنك وابعت الكود لزمايلك، أو ادخل بكود من حد عملها» — نص
    عادي مش زرار. الضغط على مركزه مابيعملش حاجة، والكارت الحقيقي
    (`btn_join_with_code`) تحتيه. ده اللي خلّى الانضمام يفشل في كل رن.
    """
    matches = []
    for n in nodes:
        hit = False
        for t in (n["text"], n["desc"]):
            if not t:
                continue
            for lab in labels:
                if (t == lab) if exact else (lab in t):
                    hit = True
                    break
            if hit:
                break
        if hit:
            matches.append(n)
    if not matches:
        return None
    for n in matches:
        _x, _y, clickable = resolve_point(nodes, n)
        if clickable:
            return n
    for n in matches:
        if is_real(n):
            return n
    return matches[0]


def find_tag(nodes, tag):
    """العنصر اللي testTag بتاعه = tag (بيرجع أول واحد ليه مساحة حقيقية)."""
    want = "/" + tag
    fallback = None
    for n in nodes:
        res = n.get("res") or ""
        if not res:
            continue
        if res == tag or res.endswith(want) or res.endswith(":" + tag):
            if is_real(n):
                return n
            if fallback is None:
                fallback = n
    return fallback


def tap_tag(tag, wait=1.5, optional=True):
    """ضغطة على عنصر بـtestTag. أدق من النص: بتضرب على الزرار نفسه."""
    nodes = dump_ui()
    n = find_tag(nodes, tag)
    if n is None:
        if not optional:
            note("مالقيتش testTag «%s» — الشاشة: %s" % (tag, screen_texts()[:200]))
        return False
    x, y, _clickable = resolve_point(nodes, n)
    if x is None:
        if not optional:
            note("عنصر «%s» مالوش نقطة ضغط حقيقية" % tag)
        return False
    sh("adb shell input tap %d %d" % (x, y))
    time.sleep(wait)
    return True


def tap_text(*labels, wait=1.2, exact=False, optional=False):
    nodes = dump_ui()
    n = find(nodes, *labels, exact=exact)
    if not n:
        if not optional:
            note("مالقيتش زر: %s" % " / ".join(labels))
        return False
    pt = tap_point_of(nodes, n)
    if pt is None:
        if not optional:
            note("زر «%s» ليه أبعاد صفرية ومفيش أب بحجم حقيقي — مش هدوس في الهوا"
                 % " / ".join(labels))
        return False
    sh("adb shell input tap %d %d" % pt)
    time.sleep(wait)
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
    pt = tap_point_of(dump_ui(), n)
    if pt is None:
        if not optional:
            note("زر «%s» بأبعاد صفرية — مش هدوس في الهوا" % " / ".join(labels))
        return False
    sh("adb shell input tap %d %d" % pt)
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

def voice_lines(logs, tag=""):
    """يطبع سطور VoiceMsg كاملة في اللوج ويرجّعها للدليل.

    `record()` بيقصّ الدليل على ٢٢٠ حرف، وسطر
    «recording stopped bytes=… sec=…» كان بيتقطع عند `bytes=` بالظبط —
    فالرقم اللي بيثبت إن الملف فيه بايتات حقيقية كان بيضيع.
    """
    lines = [ln.strip() for ln in (logs or "").splitlines() if "VoiceMsg" in ln]
    for ln in lines[-6:]:
        note("VOICE%s | %s" % ((" " + tag) if tag else "", ln))
    return lines


def record(n, title, ok, evidence=""):
    ok = ok is True  # أي حاجة غير True الصريحة = FAIL (كان فيه PASS غلط لما نمرر نص "FAIL")
    RESULTS.append((n, title, "PASS" if ok else "FAIL", evidence))
    note("بند %s: %s → %s %s" % (n, title, "PASS" if ok else "FAIL", evidence))


def item(n, title):
    """سياق يضمن إن أي استثناء بيتسجل FAIL مش بيوقف السكربت."""
    class _Ctx:
        def __enter__(self):
            return self

        def __exit__(self, exc_type, exc, tb):
            if exc is not None:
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
                dismiss_app_tour()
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


def dismiss_app_tour():
    """جولة أول تشغيل (٧ بطاقات) بتظهر مرة واحدة بعد الإعداد وبتغطي الرئيسية.

    من غير التخطي، أي wait_for على «الرئيسية» بيقعد وقته كله ويقول «مش داخل»
    والتطبيق شغال. الـtestTag موجود على الزرار نفسه، فالدوسة دقيقة.
    """
    if tap_tag("app_tour_skip", wait=2.0):
        note("جولة أول تشغيل — اتخطت")
        return True
    return False


def remember_me_on():
    """يعلّم «تذكرني» على شاشة الدخول.

    من غيرها الجلسة بتبقى مؤقتة، والتطبيق بيرجع شاشة الدخول بعد أي restart —
    والهارنس كان بيسجّل «دخول: True» من غير ما يبص على الشاشة، فاللوج كان
    بيقول داخل وهو مش داخل.
    """
    _rc, xml, _ = sh("adb shell uiautomator dump /sdcard/qa_ui.xml")
    _rc, xml, _ = sh("adb shell cat /sdcard/qa_ui.xml")
    if "checkbox_remember_me" not in (xml or ""):
        return False
    pos = xml.find("checkbox_remember_me")
    if 'checked="true"' in (xml[pos:pos + 1600]):
        return True
    node = find_tag(dump_ui(), "checkbox_remember_me")
    if node is None:
        return False
    sh("adb shell input tap %d %d" % (node["cx"], node["cy"]))
    time.sleep(0.8)
    return True


def login(email, password):
    if CURRENT_EMAIL[0] == email and app_in_foreground():
        # نفس الحساب ومسجل بالفعل — مفيش داعي نعمل حاجة.
        return True
    app_start()
    dismiss_adhan_alarm()
    # حوار النظام «Allow setting alarms and reminders» بيقف فوق شاشة الدخول
    # على API 34 وبيمنع الهارنس من الوصول للخانات. بنحل السبب من أصله
    # (منح الإذن من adb) وبنقفل الحوار لو كان ظاهر أصلًا.
    sh("adb shell appops set %s SCHEDULE_EXACT_ALARM allow" % PKG)
    dismiss_system_dialogs()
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
        note("تذكرني: %s" % ("معلّم" if remember_me_on() else "مالقيتوش"))
        tap_text("تسجيل الدخول", wait=3)
        if find(dump_ui(), "تسجيل الدخول") and not find(dump_ui(), "الرئيسية", "مركز الألعاب"):
            hide_keyboard_soft()
            tap_text("تسجيل الدخول", wait=3)
        complete_profile_if_asked()
        # جولة أول تشغيل بتغطي الرئيسية أول مرة — بنخطيها بدل ما الانتظار
        # تحت يخلص وقته على شاشة مش هتظهر.
        for _ in range(8):
            if dismiss_app_tour():
                break
            if find(dump_ui(), "الرئيسية", "دفعات", "مركز الألعاب", "دفعاتك"):
                break
            time.sleep(1.0)
        # مش بنقول «داخل» غير لما الشاشة اللي بعد الدخول تظهر فعلًا.
        home = wait_for("الرئيسية", "دفعات", "مركز الألعاب", "دفعاتك", timeout=40)
        if home is None:
            note("الدخول مارجعش للشاشة الرئيسية — نص الشاشة: %s" % screen_texts()[:180])
            return False
        CURRENT_EMAIL[0] = email
        return True
    # ممكن يكون داخل بالفعل
    return False


def logout():
    """خروج مضمون: مسح بيانات التطبيق بدل البحث عن زر «تسجيل الخروج».

    الزر مش ظاهر دايمًا (بيتغيّر مع الشاشة)، ولما مايتلقاش كان الهارنس بيكمّل
    بنفس الحساب — فبند ٣ كان بيتنفّذ بحساب المشرف ويطلع «already member»،
    وكل بنود الطلب والقبول والشات بعده بتقع. `pm clear` بيمسح الجلسة
    والبيانات المحلية ويرجّع التطبيق لحالته الأولى — نتيجة متوقعة كل مرة.
    """
    sh("adb shell pm clear %s" % PKG)
    # pm clear بيمسح البيانات؛ بنرجّع أذون الموقع عشان مايظهرش حوار فوق شاشة الدخول.
    for _perm in ("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION"):
        sh("adb shell pm grant %s android.permission.%s" % (PKG, _perm))
    CURRENT_EMAIL[0] = ""
    app_start()
    return True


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


SYSTEM_DIALOG_LABELS = (
    "Cancel", "إلغاء", "OK", "موافق", "Got it", "Close app", "Wait",
    "Allow", "السماح", "Don't allow", "Don’t allow", "While using the app",
)


def dismiss_system_dialogs(max_tries=5):
    """بيقفل حوارات النظام اللي بتقف فوق التطبيق على الإيمولاتور.

    اتقابلنا بحوارين مختلفين في نفس اليوم، كل واحد وقّف اللقطات كلها:
    «Allow setting alarms and reminders» و«Revoke access to Do Not Disturb
    for Digital Wellbeing?». الاتنين مش بتوع التطبيق — بيتفتحوا لوحدهم على
    صورة النظام، والهارنس كان بيدوّر على خانات الدخول وهي مغطّية.
    """
    for _ in range(max_tries):
        if app_in_foreground():
            return True
        # mCurrentFocus بس: mFocusedApp بيفضل فيه اسم التطبيق حتى والحوار فوقه،
        # فلو قارنّا بيه كنا هنفتكر إن التطبيق في المقدمة والحوار لسه شغال.
        _rc, focus, _ = sh("adb shell dumpsys window 2>/dev/null | grep -E 'mCurrentFocus'")
        focus = (focus or "").strip()
        if PKG in focus:
            return True
        # إعدادات النظام مفتوحة (شاشة صلاحية عدم الإزعاج اللي التطبيق بيفتحها).
        # الدوس على «OK» جوّاها بيقفل الحوار ويسيب الإعدادات مفتوحة، فالدخول
        # كان بيفضل يفشل للأبد واللوج يطلع فاضي (rc=1 من غير ولا سطر).
        # الحل: ارجع بالـBACK للتطبيق.مرتين: الأولى تقفل الحوار والتانية تخرج.
        if "com.android.settings" in focus:
            note("إعدادات النظام فوق التطبيق — رجوع بالـBACK: %s" % focus[:120])
            sh("adb shell input keyevent KEYCODE_BACK")
            time.sleep(1.0)
            sh("adb shell input keyevent KEYCODE_BACK")
            time.sleep(1.0)
            continue
        if not tap_text(*SYSTEM_DIALOG_LABELS, optional=True, wait=1.5):
            note("حوار نظام مش معروف فوق التطبيق: %s" % focus[:160])
            return False
        note("قفلت حوار نظام: %s" % focus[:120])
    return app_in_foreground()


def app_in_foreground():
    rc, out, _ = sh("adb shell dumpsys window 2>/dev/null | grep -E 'mCurrentFocus|mFocusedApp'")
    return PKG in (out or "")


def open_batch(batch_name="QA-Batch"):
    """يفتح كارت الدفعة من بوابة «دفعات».

    الشات والطلبات **جوه** شاشة الدفعة، مش على البوابة. الكارت ليه testTag
    `active_batch_card`؛ الضغط على اسم الدفعة بالنص كان بيقع على نص جوه
    الكارت من غير ما يفتحه، فكل بنود الشات والصوت والتفاعل كانت بتقول
    «الشاشة: دفعاتي» وهي واقفة على البوابة.
    """
    if tap_tag("active_batch_card", wait=3.0):
        if not wait_for("دفعاتي", "شات الدفعة", "الطلبات", timeout=6):
            note("كارت الدفعة اتضغط بس شاشة الدفعة مفتحتش — الشاشة: %s" % screen_texts()[:200])
        return True
    note("مالقيتش testTag active_batch_card — بجرّب بالاسم")
    return tap_text(batch_name, wait=3.0, optional=True)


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


def ensure_gallery_image():
    """يضمن إن فيه صورة واحدة على الأقل في معرض الإيمولاتور.

    بند ١ب كان بيرجع `imageBase64Len=-1` لأن منتقي الصور بيفتح على معرض فاضي
    ومفيش حاجة يختارها — فالنتيجة كانت بتتحسب فشل في التطبيق وهي فشل في
    الهارنس. بنولّد PNG صغير (zlib + struct، من غير أي مكتبة خارجية) ونحطه
    في Pictures وبنعمل media scan.
    """
    rc, out, _ = sh("adb shell ls /sdcard/Pictures/")
    if "qa_seed" in (out or ""):
        return True
    import struct
    import zlib
    w = h = 96
    raw = b"".join(b"\x00" + bytes([210, 60, 60]) * w for _ in range(h))

    def chunk(tag, data):
        return (struct.pack(">I", len(data)) + tag + data
                + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF))

    png = (b"\x89PNG\r\n\x1a\n"
           + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
           + chunk(b"IDAT", zlib.compress(raw, 9))
           + chunk(b"IEND", b""))
    path = "/tmp/qa_seed.png"
    with open(path, "wb") as f:
        f.write(png)
    sh("adb push %s /sdcard/Pictures/qa_seed.png" % path)
    sh("adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE "
       "-d file:///sdcard/Pictures/qa_seed.png")
    rc, out, _ = sh("adb shell ls -l /sdcard/Pictures/")
    note("معرض الإيمولاتور: %s" % (out or "").strip()[:200])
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

    # ١.٥) صلاحية الرفع «أي عضو»: البند الافتراضي «أنا بس» بيقفل زرار التسجيل
    # عند الطالب، وبنود الصوت كلها بتقع بعدها من غير ما تكون المشكلة في الصوت.
    if tap_text("أي عضو", wait=1.5, optional=True):
        note("صلاحية الرفع اتظبطت على «أي عضو»")

    # ٢) الزرار: لازم يكون ظاهر بالكامل فوق شريط التنقّل قبل ما ندوس.
    #    قبل كده كنا بندوس على نصّه وهو لسه تحت الشريط، فالضغطة كانت بتروح
    #    للشريط (رجوع) والدفعة ماتتعملش — والمرة اللي عدّت كانت حظ.
    # الهارنس مابيدوسش على إحداثي ثابت: بيلاقي العنصر في شجرة الـUI الحيّة
    # وبياخد مركزه في اللحظة دي. اللي كان ناقص هو **التأكيد**: ضغطة على حافة
    # العنصر أو على شريط التنقّل بتروح هدر، والكود كان بيكمّل كأنه داس. دلوقتي
    # بنعيد القراءة قبل كل محاولة، وبنشوف الشاشة اتغيّرت ولا لأ، وبنعيد مرة
    # واحدة بس (مش أكتر) عشان ميحصلش إنشاء مكرر لو الطلب كان في السكة.
    sw, shh = screen_size()
    btn_pt = None
    tag_pt = None
    for _ in range(4):
        nodes_now = dump_ui()
        n_tag = find_tag(nodes_now, "btn_submit_create_batch")
        tag_pt = point_inside_button(nodes_now, n_tag) if n_tag is not None else None
        if tag_pt and tag_pt[0] is not None and tag_pt[1] < shh - 200:
            break
        sh("adb shell input swipe %d %d %d %d 300" % (sw // 2, int(shh * 0.72), sw // 2, int(shh * 0.42)))
        time.sleep(1.0)
    for _ in range(7):
        nodes_now = dump_ui()
        # العنصر النصّي نفسه بيرجع بأبعاد صفرية هنا، فبناخد نقطة الضغط من
        # أقرب أب بحجم حقيقي — من غير كده الشرط `cy < shh - 200` كان بيعدّي
        # على 0 واللوب ما بيسكرولش أبدًا والزرار يفضل تحت شريط التنقّل.
        btn_pt = tap_point_of(nodes_now, find(nodes_now, "اعمل الدفعة", "إنشاء الدفعة"))
        if btn_pt and btn_pt[1] < shh - 200:
            break
        sh("adb shell input swipe %d %d %d %d 300" % (sw // 2, int(shh * 0.72), sw // 2, int(shh * 0.42)))
        time.sleep(1.1)
    # لازم قبل الفرعين: القراءة في آخر الدالة كانت بتقع بـ
    # «cannot access local variable 'server_down'» لو الزر مالوش نقطة ضغط.
    landed = False
    server_down = False
    if btn_pt is None:
        shot("create_submit_missing")
        note("زرار «اعمل الدفعة» مش موجود أو مالوش نقطة ضغط حقيقية — نص الشاشة: %s" % screen_texts()[:240])
    else:
        note("زرار «اعمل الدفعة» عند y=%d (ارتفاع الشاشة %d)" % (btn_pt[1], shh))
        landed = False
        server_down = False
        for attempt in range(3):
            if attempt == 2:
                # المحاولة الأخيرة: انزل لآخر الفورم الأول (الزر آخر عنصر) وبعدين دوس.
                for _ in range(2):
                    sh("adb shell input swipe %d %d %d %d 300" % (sw // 2, int(shh * 0.75), sw // 2, int(shh * 0.35)))
                    time.sleep(0.8)
                note("المحاولة ٣: نزلت لآخر الفورم قبل الضغط")
            nodes_now = dump_ui()
            fresh = None
            n_tag = find_tag(nodes_now, "btn_submit_create_batch")
            if n_tag is not None:
                # الزر نفسه بالمساحة الحقيقية، مش مركز القايمة كلها.
                fresh = point_inside_button(nodes_now, n_tag)
            if fresh is None:
                fresh = tap_point_of(nodes_now, find(nodes_now, "اعمل الدفعة", "إنشاء الدفعة"))
            if fresh is None:
                note("المحاولة %d: مفيش نقطة ضغط للزر خالص" % (attempt + 1))
                break
            dy = 0 if attempt == 0 else -36   # المحاولات اللي بعدها أعلى شوية جوه الزر
            before = screen_texts()
            logcat_clear()
            sh("adb shell input tap %d %d" % (fresh[0], fresh[1] + dy))
            note("الضغطة رقم %d على (%d,%d)" % (attempt + 1, fresh[0], fresh[1] + dy))
            # ١) الشاهد الأول: اللوج. ضغطة وصلت = طلب اتطلق = سطر في اللوج.
            log_line, down = wait_for_log(5.0)
            if log_line:
                landed = True
                server_down = down
                if down:
                    note("الطلب اتطلق لكن الاتصال بالسيرفر فشل (دي مشكلة سيرفر مش تطبيق): %s" % log_line)
                else:
                    note("الطلب اتطلق — لوج: %s" % log_line)
                break
            # ٢) لو مفيش لوج، يمكن الشاشة اتغيّرت (نجاح أو ديالوج) من غير لوج.
            if wait_for("تم إنشاء الدفعة", "تم إنشاء", timeout=4) is not None:
                landed = True
                break
            if screen_texts() != before:
                landed = True
                break
            note("الضغطة رقم %d مطلقتش أي طلب (مفيش سطر لوج في ٥ ثواني) ولا غيّرت الشاشة"
                 % (attempt + 1))
            time.sleep(1.0)
        if not landed:
            shot("create_tap_dead")
            note("الضغط على «اعمل الدفعة» مأثّرش — الضغطة مش واصلة للزر بعد ٣ محاولات")
        elif server_down:
            note("الدفعة ماتعملتش لأن السيرفر مش متاح — التيست ده لاغي مش فشل تطبيق")
        time.sleep(1.5)

    # ٣) لازم نص نجاح صريح. «تم» لوحدها مش كفاية.
    ok = wait_for("تم إنشاء الدفعة", "تم إنشاء", timeout=25)
    txt = screen_texts()
    if ok is None:
        shot("create_no_success")
        if server_down:
            note("مفيش رسالة نجاح — السبب: السيرفر مش متاح (ConnectException في اللوج)، مش التطبيق")
        else:
            note("مفيش رسالة نجاح بعد الضغط — نص الشاشة: %s" % txt[:240])
        # من غير اللوج ده إحنا بنخمّن: «الضغطة مش وصلت» ولا «السيرفر رفض»
        # ولا «الطلب علّق». بنطبع سطور التطبيق اللي بتقول السبب.
        _rc, _logs, _ = sh("adb logcat -d -v time -s BatchCreate ServerEndpoint ServerStorage ServerBatch")
        for _line in (_logs or "").strip().splitlines()[-40:]:
            note("APP LOG | %s" % _line.strip()[:220])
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


def code_error_text(txt):
    """هل النص ده خطأ عن **الكود** نفسه؟

    «لسه مش في أي دفعة» في الرئيسية فيها «مش» — فالبند ١٤ كان بيعدّي وهو على
    الرئيسية. الشرط هنا إن الكلام يكون عن الكود صراحةً.
    """
    if not txt:
        return False
    return ("كود" in txt) and any(w in txt for w in
                                 ("مش", "غير", "خطأ", "مالقيناش", "مفيش", "صحح", "تأكد"))


def join_by_code(code):
    """الانضمام بكود الدفعة — بالمسار اللي التطبيق فيه فعلًا.

    «ادخل بكود» في الشاشة الرئيسية بيفتح **ديالوج «ادخل دفعتك»** فيه ٨ خانات
    وزر «ادخل الدفعة». وفيه كمان شاشة بحث منفصلة اسمها «لقي دفعتك».
    النسخة اللي كانت بتستنى شاشة البحث بس كانت بتضيع الكود، والنسخة اللي
    بتستنى الديالوج بس كانت بتقف لما الضغطة ما توصلش. بنجرّب الاتنين بالترتيب
    وبنسجّل أي واحد اشتغل.
    """
    def _bail(why):
        note("join_by_code وقف عند: %s — نص الشاشة: %s" % (why, screen_texts()[:300]))
        return screen_texts()

    before = screen_texts()
    # الديالوج ممكن يكون **مفتوح من محاولة سابقة** — بند ١٤ بيسيبه مفتوح على
    # كود غلط، وساعتها «ادخل بكود» مش على الشاشة أصلًا (هو تحته). من غير
    # الفحص ده كان الانضمام بالكود الصح بيفشل فورًا بعد البند ١٤.
    dialog_open = wait_for("ادخل دفعتك", "٨ أرقام", timeout=2) is not None
    if dialog_open:
        note("الديالوج «ادخل دفعتك» مفتوح من قبل — بنكتب فيه على طول")
    # لو الشاشة اللي قبلنا سابتنا على شاشة البحث، مش هنلمس «ادخل بكود» تاني.
    on_search = None if dialog_open else wait_for("لقي دفعتك", "اكتب اسم الدفعة", timeout=3)
    if not dialog_open and on_search is None:
        # الـtestTag بتاع الكارت هو الطريق المضمون: الضغط على نص العنوان
        # ممكن يقع برّه الكارت (شوف ملاحظات find).
        opened = tap_tag("btn_join_with_code", wait=2.5)
        if not opened:
            opened = tap_when("ادخل بكود الدفعة", "ادخل بكود", timeout=15, wait=2.5, optional=True)
        if not opened:
            return _bail("مالقيتش «ادخل بكود» (قبل: %s)" % before[:160])
        after_tap = screen_texts()
        if after_tap.strip() == before.strip():
            note("«ادخل بكود» اتضغط بس الشاشة ماغيّرتش خالص — الضغطة وقعت على نص مش زر")
        else:
            note("بعد «ادخل بكود» الشاشة بقت: %s" % after_tap[:200])

    # (أ) ديالوج الكود
    if dialog_open or wait_for("ادخل دفعتك", "كود الدفعة", "٨ أرقام", timeout=12):
        nodes = dump_ui()
        # خانة الكود ليها testTag. الـ8 خانات اللي تحت (join_code_box_N) عرض
        # مش إدخال، والخانة الحقيقية هي join_code_field.
        field = find_tag(nodes, "join_code_field")
        if field is None:
            field = next((n for n in nodes if n["cls"].endswith("EditText")), None) or find(nodes, "٨ أرقام", "كود الدفعة")
        if field is None:
            return _bail("الديالوج فتح بس مفيش خانة كتابة فيه")
        fx, fy, _c = resolve_point(nodes, field)
        if fx is None:
            return _bail("خانة الكود مالها نقطة ضغط حقيقية")
        sh("adb shell input tap %d %d" % (fx, fy))
        time.sleep(0.9)
        clear_field()
        type_text(code)
        time.sleep(1.0)
        hide_keyboard_soft()
        typed_nodes = [n for n in dump_ui() if n["cls"].endswith("EditText")]
        typed_txt = "".join(n["text"] for n in typed_nodes)
        if code not in typed_txt.replace(" ", ""):
            note("الكود مش ظاهر في خانة الديالوج (الخانة فيها: %r)" % typed_txt[:40])
        if not tap_tag("join_code_submit", wait=4) and not tap_text("ادخل الدفعة", "انضمام", "تأكيد", wait=4, optional=True):
            return _bail("ديالوج الكود مفيش فيه زر «ادخل الدفعة»")
        time.sleep(3)
        txt = screen_texts()
        if code_error_text(txt):
            note("ديالوج الكود رجّع خطأ عن الكود نفسه — الشاشة: %s" % txt[:200])
            return txt
        if "طلبك" in txt or "تم" in txt:
            note("الانضمام من ديالوج الكود — الشاشة: %s" % txt[:160])
            return txt
        note("ديالوج الكود مردّش بنجاح — بجرّب شاشة البحث: %s" % txt[:200])
    else:
        note("الديالوج «ادخل دفعتك» مظهرش بعد «ادخل بكود» — الشاشة: %s" % screen_texts()[:200])

    # (ب) شاشة البحث «لقي دفعتك»
    if not wait_for("لقي دفعتك", "اكتب اسم الدفعة", timeout=8):
        tap_text("ادخل بكود", wait=2.0, optional=True)
    if not wait_for("لقي دفعتك", "اكتب اسم الدفعة", timeout=10):
        return _bail("مش لاقي لا الديالوج ولا شاشة «لقي دفعتك»")
    nodes = dump_ui()
    field = next((n for n in nodes if n["cls"].endswith("EditText")), None)
    if field is None:
        return _bail("شاشة البحث فتحت بس مفيش خانة كتابة")
    sh("adb shell input tap %d %d" % (field["cx"], field["cy"]))
    time.sleep(0.9)
    clear_field()
    time.sleep(0.4)
    type_text(code)
    time.sleep(2.5)
    # نص الخانة من الشجرة نفسها. `screen_texts()` بترجّع الـplaceholder
    # «000000» فالمقارنة كانت بتنجح حتى لو مفيش حرف اتكتب.
    field_nodes = [n for n in dump_ui() if n["cls"].endswith("EditText")]
    typed = "".join(n["text"] for n in field_nodes)
    if code not in typed.replace(" ", ""):
        note("الكود مش في الخانة (الخانة فيها: %r) — الشاشة: %s" % (typed[:40], screen_texts()[:160]))
    hit = wait_for(code, "QA-Batch", timeout=15)
    if hit is None:
        rc, log, _ = sh("adb logcat -d | grep -aE 'batchSearchFailed|joinDecision|isMemberOnce' | tail -8")
        if log and log.strip():
            note("سجل البحث بالكود: %s" % log.strip()[:400])
        return _bail("البحث بالكود ملقاش نتيجة (الكود %s)" % code)
    sh("adb shell input tap %d %d" % (hit["cx"], hit["cy"]))
    time.sleep(2.5)
    tap_text("اطلب الانضمام", "انضمام", "ادخل الدفعة", wait=4, optional=True)
    time.sleep(2.5)
    rc, log, _ = sh("adb logcat -d | grep -aE 'batchSearchFailed|joinDecision|isMemberOnce' | tail -8")
    if log and log.strip():
        note("سجل البحث بالكود: %s" % log.strip()[:400])
    txt = screen_texts()
    note("مسار شاشة البحث خلص — الشاشة: %s" % txt[:200])
    return txt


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

    # فحص السيرفر قبل المصفوفة: رن 52164393257 طلع ٢٣ فشل وكلهم سببهم واحد
    # (السيرفر مش متاح: ConnectException على /batch) — والتقرير قرا كأن
    # التطبيق بايظ. بنفحص /health الأول وبنقول الحقيقة بدل ما نضلّل.
    if QA_BACKEND == "server":
        try:
            hc, _hb = http_json(args.server.rstrip("/") + "/health", token=None)
        except Exception as exc:  # noqa: BLE001
            hc = "exc:%s" % type(exc).__name__
        if hc != 200:
            note("السيرفر مش متاح (/health → %s) — المصفوفة مش هتتحسب، مش فشل تطبيق" % hc)
            record(0, "اتصال السيرفر", False, "/health رجع %s — كل البنود اللي بعده متعطّلة" % hc)
            return 3
        note("السيرفر متاح: /health → 200")

    _rc = 1
    try:
        # ١-٢: إنشاء دفعة + الكود
        with item(1, "إنشاء دفعة (المشرف)"):
            login(email_a, pw)
            shot("login_A")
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
            ensure_gallery_image()
            img_ok = tap_tag("pick_batch_image", wait=3) or tap_text(
                "صورة الدفعة", "صورة", "إضافة صورة", optional=True, wait=3)
            if img_ok:
                tap_text("المعرض", "الصور", "Gallery", optional=True, wait=3)
                time.sleep(2)
                nodes = dump_ui()
                # المنتقي بيعرض الصور كـImageView/عناصر قابلة للضغط من غير نص.
                # «أول عنصر من غير نص» كان بيلقط أزرار الشريط العلوي.
                cand = [n for n in nodes
                        if is_real(n) and (n["clickable"] or n["cls"].endswith("ImageView"))
                        and n["cy"] > 300 and n["w"] > 100 and n["h"] > 100]
                if cand:
                    cand.sort(key=lambda n: (n["cy"], -n["w"]))
                    sh("adb shell input tap %d %d" % (cand[0]["cx"], cand[0]["cy"]))
                    note("اخترت صورة من المعرض عند y=%d" % cand[0]["cy"])
                    time.sleep(2.5)
                else:
                    note("المنتقي فتح ومفيش صورة قابلة للاختيار — الشاشة: %s"
                         % screen_texts()[:200])
                tap_text("قص", "تم", "موافق", optional=True, wait=3)
            tap_text("إنشاء", "اعمل", "تأكيد", "حفظ", wait=5)
            txt = screen_texts()
            shot("batch_with_image")
            rc, log, _ = sh("adb logcat -d -s DofaatiCloud | grep -a 'imageBase64Len' | tail -1")
            m = re.search(r"imageBase64Len=(\d+)", log or "")
            img_len = int(m.group(1)) if m else -1
            # -1 معناها إن مفيش صورة اتقرأت أصلًا — ده مش PASS، ده «مفيش دليل».
            # (كان بيعدّي على طول لأن الشرط كان `img_len == -1 or ...`).
            if img_len <= 0:
                record("1b", "إنشاء دفعة بصورة (تحت حد ٧٠٠ ألف)", False,
                       "مفيش صورة اتقرأت من المنتقي (imageBase64Len=%s) — الهارنس مش التطبيق" % img_len)
            else:
                record("1b", "إنشاء دفعة بصورة (تحت حد ٧٠٠ ألف)",
                       ("تم إنشاء" in txt) and img_len <= 650000,
                       "imageBase64Len=%s / %s" % (img_len, log.strip()[:120]))

        # ١٤: كود غلط لازم يرجع خطأ حقيقي (مش «طلبك وصل»)
        with item(14, "فشل صامت في مسار الانضمام"):
            logout()
            login(email_b, pw)
            open_batches()
            txt = join_by_code("000000")
            shot("wrong_code")
            # لازم نتأكد الأول إننا على شاشة الانضمام نفسها. الرئيسية فيها
            # «لسه مش في أي دفعة» — اللي فيها «مش» — فالبند كان بيعدّي كاذب
            # وهو لسه واقف على الرئيسية.
            on_join_screen = any(w in txt for w in
                                 ("لقي دفعتك", "اكتب اسم الدفعة", "ادخل دفعتك", "كود الدفعة"))
            silent = ("طلبك وصل" in txt or "تم الانضمام" in txt or "تم إرسال الطلب" in txt)
            # ولازم الخطأ يكون عن **الكود** نفسه. «مفيش دفعة بالاسم ده» رسالة
            # البحث العام، مش دليل إن الكود الغلط اترفض.
            real_error = code_error_text(txt)
            record(14, "فشل صامت في مسار الانضمام",
                   on_join_screen and (not silent) and real_error,
                   "على شاشة الانضمام=%s | نص الشاشة: %s" % (on_join_screen, txt[:200]))

        # ٣-٤: انضمام بالكود الصح + طلب
        with item(3, "انضمام بالكود"):
            txt = join_by_code(code)
            shot("join_ok")
            # قرار الانضمام نفسه (JOINED ولا PENDING) وشرط الموافقة اللي
            # التطبيق شايفه — من غيره إحنا بنخمّن ليه العضوية بتتفعّل مرة لأ.
            rc_j, jlog, _ = sh("adb logcat -d | grep -a 'joinDecision' | tail -2")
            if jlog and jlog.strip():
                note("joinDecision: %s" % jlog.strip()[:300])
            else:
                note("مفيش سطر joinDecision في اللوج")
            # الدفعة بتطلب موافقة المشرف، فالطالب مش هيشوفها في «دفعاتي» قبل
            # القبول — الشاشة مش مقياس. المقياس إن **طلب الانضمام وصل للسيرفر**.
            join_ok = False
            join_ev = txt[:120]
            if QA_BACKEND == "server":
                code_l, body_l = srv_get("/batch", acc["A"]["token"])
                bid = ""
                for b in (body_l or {}).get("batches", []) or []:
                    if b.get("title") == batch_name:
                        bid = b.get("id", "")
                        break
                if bid:
                    # معرّف الدفعة لازم يفضل متاح للبنود ٥ و٦ (الطلبات والقبول).
                    cohort_id = bid
                    rc_q, body_q = srv_get("/batch/%s/requests" % bid, acc["A"]["token"])
                    reqs = (body_q or {}).get("requests", []) if isinstance(body_q, dict) else []
                    uids = {str(r.get("uid", "")) for r in reqs}
                    join_ok = acc["B"]["uid"] in uids
                    join_ev = "طلبات السيرفر=%s · طلب الطالب=%s · كود=%s" % (
                        len(uids), acc["B"]["uid"] in uids, rc_q)
                else:
                    join_ev = "مش لاقي الدفعة على السيرفر"
            record(3, "انضمام بالكود", join_ok or (batch_name in txt or "طلبك" in txt), join_ev)
        with item(4, "طلب انضمام مرسل"):
            ok = "طلبك" in txt or "موافقة" in txt or "PENDING" in txt
            shot("request_sent")
            record(4, "طلب انضمام مرسل", ok, txt[:160])

        # ٥-٦: المشرف يشوف الطلب ويقبل
        with item(5, "المشرف يشوف الطلب"):
            logout()
            login(email_a, pw)
            open_batches()
            open_batch(batch_name)
            # المدخل الجديد: كارت «طلبات الانضمام» جوه صفحة الدفعة.
            # قبل كده الطلب كان مدفون في تاب جوه شاشة الشات، والعداد كان
            # بيقرا من قاعدة الجهاز ففضل (٠) والزر مكانش موجود أصلًا.
            header_txt = screen_texts()
            opened_card = tap_tag("batch_requests_card", wait=2.5)
            tap_text("الطلبات", "طلبات", optional=True, wait=2.5)
            txt = screen_texts()
            shot("supervisor_requests")
            # المقياس الحقيقي هو السيرفر: طلب للطالب موجود وحالته PENDING.
            st = ""
            if QA_BACKEND == "server" and cohort_id:
                rc_r, body_r = srv_get("/batch/%s/requests" % cohort_id, acc["A"]["token"])
                for r in ((body_r or {}).get("requests") or []) if isinstance(body_r, dict) else []:
                    if str(r.get("uid")) == acc["B"]["uid"]:
                        st = str(r.get("status") or "")
            on_requests_tab = "الطلبات" in txt
            # الدليل اللي يهم: المشرف شايف زر القبول في الواجهة (مش بس السيرفر).
            approve_visible = "قبول" in txt
            counter_shows_pending = "طلب" in header_txt
            note("طلب الطالب على السيرفر: %r · كارت الطلبات=%s · زر القبول ظاهر=%s · هيدر=%r"
                 % (st, opened_card, approve_visible, header_txt[:90]))
            record(5, "المشرف يشوف الطلب", bool(st) and approve_visible and opened_card,
                   "status=%s · كارت=%s · قبول=%s · عدّاد الطلبات=%s · %s"
                   % (st or "-", opened_card, approve_visible, counter_shows_pending, txt[:110]))

        with item(6, "قبول الطلب"):
            approved_tap = tap_text("قبول", "موافقة", wait=3.5, optional=True)
            tap_text("تأكيد", "موافق", "نعم", wait=2.0, optional=True)
            # الشاشة مش مقياس: بنقرا حالة الطلب من السيرفر لحد ما تتحول.
            st2 = ""
            members = -1
            if QA_BACKEND == "server" and cohort_id:
                for _ in range(10):
                    rc_r2, body_r2 = srv_get("/batch/%s/requests" % cohort_id, acc["A"]["token"])
                    for r in ((body_r2 or {}).get("requests") or []) if isinstance(body_r2, dict) else []:
                        if str(r.get("uid")) == acc["B"]["uid"]:
                            st2 = str(r.get("status") or "")
                    if st2 == "APPROVED":
                        break
                    time.sleep(2)
                rc_m, body_m = srv_get("/batch", acc["A"]["token"])
                for b in ((body_m or {}).get("batches") or []) if isinstance(body_m, dict) else []:
                    if b.get("title") == batch_name:
                        members = int(b.get("studentsCount") or 0)
            shot("approved")
            record(6, "قبول الطلب", st2 == "APPROVED",
                   "زر القبول=%s · حالة الطلب=%s · عدد الطلاب=%s"
                   % (approved_tap, st2 or "-", members))

        # ٧: الطالب يدخل من غير كود
        with item(7, "الطالب يدخل من غير كود"):
            logout()
            login(email_b, pw)
            open_batches()
            # التحديث من السيرفر غير متزامن — القراءة الفورية كانت بتشوف
            # «دفعاتك 0» قبل ما الرد يرجع، والبند يفشل على التطبيق السليم.
            shown = False
            deadline = time.time() + 25
            while time.time() < deadline:
                if batch_name in screen_texts():
                    shown = True
                    break
                time.sleep(2)
            txt = screen_texts()
            shot("student_auto_entry")
            record(7, "الطالب يدخل من غير كود", shown, txt[:160])

        # ٨-١٠: رسالة + رد + مرفق
        with item(8, "رسالة من الطالب"):
            open_batch(batch_name)
            tap_text("شات", wait=2.5, optional=True)
            nodes = dump_ui()
            field = None
            for n in nodes:
                if n["cls"].endswith("EditText"):
                    field = n
            if field:
                sh("adb shell input tap %d %d" % (field["cx"], field["cy"]))
                time.sleep(0.7)
                type_text("رسالة اختبار %s" % stamp)
                tap_text("إرسال", "➤", optional=True, wait=3)
            txt = screen_texts()
            shot("student_message")
            record(8, "رسالة من الطالب", ("رسالة اختبار %s" % stamp) in txt, txt[:160])

        with item(9, "رد المشرف + رسالة الطالب ظاهرة عنده"):
            logout()
            login(email_a, pw)
            open_batches()
            open_batch(batch_name)
            tap_text("شات", wait=2.5, optional=True)
            txt = screen_texts()
            shot("supervisor_sees_message")
            ok = ("رسالة اختبار %s" % stamp) in txt
            nodes = dump_ui()
            field = None
            for n in nodes:
                if n["cls"].endswith("EditText"):
                    field = n
            if field:
                sh("adb shell input tap %d %d" % (field["cx"], field["cy"]))
                time.sleep(0.7)
                type_text("رد المشرف %s" % stamp)
                tap_text("إرسال", "➤", optional=True, wait=3)
            txt2 = screen_texts()
            shot("supervisor_reply")
            record(9, "رد المشرف + وصول رسالة الطالب", ok and ("رد المشرف %s" % stamp) in txt2,
                   "الطالب وصل: %s / الرد: %s" % (ok, ("رد المشرف %s" % stamp) in txt2))

        # ١٩: long-poll — رسالة تتبعت من برّه التطبيق لازم تظهر على الشاشة المفتوحة من غير أي لمس
        with item(19, "long-poll من غير تحديث"):
            base = args.server.rstrip("/")
            code_l, body_l = http_json(base + "/batch", token=acc["A"]["token"])
            batch_id = ""
            for b in (body_l.get("batches") or []):
                # السيرفر بيرجّع «title» مش «name» — المقارنة القديمة كانت
                # بترجع فاضي فبند ١٩ كان بيقف عند «مالقيتش معرّف الدفعة».
                if (b.get("name") or b.get("title") or "") == batch_name:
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
            # الشات بيتقفل لما نروح لشاشة تانية، فبنرجع نفتح الدفعة الأول.
            if "شات الدفعة" not in screen_texts():
                open_batch(batch_name)
                tap_text("شات", "الشات", "المحادثة", wait=2.5, optional=True)
            tap_text("رسالة اختبار %s" % stamp, wait=1.6, optional=True)
            ok_tap = tap_text("❤️", wait=2.8, optional=True)
            txt = screen_texts()
            shot("reaction_on")
            record(16, "تفاعل على رسالة (تفعيل)", ok_tap and ("❤️" in txt), "الشاشة: %s" % txt[:160])

        with item(17, "تفاعل على رسالة (إلغاء)"):
            tap_text("رسالة اختبار %s" % stamp, wait=1.6, optional=True)
            ok_tap = tap_text("❤️", wait=2.8, optional=True)
            txt = screen_texts()
            shot("reaction_off")
            record(17, "تفاعل على رسالة (إلغاء)", ok_tap and ("❤️ 1" not in txt), "الشاشة: %s" % txt[:160])

        with item(18, "حذف رسالة تظهر محذوفة"):
            tap_text("رسالة اختبار %s" % stamp, wait=1.6, optional=True)
            ok_del = tap_text("حذف", wait=1.6, optional=True)
            tap_text("تأكيد", "احذف", "موافق", "نعم", wait=3, optional=True)
            txt = screen_texts()
            shot("message_deleted")
            record(18, "حذف رسالة تظهر محذوفة", ok_del and ("اتشالت" in txt), "الشاشة: %s" % txt[:160])

        # ٢٣: الرد على رسالة مع اقتباس — الميزة موجودة في التطبيق من زمان
        # (replyToMessageId + شريط الاقتباس)، والبند ده بيثبت إنها بتشتغل على الجهاز.
        with item(23, "رد على رسالة مع اقتباس"):
            tap_text("رسالة اختبار %s" % stamp, wait=1.6, optional=True)
            replied = tap_text("رد", wait=2.2, optional=True)
            shot("reply_bar")
            quoted = "رد على رسالتك %s" % stamp
            type_text(quoted)
            time.sleep(0.6)
            hide_keyboard_soft()
            tap_text("إرسال", wait=4, optional=True)
            txt = screen_texts()
            shot("reply_sent")
            record(23, "رد على رسالة مع اقتباس", replied and (quoted in txt), txt[:180])

        # ١٠: رسالة صوتية حقيقية — تسجيل → رفع → وصول للطرف التاني → تشغيل.
        # البند القديم كان بيدوس على «مرفق» وخلاص؛ ده مش دليل إن الصوت بيتبعت.
        def record_voice(tag, seconds=4):
            """يسجّل ويبعت رسالة صوتية ويرجّع (نجح؟, لوج VoiceMsg)."""
            sh("adb shell pm grant %s android.permission.RECORD_AUDIO" % PKG)
            started = tap_text("تسجيل صوتي", wait=2.5, optional=True)
            if not started:
                note("مالقيتش زر التسجيل الصوتي — الشاشة: %s" % screen_texts()[:200])
                return False, ""
            time.sleep(seconds)
            shot("voice_recording_%s" % tag)
            stopped = tap_text("إيقاف للمعاينة", "إيقاف", wait=2.5, optional=True)
            if not stopped:
                note("مالقيتش زر الإيقاف — الشاشة: %s" % screen_texts()[:200])
            time.sleep(1.2)
            sent = tap_text("إرسال التسجيل الصوتي", "إرسال التسجيل", "إرسال", wait=8, optional=True)
            if not sent:
                note("مالقيتش زر إرسال التسجيل — الشاشة: %s" % screen_texts()[:200])
            rc, logs, _ = sh("adb logcat -d -s VoiceMsg")
            shot("voice_sent_%s" % tag)
            ok = started and stopped and sent and ("recording stopped bytes=" in logs) \
                and ("uploaded" in logs)
            return ok, logs

        with item(10, "رسالة صوتية: تسجيل ورفع (الطالب)"):
            ok, logs = record_voice("student")
            lines = voice_lines(logs, "student")
            stopped = next((ln for ln in lines if "recording stopped" in ln), "")
            uploaded = next((ln for ln in lines if "uploaded" in ln), "")
            record(10, "رسالة صوتية: تسجيل ورفع (الطالب)", ok,
                   (" · ".join(x for x in (stopped, uploaded) if x))[:400] or "مفيش لوج VoiceMsg")

        with item(10.1, "الرسالة الصوتية ظاهرة عند المشرف وبتشتغل"):
            logout()
            login(email_a, pw)
            open_batches()
            open_batch(batch_name)
            tap_text("شات", "الشات", "المحادثة", wait=3, optional=True)
            sh("adb logcat -c")
            shot("voice_at_supervisor")
            # فقاعة الصوت فيها مدة زي ٠:٠٤ — بنلمسها عشان تشغّل
            played = False
            for label in ("0:04", "0:03", "0:05", "٠:٠٤", "٠:٠٣", "تشغيل"):
                if tap_text(label, wait=2.5, optional=True):
                    played = True
                    break
            time.sleep(3)
            rc, plogs, _ = sh("adb logcat -d -s VoiceMsg")
            voice_lines(plogs, "play")
            downloaded = "downloaded voice bytes=" in plogs
            shot("voice_played_supervisor")
            record(10.1, "الرسالة الصوتية ظاهرة عند المشرف وبتشتغل", downloaded,
                   ("downloaded ✓" if downloaded else "مفيش لوج تنزيل") + (" / اتلمست ✓" if played else " / مالمستهاش"))

        with item(10.2, "رسالة صوتية من المشرف للطالب"):
            ok_s, logs_s = record_voice("supervisor")
            lines_s = voice_lines(logs_s, "supervisor")
            stopped_s = next((ln for ln in lines_s if "recording stopped" in ln), "")
            uploaded_s = next((ln for ln in lines_s if "uploaded" in ln), "")
            record(10.2, "رسالة صوتية من المشرف للطالب", ok_s,
                   (" · ".join(x for x in (stopped_s, uploaded_s) if x))[:400] or "مفيش لوج VoiceMsg")

        # ١١: إشعار
        with item(11, "إشعار واصل"):
            rc, out, _ = sh("adb shell dumpsys notification --noredact | grep -a -i '%s'" % PKG)
            shot("notifications")
            record(11, "إشعار واصل", PKG in out and ("رسالة" in out or "دفعة" in out or "طلب" in out),
                   out[:160].replace("\n", " "))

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
            # كارت «الأذان» على بوابة الإسلاميات نفسها (زي ما سكريبت اللقطات بيعمل).
            opened = tap_text("الأذان", optional=True, wait=3)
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

            sh("adb logcat -c")
            # زر «تجربة» أيقونة بـcontentDescription في آخر صف في الكتالوج —
            # مش ظاهر على الشاشة قبل السكرول، وuiautomator مابيرجّعش غير
            # العناصر الظاهرة، فالضغطة كانت بتفشل واللوج يفضل فاضي.
            played = False
            for _ in range(8):
                nodes = dump_ui()
                n = find(nodes, "تجربة")
                if n is not None:
                    px, py, _c = resolve_point(nodes, n)
                    if px is not None:
                        sh("adb shell input tap %d %d" % (px, py))
                        played = True
                        break
                sh("adb shell input swipe 540 1500 540 900 300")
                time.sleep(1.0)
            if not played:
                note("مالقيتش زر «تجربة» في كتالوج الأذان — الشاشة: %s" % screen_texts()[:200])
            time.sleep(2.0)
            before = last_source()
            if not before:
                note("مفيش سطر adhanSource= بعد الضغط على «تجربة»")
            ok_before = "bundled:adhan_makkah_2011" in before

            # نزّل أول صوت في القائمة وبعدها جرّب تاني
            downloaded = tap_text("تنزيل", optional=True, wait=3)
            got_file = ""
            if downloaded:
                for _ in range(20):
                    if find(dump_ui(), "حذف", "مختار"):
                        break
                    time.sleep(3)
                sh("adb logcat -c")
                tap_text("تجربة", optional=True, wait=4)
                time.sleep(1.5)
                got_file = last_source()
            ok_after = ("adhanSource=adhan-" in got_file) and (".mp3" in got_file)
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
            # كارت الصلاة في الرئيسية بيتغيّر اسمه مع الوقت («صلاة الظهر»، «صلاة العصر»…)
            # فالبند كان بيدوّر على «صلاة الفجر» بس ويفضل واقف على الرئيسية.
            _tapped = False
            for _label in ("صلاة الفجر", "صلاة الظهر", "صلاة العصر", "صلاة المغرب", "صلاة العشاء", "المواقيت"):
                if tap_text(_label, optional=True, wait=2.0):
                    _tapped = True
                    break
            if not _tapped:
                note("كارت الصلاة مش موجود على الرئيسية — بنكمل من غيره")
            tap_text("مواقيت الصلاة", optional=True, wait=3)
            time.sleep(2.5)
            shot("hijri")
            shown = screen_texts()
            months = ["محرم", "صفر", "ربيع الأول", "ربيع الثاني", "جمادى الأولى",
                      "جمادى الآخرة", "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة"]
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
            logout()
            login(email_a, pw)
            open_batches()
            open_batch(batch_name)
            # «حذف الدفعة» مش ظاهر على شاشة الدفعة نفسها دايمًا — ممكن يكون
            # جوه قائمة (⋮) أو «إعدادات». قبل كده كنا بندوّر عليه مرة واحدة
            # والبند يفشل بـ«منيو=False» من غير ما نجرّب القائمة.
            deleted = tap_text("حذف الدفعة", "حذف", wait=3, optional=True)
            if not deleted:
                for opener in ("⋮", "المزيد", "إعدادات", "إدارة الدفعة", "خيارات"):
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
            leftovers = json.dumps(body, ensure_ascii=False).count(batch_name)
            record(15, "حذف دفعة + مفيش بقايا", deleted and gone and leftovers == 0,
                   "منيو=%s / اختفت=%s / بقايا=%s" % (deleted, gone, leftovers))
            cohort_id = ""

    finally:
        # تنظيف دفعات الاختبار دايمًا — حتى لو حصل استثناء في نص المصفوفة.
        try:
            cleanup_test_batches(acc, api_key)
        except Exception as _exc:  # noqa: BLE001
            note("تنظيف: %s" % _exc)
        # لوج الكراشات
        rc, out, _ = sh("adb logcat -d -b crash 2>/dev/null | tail -120")
        if out.strip():
            note("CRASHBUFFER:\n%s" % out[-3000:])
        rc, out2, _ = sh("adb logcat -d 2>/dev/null | grep -a -A 25 'FATAL EXCEPTION' | head -80")
        if out2.strip():
            note("FATAL EXCEPTION:\n%s" % out2[-3000:])

        # دفعات الاختبار بتتمسح دايمًا — قبل الحسابات، وحتى لو البنود فشلت.
        cleanup_test_batches(acc, api_key)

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
        # العدد ده مش «تجميل»: لو رحلة الاختبار وقفت في نصها، البنود اللي بعدها
        # مش بتتسجل خالص، والجوب كان بيرجع أخضر وهو مغطي جزء بس. الحد الأدنى
        # أقل من ١٩ (عدد البنود) عشان البنود الاختيارية مسموح إنها تتخطى.
        EXPECTED_MIN_ITEMS = 22
        incomplete = len(RESULTS) < EXPECTED_MIN_ITEMS
        lines.append("")
        lines.append("PASS: %d / %d — FAIL: %d" % (len(RESULTS) - len(fails), len(RESULTS), len(fails)))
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
            _rc = 1
        else:
            _rc = 0 if not fails else 1
    return _rc


def cleanup_test_batches(acc, api_key):
    """يمسح الدفعات التجريبية في الآخر — حتى لو البنود فشلت.

    من غير كده كل رن بيسيب دفعة على السيرفر/فايرستور، ودي مخلفات في بيانات
    المستخدم مش في مساحة الاختبار.
    """
    token = (acc or {}).get("A", {}).get("token")
    if not token:
        return
    try:
        code, body = srv_get("/batch", token)
        if code != 200:
            note("تنظيف: مش قادر أجيب الدفعات (%s)" % code)
            return
        for b in (body or {}).get("batches", []) or []:
            if not str(b.get("title", "")).startswith("QA-"):
                continue
            bid = b.get("id")
            if not bid:
                continue
            dc, _db = http_json(
                SERVER_BASE + "/batch/" + bid + "?client_op_id=qa-cleanup-%s" % bid,
                token=token, method="DELETE",
            )
            note("تنظيف: حذف دفعة %s (%s) -> %s" % (b.get("title"), bid, dc))
    except Exception as exc:  # noqa: BLE001
        note("تنظيف: استثناء %s" % exc)


if __name__ == "__main__":
    sys.exit(main())
