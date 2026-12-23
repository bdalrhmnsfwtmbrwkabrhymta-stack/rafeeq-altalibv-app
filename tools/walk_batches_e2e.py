#!/usr/bin/env python3
"""اختبار وظيفي حقيقي لدفعاتي على المحاكي بحسابين: إنشاء دفعة، انضمام بكود،
قبول من المشرف، دخول تلقائي للطالب، شات في الاتجاهين، وبحث بالاسم.
كل خطوة بتتصور وبتتسجل PASS/FAIL في walk_batches.log.

الملاحظات اللي بنى عليها الكود:
- خانات Compose ما بتبلّغش focused="true" في uiautomator dump، فالكتابة بتتحقق
  بالنتيجة: بعد input text بنقرأ الخانة نفسها ونتأكد إن النص وصلها (794 فشل
  بسبب التحقق بحالة التركيز).
- إحداثيات الخانة بتتقرأ من جديد بعد ما الكيبورد يفتح، لأن الشاشة بتتحرك.
"""

import argparse
import os
import random
import re
import string
import sys
import time
import xml.etree.ElementTree as ET

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from walk_dofaati import DEFAULT_PACKAGE, dump_xml, find, nodes, sh, shot, tap  # noqa: E402


KEY = "AIzaSyCDqhTdK6s-9xLDBfiGAkKrjJJz3xfqIiY"

HOME_MARKERS = ("محاضراتي", "أدوات المذاكرة", "المصحف", "مركز الألعاب", "دفعات")
OUT_DIR = "walk-scan-output"
LOC_SEEN = {}

FS_PROJECT = os.environ.get("FS_PROJECT", "gen-lang-client-0819404609")
FS_DB = os.environ.get("FS_DB", "ai-studio-android-rafeeqal-2a1cdf27-b344-4f10-b858-04c53610ba1d")
FS_BASE = "https://firestore.googleapis.com/v1/projects/%s/databases/%s/documents" % (FS_PROJECT, FS_DB)


def _fs_http(url, body=None, token=None, timeout=45):
    import json as _json
    import urllib.error
    import urllib.request
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    data = None if body is None else _json.dumps(body).encode()
    req = urllib.request.Request(url, data=data, headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            return r.status, _json.loads(r.read().decode() or "{}")
    except urllib.error.HTTPError as e:
        raw = e.read().decode(errors="replace")
        try:
            return e.code, _json.loads(raw or "{}")
        except Exception:  # noqa: BLE001
            return e.code, {"raw": raw[:300]}
    except Exception as e:  # noqa: BLE001
        return 0, {"error": str(e)}


def fs_signin(email, password):
    """يدخل بالحساب ويرجّع (idToken, uid) — عشان نقرأ Firestore بنفس صلاحيات المستخدم."""
    _st, d = _fs_http("https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=" + KEY,
                      {"email": email, "password": password, "returnSecureToken": True})
    return d.get("idToken", ""), d.get("localId", "")


def fs_find_cohort(code, token):
    """يلاقي مستند الدفعة من الكود (collection cohorts، الحقل code)."""
    body = {"structuredQuery": {"from": [{"collectionId": "cohorts"}],
                                "where": {"fieldFilter": {"field": {"fieldPath": "code"},
                                                          "op": "EQUAL",
                                                          "value": {"stringValue": code}}}}}
    _st, d = _fs_http(FS_BASE + ":runQuery", body, token)
    docs = [r.get("document") for r in (d if isinstance(d, list) else []) if r.get("document")]
    if not docs:
        return "", _st
    return docs[0]["name"].split("/documents/")[-1].split("/")[-1], _st


def fs_cohort_for_user(token, uid):
    """بيلاقي مسار الدفعة من collectionGroup(members) — نفس كويري التطبيق.
    runQuery على cohorts مباشرة بترجع 403 من قواعد Firestore."""
    body = {"structuredQuery": {"from": [{"collectionId": "members", "allDescendants": True}],
                                "where": {"fieldFilter": {"field": {"fieldPath": "userId"},
                                                          "op": "EQUAL",
                                                          "value": {"stringValue": uid}}}}}
    _st, d = _fs_http(FS_BASE + ":runQuery", body, token)
    docs = [r.get("document") for r in (d if isinstance(d, list) else []) if r.get("document")]
    if not docs:
        return "", _st
    parts = docs[0]["name"].split("/documents/")[-1].split("/")
    return (parts[1] if len(parts) >= 2 else ""), _st


def fs_member_count(token, uid):
    """عدد مستندات العضوية للمستخدم — القراءة المباشرة للمستند بترجع 403 من القواعد،
    فبنستخدم نفس كويري التطبيق: collectionGroup(members) where userId == uid."""
    if not (token and uid):
        return None, 0
    body = {"structuredQuery": {"from": [{"collectionId": "members", "allDescendants": True}],
                                "where": {"fieldFilter": {"field": {"fieldPath": "userId"},
                                                          "op": "EQUAL",
                                                          "value": {"stringValue": uid}}}}}
    _st, d = _fs_http(FS_BASE + ":runQuery", body, token)
    docs = [r for r in (d if isinstance(d, list) else []) if r.get("document")]
    return _st, len(docs)


def fs_doc_status(path, token):
    _st, _d = _fs_http(FS_BASE + path, token=token)
    return _st


def ensure_account(email, password, log):
    """بيعمل حساب الإيميل/كلمة السر عن طريق Identity Toolkit (نفس مزوّد التطبيق)."""
    import json as _json
    import urllib.error
    import urllib.request

    def call(ep, body):
        req = urllib.request.Request(
            "https://identitytoolkit.googleapis.com/v1/%s?key=%s" % (ep, KEY),
            data=_json.dumps(body).encode(),
            headers={"Content-Type": "application/json"},
        )
        try:
            with urllib.request.urlopen(req, timeout=45) as r:
                return r.status, _json.loads(r.read().decode() or "{}")
        except urllib.error.HTTPError as e:
            return e.code, _json.loads(e.read().decode() or "{}")
        except Exception as e:  # noqa: BLE001
            return 0, {"error": str(e)}

    status, data = call("accounts:signUp", {"email": email, "password": password, "returnSecureToken": True})
    if status == 200 and data.get("idToken"):
        return True
    if "EMAIL_EXISTS" in str(data):
        status, data = call("accounts:signInWithPassword",
                            {"email": email, "password": password, "returnSecureToken": True})
        return status == 200 and bool(data.get("idToken"))
    log("فشل إنشاء الحساب %s: %s %s" % (email, status, str(data)[:160]))
    return False


def clear_auth_session(package, log):
    """يخرج من الحساب بمسح جلسة Firebase بس (من غير مسح بيانات التطبيق).

    التطبيق لما بيعمل تسجيل خروج بيسيب جلسة مكسورة، فالدخول اللي بعده بيفضل
    على شاشة الدخول (باج اتأكد في بناء 812). هنا بنمسح ملفات الجلسة بس،
    فالدخول بيبقى نظيف والبيانات المحلية (Room) بتفضل زي ما هي.
    """
    out = sh("adb shell run-as %s ls shared_prefs" % package, timeout=60)
    log("shared_prefs: %s" % " ".join(out.split())[:300])
    removed = []
    for name in out.split():
        low = name.lower()
        if "firebase" in low or "auth" in low or "credential" in low:
            sh("adb shell run-as %s rm -f shared_prefs/%s" % (package, name), timeout=60)
            removed.append(name)
    log("مسحت جلسة: %s" % (removed or "مفيش ملفات جلسة"))
    sh("adb shell am force-stop %s" % package, timeout=90)
    start_app(package)
    time.sleep(4)
    return bool(find(dump_xml(), "تسجيل الدخول"))


def start_app(package):
    """يشغّل التطبيق من غير --ez walk_mode: ده اللي كان بيحوّل المشي لوضع الضيف (788)."""
    sh("adb shell am force-stop %s" % package, timeout=90)
    time.sleep(1)
    out = sh("adb shell am start -n %s/.MainActivity" % package, timeout=120)
    if "Error" in out:
        sh("adb shell monkey -p %s -c android.intent.category.LAUNCHER 1" % package, timeout=180)
    time.sleep(5)
    return out


def hide_keyboard():
    """يقفل الكيبورد بس لو مفتوح فعلاً."""
    out = sh("adb shell dumpsys input_method 2>/dev/null | grep -m1 mInputShown", timeout=60)
    if "mInputShown=true" in out:
        sh("adb shell input keyevent 4", timeout=30)
        time.sleep(0.7)


def edit_nodes(xml):
    """خانات الكتابة (EditText) بترتيبها على الشاشة، بحدودها الحقيقية."""
    out = []
    if not xml:
        return out
    try:
        root = ET.fromstring(xml)
    except Exception:  # noqa: BLE001
        return out
    for n in root.iter("node"):
        if "EditText" not in (n.get("class") or ""):
            continue
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds") or "")
        if not m:
            continue
        x1, y1, x2, y2 = map(int, m.groups())
        if x2 <= x1 or y2 <= y1:
            continue
        out.append({"cx": (x1 + x2) // 2, "cy": (y1 + y2) // 2,
                    "rect": (x1, y1, x2, y2),
                    "text": (n.get("text") or "").strip()})
    return out


def masked(t):
    """خانة كلمة المرور بترجع نقط/نجوم في الـdump بدل النص الحقيقي."""
    return bool(t) and set(t) <= set("\u2022*\u00b7\u25cf\u25cb\u066d")


def clear_edits():
    """يمسح محتوى الخانة اللي عليها التركيز."""
    sh("adb shell input keyevent 123", timeout=30)
    sh("adb shell input keyevent " + " ".join(["67"] * 40), timeout=60)
    time.sleep(0.5)


def type_at(idx, value, log, tries=3):
    """يكتب في خانة الكتابة رقم idx ويتأكد إن النص وصل لنفس الخانة."""
    probe = value[:6]
    for _ in range(tries):
        fields = edit_nodes(dump_xml())
        if len(fields) <= idx:
            log("عدد خانات الكتابة %d — مش لاقي خانة رقم %d" % (len(fields), idx + 1))
            return False
        # الكيبورد المفتوح بيغطي الخانات اللي تحت، فبنقفله قبل ما ندوس على خانة جديدة
        hide_keyboard()
        fields = edit_nodes(dump_xml())
        if len(fields) <= idx:
            log("عدد خانات الكتابة %d — مش لاقي خانة رقم %d" % (len(fields), idx + 1))
            return False
        f = fields[idx]
        tap(f["cx"], f["cy"])
        fields = edit_nodes(dump_xml())
        if len(fields) > idx:
            f = fields[idx]
        if f["text"]:  # فيها نص قديم (أو تراكم من محاولة سابقة) — نمسحه الأول
            clear_edits()
        sh('adb shell input text "%s"' % value.replace(" ", "%s"), timeout=60)
        time.sleep(0.7)
        fields = edit_nodes(dump_xml())
        got = fields[idx]["text"] if len(fields) > idx else ""
        if probe in got:
            return True
        if masked(got) and len(got) >= len(value) - 1:
            # كلمة المرور بتظهر نقط، فمفيش طريقة نقارن النص — بنقارن الطول
            return True
        for i, other in enumerate(fields):
            if probe in other["text"] and i != idx:
                log("النص راح لخانة %d بدل %d (بسيبها زي ما هي وأعيد)" % (i + 1, idx + 1))
        log("الكتابة في خانة %d ماوصلتش (%s)" % (idx + 1, "مخفية %d حرف" % len(got) if masked(got) else repr(got)))
    return False


def type_slow(idx, value, log, tries=2):
    """يكتب حرف حرف. خانة البحث في Compose بتلخبط النص لما يتبعت كله مرة واحدة."""
    for _ in range(tries):
        hide_keyboard()
        fields = edit_nodes(dump_xml())
        if len(fields) <= idx:
            log("عدد خانات الكتابة %d — مش لاقي خانة رقم %d" % (len(fields), idx + 1))
            return False
        f = fields[idx]
        tap(f["cx"], f["cy"])
        fields = edit_nodes(dump_xml())
        if len(fields) > idx:
            f = fields[idx]
        if f["text"]:
            clear_edits()
        for ch in value:
            sh('adb shell input text "%s"' % ("%s" if ch == " " else ch), timeout=30)
            time.sleep(0.35)
        time.sleep(0.8)
        fields = edit_nodes(dump_xml())
        got = fields[idx]["text"] if len(fields) > idx else ""
        log("نص خانة %d بعد الكتابة البطيئة: %r" % (idx + 1, got))
        if value in got:
            return True
    return False


def field_index_for(label, log):
    """رقم خانة الكتابة اللي النص label جواها."""
    xml = dump_xml()
    n = find(xml, label)
    if not n:
        log("مش لاقي «%s» على الشاشة" % label)
        return None
    for i, f in enumerate(edit_nodes(xml)):
        x1, y1, x2, y2 = f["rect"]
        if x1 <= n["cx"] <= x2 and y1 <= n["cy"] <= y2:
            return i
    log("«%s» مش جوه أي خانة كتابة" % label)
    return None


def type_label(label, value, log):
    """يكتب في الخانة اللي عليها النص label، ويتأكد إن النص وصلها."""
    idx = field_index_for(label, log)
    if idx is None:
        return False
    return type_at(idx, value, log)



def raw_nodes(xml):
    """كل عناصر الـdump بحدودها، حتى اللي من غير نص (زي زر ×)."""
    out = []
    if not xml:
        return out
    try:
        root = ET.fromstring(xml)
    except Exception:
        return out
    for n in root.iter("node"):
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds") or "")
        if not m:
            continue
        x1, y1, x2, y2 = map(int, m.groups())
        if x2 <= x1 or y2 <= y1:
            continue
        out.append({"x1": x1, "y1": y1, "x2": x2, "y2": y2,
                    "cx": (x1 + x2) // 2, "cy": (y1 + y2) // 2,
                    "label": (n.get("text") or "").strip() or (n.get("content-desc") or "").strip(),
                    "clickable": n.get("clickable") == "true",
                    "cls": n.get("class") or ""})
    return out


def tap_sheet_close(xml, log):
    """يدوّر على زر إغلاق الشيت (×) من غير نص: أصغر عنصر قابل للنقر في شمال فوق."""
    items = raw_nodes(xml)
    if not items:
        return False
    width = max(i["x2"] for i in items)
    height = max(i["y2"] for i in items)
    cands = [i for i in items
             if i["clickable"] and i["cx"] < 0.28 * width and 0.12 * height < i["cy"] < 0.45 * height]
    if not cands:
        log("مالقيتش عنصر قابل للنقر في شمال فوق (زر الإغلاق)")
        return False
    cands.sort(key=lambda i: (i["x2"] - i["x1"]) * (i["y2"] - i["y1"]))
    t = cands[0]
    log("زر الإغلاق بالاحتمال: class=%s نص=%r حدود=(%d,%d)-(%d,%d)" % (t["cls"], t["label"], t["x1"], t["y1"], t["x2"], t["y2"]))
    tap(t["cx"], t["cy"])
    return True

def tap_city():
    """يختار مدينة من قائمة شاشة تحديد الموقع (من غير GPS ومن غير إذن)."""
    items = nodes(dump_xml())
    for n in items:
        if n["label"].strip() == "القاهرة":
            tap(n["cx"], n["cy"])
            return "القاهرة"
    for n in items:
        lab = n["label"].strip()
        if lab.startswith("القاهرة") and "ابحث" not in lab and "بحث" not in lab:
            tap(n["cx"], n["cy"])
            return lab
    return None


def tap_exact(label):
    """يدوس على عنصر نصه بالظبط label (مش أي نص فيه label)."""
    for n in nodes(dump_xml()):
        if n["label"].strip() == label:
            tap(n["cx"], n["cy"])
            return True
    return False


def tap_label(label, log=None, log_note=""):
    n = find(dump_xml(), label)
    if not n:
        if log:
            log("مش لاقي «%s» %s" % (label, log_note))
        return False
    tap(n["cx"], n["cy"])
    return True


def tap_scroll(labels, tries=4):
    """يدوس زرار ممكن يكون تحت الشاشة: يقفل الكيبورد، يجرب، ولو مش موجود يسحب ويجرب تاني."""
    for _ in range(tries):
        hide_keyboard()
        hit = tap_first(labels)
        if hit:
            return hit
        swipe_up(1)
    return None


def tap_first(labels):
    """يدوس أول زرار موجود من القايمة: الأول مطابقة كاملة، وبعدها مطابقة جزئية.

    مهم عشان نص زي «اعمل دفعة لسكشنك وابعت الكود لزمايلك» فيه «اعمل دفعة» ومش زرار.
    """
    for lab in labels:
        if tap_exact(lab):
            return lab
    for lab in labels:
        if tap_label(lab):
            return lab
    return None


def screen_labels(limit=25):
    """أول نصوص الشاشة — للتشخيص لما خطوة تفشل."""
    try:
        labels = [n["label"] for n in nodes(dump_xml())]
    except Exception:  # noqa: BLE001
        return ""
    return " | ".join(labels[:limit])


def dismiss_system_dialogs(log):
    for label in ("إيقاف الأذان", "Allow", "أثناء الاستخدام", "While using the app", "OK",
                  "السماح", "ليس الآن"):
        n = find(dump_xml(), label)
        if n:
            tap(n["cx"], n["cy"])
            log("قفلت نافذة نظام: %s" % label)
            time.sleep(1.0)


def wait_text(needle, tries=12, delay=1.5):
    for _ in range(tries):
        if find(dump_xml(), needle):
            return True
        time.sleep(delay)
    return False


def find_code(xml):
    """كود الدفعة ٨ أرقام من نص الشاشة (ممكن يظهر «1234 5678» أو «كود الدفعة: 12345678»)."""
    items = nodes(xml)
    for n in items:  # الأولوية لنص جنبه كلمة كود
        if "كود" in n["label"]:
            m = re.search(r"(\d{4}\s?\d{4})", n["label"])
            if m:
                return re.sub(r"\D", "", m.group(1))
    for n in items:
        m = re.search(r"(?<!\d)(\d{4}\s?\d{4})(?!\d)", n["label"])
        if m:
            return re.sub(r"\D", "", m.group(1))
    return None


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--package", default=DEFAULT_PACKAGE)
    ap.add_argument("--out", default="walk-scan-output")
    ap.add_argument("--leave", default="0")
    args = ap.parse_args()
    global OUT_DIR
    OUT_DIR = args.out

    lines = []

    def log(msg):
        line = "[%s] %s" % (time.strftime("%H:%M:%S"), msg)
        lines.append(line)
        print(line, flush=True)
        try:
            with open(os.path.join(args.out, "walk_batches.log"), "w", encoding="utf-8") as f:
                f.write("\n".join(lines) + "\n")
        except Exception:  # noqa: BLE001
            pass

    verdicts = []

    def result(name, ok, note=""):
        verdicts.append("%s: %s %s" % ("PASS" if ok else "FAIL", name, note))
        log("%s: %s %s" % ("PASS" if ok else "FAIL", name, note))

    os.makedirs(args.out, exist_ok=True)
    rnd = "".join(random.choice(string.ascii_lowercase + string.digits) for _ in range(6))
    pwd = "Bat" + rnd + "2026x"
    email_a = "bat-e2e-a-%s@example.com" % rnd
    email_b = "bat-e2e-b-%s@example.com" % rnd
    batch_name = "Batch %s" % rnd[:4]   # ASCII: input text مش بيكتب عربي
    search_term = rnd[:4]
    log("الحسابات: A=%s B=%s | الدفعة=%s" % (email_a, email_b, batch_name))

    def reveal_password(log):
        """يكشف خانة كلمة المرور ويقرأ النص الحقيقي — إثبات إن الكتابة وصلت صح."""
        eye = find(dump_xml(), "إظهار كلمة المرور")
        if not eye:
            return None
        tap(eye["cx"], eye["cy"])
        time.sleep(0.9)
        fields = edit_nodes(dump_xml())
        val = fields[1]["text"] if len(fields) > 1 else ""
        log("كلمة المرور في الخانة (مكشوفة): %r — مطابقة=%s" % (val, val == pwd))
        hide = find(dump_xml(), "إخفاء كلمة المرور")
        if hide:
            tap(hide["cx"], hide["cy"])
            time.sleep(0.6)
        return val

    def login_with(email):
        ok_user = type_at(0, email, log)
        ok_pass = type_at(1, pwd, log)
        log("ملء شاشة الدخول: المستخدم=%s كلمة المرور=%s" % (ok_user, ok_pass))
        reveal_password(log)
        hide_keyboard()
        btn = find(dump_xml(), "تسجيل الدخول")
        if not btn:
            log("مالقيتش زرار تسجيل الدخول — %s" % screen_labels())
            return False
        tap(btn["cx"], btn["cy"])
        time.sleep(6)
        dismiss_system_dialogs(log)
        return True

    def finish_onboarding(who):
        """بعد أول دخول: استكمال البيانات (اسم/موبايل/مرحلة/صف) وبعدها تنبيه تأكيد الإيميل."""
        for _ in range(8):
            xml = dump_xml()
            if any(m in xml for m in HOME_MARKERS):
                return True
            if "استكمال بيانات الحساب" in xml:
                log("استكمال البيانات (%s): %s" % (who, shot(args.out, "E12_onboarding_%s" % who)))
                fields = edit_nodes(xml)
                log("تشخيص خانات الاستكمال: %d خانة %s" % (
                    len(fields), [(f["rect"], f["text"][:12]) for f in fields]))
                # الخانات الفاضية بالترتيب: الاسم الأول، وبعده رقم الموبايل.
                # البحث بحدود النص مش مضمون في Compose (النص في صف RTL جنب الخانة).
                empty = [i for i, f in enumerate(fields) if not f["text"]]
                if len(empty) >= 2:
                    type_at(empty[0], "Test Student", log)
                    type_at(empty[1], "01000000000", log)
                elif len(empty) == 1:
                    type_at(empty[0], "01000000000", log)
                else:
                    log("مفيش خانات فاضية في شاشة استكمال البيانات")
                hide_keyboard()
                if tap_label("المرحلة الدراسية", log):
                    time.sleep(1.3)
                    if not tap_label("الجامعة / المعاهد العليا", log):
                        log("مالقيتش خيار الجامعة في قائمة المرحلة")
                    time.sleep(1.5)
                if tap_label("الصف الدراسي", log):
                    time.sleep(1.3)
                    if not tap_label("الفرقة الأولى الجامعية", log):
                        log("مالقيتش خيار الفرقة الأولى في قائمة الصف")
                    time.sleep(1.5)
                log("قبل التأكيد (%s): %s | %s" % (who, shot(args.out, "E13_onboarding_filled_%s" % who), screen_labels(22)))
                if tap_label("تأكيد والمتابعة", log):
                    time.sleep(7)
                    dismiss_system_dialogs(log)
                continue
            if "تأكيد البريد الإلكتروني" in xml or "المتابعة إلى متعلم" in xml:
                log("تنبيه تأكيد الإيميل (%s): %s" % (who, shot(args.out, "E14_verify_%s" % who)))
                tap_label("المتابعة إلى متعلم", log)
                time.sleep(5)
                continue
            if "تحديد الموقع" in xml or "موقع الصلاة" in xml:
                LOC_SEEN[who] = LOC_SEEN.get(who, 0) + 1
                log("شاشة تحديد الموقع (%s) مرة %d: %s" % (who, LOC_SEEN[who], shot(args.out, "E15_location_%s" % who)))
                if LOC_SEEN[who] > 1:
                    log("تنبيه: شيت الموقع ظهر تاني (%s) — المفروض يظهر مرة واحدة" % who)
                _rn = raw_nodes(xml)
                try:
                    with open(os.path.join(args.out, "dump_location_%s.xml" % who), "w", encoding="utf-8") as _f:
                        _f.write(xml or "")
                except Exception:  # noqa: BLE001
                    pass
                _maxx = max([i["x2"] for i in _rn] or [1])
                _maxy = max([i["y2"] for i in _rn] or [1])
                _cities = [i["label"] for i in _rn if i["label"].startswith("القاهرة") or i["label"].startswith("الجيزة") or i["label"].startswith("الإسكندرية")]
                log("قايمة المدن مفتوحة (%s): %s" % (who, _cities[:4]))
                _close_nodes = [i for i in _rn if ("إغلاق" in i["label"]) or ("close" in i["label"].lower())]
                log("نود زر الإغلاق (%s): %s" % (who, [(i["label"], i["clickable"], (i["x1"], i["y1"], i["x2"], i["y2"])) for i in _close_nodes[:3]] or "مالقيتش نود فيه إغلاق"))
                _top = [i for i in _rn if i["y2"] < 0.35 * _maxy]
                log("أعلى نودات الشيت (%s): %s" % (who, [(i["label"][:18], i["clickable"], (i["x1"], i["y1"], i["x2"], i["y2"])) for i in _top[:12]]))
                if not LOC_SEEN.get(who + "_x"):
                    LOC_SEEN[who + "_x"] = True
                    _corner = [i for i in _rn if i["clickable"] and 40 <= i["x1"] <= 260
                               and 440 <= i["y1"] <= 700 and (i["x2"] - i["x1"]) <= 220]
                    _corner.sort(key=lambda i: (i["x2"] - i["x1"]) * (i["y2"] - i["y1"]))
                    log("نودات قابلة للنقر في الركن الشمال العلوي (%s): %s" % (
                        who, [(i["label"][:14], (i["x1"], i["y1"], i["x2"], i["y2"])) for i in _corner[:5]] or "مفيش"))
                    _first = not LOC_SEEN.get("x_reported")
                    if _first:
                        LOC_SEEN["x_reported"] = True
                        result("نود زر X ظاهر في شجرة الشيت", bool(_corner))

                    def _sheet_up():
                        _x = dump_xml()
                        return ("تحديد الموقع" in _x) or ("موقع الصلاة" in _x)

                    if _corner:
                        t = _corner[0]
                        log("بدوس على مركز نود الركن (%s): (%d,%d) bounds=(%d,%d)-(%d,%d)" % (
                            who, t["cx"], t["cy"], t["x1"], t["y1"], t["x2"], t["y2"]))
                        tap(t["cx"], t["cy"])
                    else:
                        log("مفيش نود في الركن (%s) — بدوس على المكان المرئي (118,568)" % who)
                        tap(118, 568)
                    time.sleep(2.5)
                    _still = _sheet_up()
                    log("بعد دوسة زر X (%s): الشيت لسه ظاهر؟ %s | %s" % (
                        who, _still, shot(args.out, "E15b_location_x_%s" % who)))
                    if _first:
                        result("دوسة زر X قفلت الشيت", not _still)

                    if _still:
                        log("بدوس على الخلفية الغامقة بره الشيت (%s): (540,2300)" % who)
                        tap(540, 2300)
                        time.sleep(2.5)
                        _still2 = _sheet_up()
                        log("بعد دوسة الخلفية (%s): الشيت لسه ظاهر؟ %s | %s" % (
                            who, _still2, shot(args.out, "E15c_location_bg_%s" % who)))
                        if _first:
                            result("دوسة الخلفية الغامقة قفلت الشيت", not _still2)
                    time.sleep(1)
                city = tap_city()
                if not city:
                    log("مالقيتش مدينة في القائمة — بجرّب زرار تحديد الموقع الآن")
                    tap_label("تحديد الموقع الآن", log)
                else:
                    log("اخترت المدينة: %s" % city)
                time.sleep(5)
                dismiss_system_dialogs(log)
                continue
            # أي شاشة ترحيب/أذونات تانية: ندوس زرار التخطي أو المتابعة اللي فيها
            skipped = False
            for lab in ("تخطي الآن والمتابعة", "تخطي الآن", "ليس الآن", "تخطي",
                        "متابعة", "ابدأ الآن", "ابدأ", "حسنًا", "تم"):
                if tap_exact(lab):
                    log("دست «%s» في شاشة ترحيب (%s)" % (lab, who))
                    time.sleep(3)
                    skipped = True
                    break
            if skipped:
                continue
            log("شاشة غير متوقعة بعد الدخول (%s): %s" % (who, screen_labels(22)))
            log("صورة الشاشة غير المتوقعة: %s" % shot(args.out, "E16_unknown_%s" % who))
            time.sleep(2)
        return False

    def ensure_login_screen():
        """يوصّلنا لشاشة الدخول بالخروج من الحساب من القائمة الجانبية.

        مهم: مش بنمسح بيانات التطبيق، لأن الدفعات بتتخزن محليًا (Room) والتطبيق
        ما عندوش مسار بيعيد تحميلها من السحابة بعد مسح البيانات (باج حقيقي).
        """
        xml = dump_xml()
        if not any(find(xml, m) for m in ("القائمة الجانبية", "تسجيل الدخول", "كلمة المرور",
                                          "محاضراتي", "دفعات", "مُتعلِّم")):
            # التطبيق مش في المقدمة (مثلاً المحاكي على شاشة التطبيقات)
            log("التطبيق مش في المقدمة — بشغّله")
            start_app(args.package)
            time.sleep(3)
        ok = clear_auth_session(args.package, log)
        log("الخروج من الحساب (مسح الجلسة): %s" % ("PASS" if ok else "FAIL"))
        return ok

    def open_app_as(email, tag):
        """يدخل بالحساب المطلوب: خروج من الحساب الحالي (من غير مسح البيانات)."""
        if not ensure_login_screen():
            log("الخروج ما نجحش — بمسح بيانات التطبيق (ده بيمسح الدفعات المحلية)")
            sh("adb shell pm clear %s" % args.package, timeout=90)
            start_app(args.package)
            for _ in range(15):
                if find(dump_xml(), "تسجيل الدخول") or find(dump_xml(), "كلمة المرور"):
                    break
                time.sleep(2)
        dismiss_system_dialogs(log)
        login_with(email)
        time.sleep(2)
        finish_onboarding(tag)
        home = False
        for _ in range(12):
            xml = dump_xml()
            if any(m in xml for m in HOME_MARKERS):
                home = True
                break
            time.sleep(1.5)
        log("دخول %s: %s | %s" % (tag, "PASS" if home else "FAIL", screen_labels()))
        log("صورة دخول %s: %s" % (tag, shot(args.out, "E10_login_%s" % tag)))
        return home

    def open_dofaati(tag):
        xml = dump_xml()
        # الشاشة الرئيسية فيها تاب سفلي اسمه «دفعات»، وشاشة الدفعات عنوانها «دفعاتي»
        n = find(xml, "دفعاتي") or find(xml, "دفعات")
        if not n:
            swipe_up(1)
            n = find(dump_xml(), "دفعاتي") or find(dump_xml(), "دفعات")
        if not n:
            log("مالقيتش تبويب دفعات (%s) — %s" % (tag, screen_labels()))
            return False
        tap(n["cx"], n["cy"])
        time.sleep(3)
        log("دفعاتي (%s): %s | %s" % (tag, shot(args.out, "E11_dofaati_%s" % tag), screen_labels(15)))
        return True

    code = None
    uid_a = ""
    uid_b = ""
    cohort_id = ""

    # ---------- 1) المشرف بيعمل الدفعة ----------
    ok_a = ensure_account(email_a, pwd, log)
    result("إنشاء حساب المشرف (REST)", ok_a)
    ok_b = ensure_account(email_b, pwd, log)
    result("إنشاء حساب الطالب (REST)", ok_b)

    home_a = open_app_as(email_a, "a")
    result("تسجيل دخول المشرف والوصول للرئيسية", bool(home_a))

    if home_a and open_dofaati("a"):
        opened = tap_first(("اعمل دفعة",))
        if opened:
            time.sleep(3)
            log("شاشة إنشاء الدفعة: %s | %s" % (shot(args.out, "E20_create_screen"), screen_labels(15)))
            if not (find(dump_xml(), "اسم الدفعة") or find(dump_xml(), "دفعة جديدة")):
                log("شاشة الإنشاء ما فتحتش — هدوس تاني")
                tap_first(("اعمل دفعة", "دفعة جديدة"))
                time.sleep(3)
            def _on_create():
                _x = dump_xml()
                return ("دفعة جديدة" in _x) or ("اسم الدفعة" in _x)

            made = False
            for _attempt in (1, 2):
                if _attempt == 2:
                    log("إعادة محاولة إنشاء الدفعة من الأول")
                    for _ in range(3):
                        if find(dump_xml(), "دور على دفعتك"):
                            break
                        back()
                        time.sleep(1.2)
                    if not (find(dump_xml(), "دور على دفعتك") and tap_first(("اعمل دفعة",))):
                        log("مش قادر أرجع لشاشة الإنشاء — هوقف المحاولة التانية")
                        break
                    time.sleep(3.5)
                if not _on_create():
                    log("مش على شاشة «دفعة جديدة» — مش هدوس بشكل أعمى")
                    break
                ok_name = type_label("اسم الدفعة", batch_name, log) or type_at(0, batch_name, log)
                log("اسم الدفعة اتكتب: %s" % ok_name)
                hide_keyboard()
                time.sleep(1.2)
                if _on_create() and tap_label("جامعة", log):
                    time.sleep(0.8)
                if not _on_create():
                    log("الشاشة اتغيّرت بعد اختيار المرحلة — هعيد المحاولة")
                    continue
                if tap_label("أضف مادة", log):
                    time.sleep(1.0)
                    ok_subj = type_label("أضف مادة", "Biology", log) or type_at(1, "Biology", log)
                    log("المادة اتكتبت: %s" % ok_subj)
                    hide_keyboard()
                    time.sleep(1.0)
                    tap_scroll(("إضافة مادة", "إضافة"), tries=2)
                    time.sleep(1.5)
                    log("المواد بعد الإضافة: %s" % ("المواد الدراسية (1)" in dump_xml()))
                log("قبل الإنشاء: %s | %s" % (shot(args.out, "E21_create_filled"), screen_labels(18)))
                if not _on_create():
                    log("مش على شاشة الإنشاء وقت الضغط على «اعمل الدفعة» — هعيد المحاولة")
                    continue
                if tap_scroll(("اعمل الدفعة",)):
                    time.sleep(7)
                    dismiss_system_dialogs(log)
                    xml = dump_xml()
                    log("بعد الإنشاء: %s | %s" % (shot(args.out, "E22_after_create"), screen_labels(20)))
                    made = "تم إنشاء الدفعة" in xml or batch_name[:10] in xml
                    code = find_code(xml)
                    result("إنشاء الدفعة من داخل التطبيق", made, "كود=%s" % code)
                    tap_label("فتح الدفعة", log)
                    time.sleep(3)
                    break
                log("زرار «اعمل الدفعة» مش ظاهر — المحاولة %d" % _attempt)
            else:
                result("إنشاء الدفعة من داخل التطبيق", False, "زرار اعمل الدفعة مش ظاهر")
        else:
            result("إنشاء الدفعة من داخل التطبيق", False, "زرار اعمل دفعة مش ظاهر في دفعاتي")

    # ---------- 2) الطالب بينضم بكود ----------
    if code:
        home_b = open_app_as(email_b, "b")
        if home_b and open_dofaati("b"):
            if tap_first(("ادخل بكود الدفعة", "ادخل بكود")):
                time.sleep(2.5)
                log("شاشة الانضمام: %s | %s" % (shot(args.out, "E30_join_screen"), screen_labels(15)))
                # شاشة الانضمام فيها خانة واحدة مخفية فوق ٨ مربعات، فبنكتب في الخانة الأولى
                ok_code = type_at(0, code, log)
                log("الكود اتكتب: %s" % ok_code)
                hide_keyboard()
                log("قبل الإرسال: %s | %s" % (shot(args.out, "E31_join_filled"), screen_labels(15)))
                sent = tap_scroll(("ادخل الدفعة", "اطلب الانضمام", "انضمام"))
                if not sent:
                    log("مفيش زرار إرسال واضح في شاشة الانضمام — يمكن الإرسال تلقائي")
                time.sleep(8)
                xml = dump_xml()
                pending = ("استنى" in xml or "طلبك وصل" in xml or "مستني" in xml
                           or "تم الدخول" in xml or "داخل الدفعة" in xml)
                log("بعد الانضمام: %s | %s" % (shot(args.out, "E32_join_after"), screen_labels(18)))
                result("الطالب انضم بكود الدفعة", pending)
            else:
                result("الطالب انضم بكود الدفعة", False, "زرار ادخل بكود مش ظاهر")
    else:
        result("الطالب انضم بكود الدفعة", False, "مفيش كود اتقرأ من شاشة الإنشاء")

    # ---------- 3) المشرف بيوافق ----------
    approved = False
    if code:
        home_a2 = open_app_as(email_a, "a2")
        if home_a2 and open_dofaati("a2"):
            xml = dump_xml()
            if "طلب انضمام" in xml:
                log("إشعار طلب انضمام في دفعاتي: %s | %s" % (shot(args.out, "E40_pending_notice"), screen_labels(18)))
                if tap_first(("موافقة",)):
                    time.sleep(6)
                    xml = dump_xml()
                    log("بعد الموافقة: %s | %s" % (shot(args.out, "E41_after_approve"), screen_labels(18)))
                    approved = (("طلب انضمام" not in xml) or ("اتقبل" in xml) or ("تمت الموافقة" in xml)
                                or ("تم قبول" in xml) or ("وإضافته للدفعة" in xml))
                else:
                    log("مالقيتش زرار موافقة في إشعار الطلبات")
            card = find(dump_xml(), batch_name)
            if card:
                tap(card["cx"], card["cy"])
                time.sleep(3)
                log("الدفعة عند المشرف: %s | %s" % (shot(args.out, "E40_batch_admin"), screen_labels(18)))
                tap_first(("شات الدفعة",))
                time.sleep(3)
                log("شات/إدارة الدفعة: %s | %s" % (shot(args.out, "E41_admin_container"), screen_labels(18)))
                if tap_first(("الطلبات",)):
                    time.sleep(3)
                    log("طلبات الانضمام: %s | %s" % (shot(args.out, "E42_requests"), screen_labels(18)))
                    if tap_scroll(("قبول",)):
                        time.sleep(5)
                        xml = dump_xml()
                        log("بعد القبول: %s | %s" % (shot(args.out, "E43_after_approve"), screen_labels(18)))
                        approved = (("اتقبل" in xml) or ("تمت الموافقة" in xml) or ("قرارات اتاخدت" in xml)
                                    or ("تم قبول" in xml) or ("وإضافته للدفعة" in xml)
                                    or ("مفيش طلبات انضمام" in xml))
                    else:
                        log("زرار قبول مش ظاهر في شاشة الطلبات")
                else:
                    log("تاب الطلبات مش ظاهر")
            else:
                log("كارت الدفعة مش ظاهر للمشرف")
        result("موافقة المشرف على الطلب", approved)
    else:
        result("موافقة المشرف على الطلب", False, "متخطّى: مفيش كود")

    # ---------- 4) الطالب بيدخل من غير كود + شات ----------
    chat_b_sent = False
    if approved:
        home_b2 = open_app_as(email_b, "b2")
        if home_b2 and open_dofaati("b2"):
            xml = dump_xml()
            inside = batch_name in xml
            log("دفعاتي عند الطالب: %s | %s" % (shot(args.out, "E50_student_batches"), screen_labels(18)))
            result("الطالب شاف الدفعة من غير ما يكتب الكود", inside)
            _has_del = "حذف الدفعة" in xml
            _has_leave = ("مغادرة الدفعة" in xml) or ("مغادرة" in xml)
            log("كارت الطالب: «حذف الدفعة»=%s «مغادرة»=%s" % (_has_del, _has_leave))
            result("كارت الطالب مفيهوش «حذف الدفعة»", not _has_del)
            result("كارت الطالب فيه «مغادرة الدفعة»", _has_leave)
            card = find(xml, batch_name)
            if card:
                tap(card["cx"], card["cy"])
                time.sleep(3)
                if tap_label("شات الدفعة", log):
                    time.sleep(3)
                    log("شات الطالب: %s | %s" % (shot(args.out, "E51_student_chat"), screen_labels(18)))
                    _req_tab = "الطلبات" in dump_xml()
                    log("هيدر شات الطالب: «الطلبات» ظاهر؟ %s" % _req_tab)
                    result("هيدر شات الطالب مفيهوش «الطلبات»", not _req_tab)
                    ok_msg = type_label("اكتب رسالة", "Hello from student B", log) or type_at(0, "Hello from student B", log)
                    hide_keyboard()
                    if ok_msg and tap_first(("إرسال",)):
                        time.sleep(4)
                        chat_b_sent = True
                        log("بعد إرسال الطالب: %s" % shot(args.out, "E52_student_sent"))
                    result("الطالب بعت رسالة في شات الدفعة", chat_b_sent)
    else:
        result("الطالب شاف الدفعة من غير ما يكتب الكود", False, "متخطّى: الموافقة ما تمتش")

    # ---------- 5) المشرف يستقبل ويرد ----------
    if chat_b_sent:
        home_a3 = open_app_as(email_a, "a3")
        if home_a3 and open_dofaati("a3"):
            _ax = dump_xml()
            log("كارت المشرف: «حذف الدفعة»=%s «مغادرة»=%s" % ("حذف الدفعة" in _ax, "مغادرة" in _ax))
            result("كارت المشرف فيه «حذف الدفعة»", "حذف الدفعة" in _ax)
            card = find(_ax, batch_name)
            if card:
                tap(card["cx"], card["cy"])
                time.sleep(3)
                if tap_label("شات الدفعة", log):
                    time.sleep(4)
                    xml = dump_xml()
                    log("شات المشرف: %s | %s" % (shot(args.out, "E60_admin_chat"), screen_labels(18)))
                    result("هيدر شات المشرف فيه «الطلبات»", "الطلبات" in xml)
                    got = "Hello from student" in xml
                    result("المشرف استقبل رسالة الطالب", got)
                    ok_msg = type_label("اكتب رسالة", "Reply from admin A", log) or type_at(0, "Reply from admin A", log)
                    hide_keyboard()
                    if ok_msg and tap_first(("إرسال",)):
                        time.sleep(4)
                        log("بعد رد المشرف: %s" % shot(args.out, "E61_admin_reply"))

    # ---------- 6) الطالب يستقبل الرد + البحث بالاسم ----------
    if chat_b_sent:
        home_b3 = open_app_as(email_b, "b3")
        if home_b3 and open_dofaati("b3"):
            card = find(dump_xml(), batch_name)
            if card:
                tap(card["cx"], card["cy"])
                time.sleep(3)
                if tap_label("شات الدفعة", log):
                    time.sleep(4)
                    xml = dump_xml()
                    log("شات الطالب تاني: %s | %s" % (shot(args.out, "E70_student_chat2"), screen_labels(18)))
                    result("الطالب استقبل رد المشرف", "Reply from admin" in xml)
            # البحث بالاسم: نرجع من الشات لحد ما خانة البحث بتاعة دفعاتي تبان
            for _ in range(4):
                if find(dump_xml(), "دور على دفعتك"):
                    break
                back()
                time.sleep(1.5)
                _cur = dump_xml()
                if not any(m in _cur for m in ("دفعاتي", "دور على دفعتك", "شات الدفعة",
                                               "الرئيسية", "مُتعلِّم", "متعلم")):
                    log("التطبيق خرج من المقدمة وأنا برجع لدفعاتي — بشغّله تاني")
                    start_app(args.package)
                    time.sleep(7)
                    dismiss_system_dialogs(log)
                    open_dofaati("b3r")
                    break
            if find(dump_xml(), "دور على دفعتك"):
                box = find(dump_xml(), "دور على دفعتك")
                ok_search = False
                if box and code:
                    tap(box["cx"], box["cy"])
                    time.sleep(1.5)
                    # الأرقام مش بتتأثر بالـbidi، وبنكتبها مرة واحدة مش حرف حرف
                    sh('adb shell input text "%s"' % code, timeout=60)
                    time.sleep(2)
                    hide_keyboard()
                    time.sleep(2)
                    ok_search = True
                    log("البحث: اتكتب كود الدفعة «%s» في خانة البحث مرة واحدة" % code)
                else:
                    log("البحث: خانة البحث مش ظاهرة أو مفيش كود")
                xml = dump_xml()
                log("نتيجة البحث بالكود: %s | %s" % (shot(args.out, "E71_search_code"), screen_labels(18)))
                found = bool(ok_search) and (batch_name in xml)
                result("البحث بالكود لاقى الدفعة", found)
                # كود غلط: لازم مفيش نتايج
                if ok_search:
                    sh('adb shell input text "%s"' % "0", timeout=60)
                    for _ in range(9):
                        sh('adb shell input text "%s"' % "0", timeout=30)
                        time.sleep(0.05)
                    hide_keyboard()
                    time.sleep(2)
                    xml2 = dump_xml()
                    log("البحث بكود غلط: %s | %s" % (shot(args.out, "E72_search_none"), screen_labels(14)))
                    result("البحث بيفلتر (كود غلط مبقاش ظاهر)", batch_name not in xml2)
                    # البحث بالاسم (اسم الدفعة ASCII فـinput text بيكتبه صح)
                    box2 = find(dump_xml(), "اكتب اسم الدفعة أو كودها") or find(dump_xml(), "دور على دفعتك")
                    if box2:
                        tap(box2["cx"], box2["cy"])
                        time.sleep(1.5)
                        clear_edits()
                        hide_keyboard()
                        time.sleep(1)
                        sh('adb shell input text "%s"' % batch_name, timeout=60)
                        time.sleep(2)
                        hide_keyboard()
                        time.sleep(2)
                        xml3 = dump_xml()
                        log("البحث بالاسم «%s»: %s | %s" % (batch_name, shot(args.out, "E73_search_name"), screen_labels(14)))
                        result("البحث بالاسم لاقى الدفعة", batch_name in xml3)
                    else:
                        log("خانة البحث مش ظاهرة للبحث بالاسم")
            else:
                result("البحث بالاسم لاقى الدفعة", False, "خانة البحث مش ظاهرة")

    # ---------- 6.5) مغادرة الدفعة من الطالب + إثبات REST ----------
    log("--- بند ١٥: مغادرة الدفعة من الطالب ---")
    if chat_b_sent and code and args.leave == "1":
        home_b4 = open_app_as(email_b, "b4")
        if home_b4 and open_dofaati("b4"):
            xml = dump_xml()
            log("دفعاتي قبل المغادرة (b4): %s | %s" % (shot(args.out, "E56_before_leave"), screen_labels(16)))
            _leave_lbl = ""
            for _cand in ("مغادرة الدفعة", "مغادرة"):
                if _cand in xml:
                    _leave_lbl = _cand
                    break
            if _leave_lbl:
                if tap_scroll((_leave_lbl,)):
                    time.sleep(2)
                    tap_first(("تأكيد", "نعم", "موافق", "مغادرة"))
                    time.sleep(6)
                    xml = dump_xml()
                    log("بعد المغادرة: %s | %s" % (shot(args.out, "E57_after_leave"), screen_labels(18)))
                    result("الطالب قدر يغادر الدفعة والدفعة اختفت من عنده", batch_name not in xml)
                else:
                    log("زرار «%s» موجود بس مش قادر أدوس عليه" % _leave_lbl)
            else:
                log("مفيش زرار مغادرة في كارت الطالب (البناء ده لسه بيقول «حذف الدفعة»)")

            token_b, uid_b = fs_signin(email_b, pwd)
            token_a, uid_a = fs_signin(email_a, pwd)
            cohort_id, _qst = fs_cohort_for_user(token_a, uid_a)
            log("REST: كود %s → cohort_id=%s (collectionGroup(members) %s) uidA=%s uidB=%s" % (
                code, cohort_id or "؟", _qst, uid_a or "؟", uid_b or "؟"))
            if cohort_id and token_a:
                _mst, _mn = fs_member_count(token_a, uid_b)
                _ast, _an = fs_member_count(token_a, uid_a)
                log("MEMBERSHIP_LEAVE: كويري عضوية الطالب → %s عدد=%d | كويري عضوية المشرف → %s عدد=%d" % (
                    _mst, _mn, _ast, _an))
                if _leave_lbl:
                    result("مستند العضوية اتمسح من Firestore (كويري)", _mst == 200 and _mn == 0)
                    result("الدفعة نفسها لسه موجودة في Firestore", _ast == 200 and _an == 1)
            else:
                log("MEMBERSHIP_LEAVE: مش قادر أوصل للدفعة من الـREST")

            # بعد المغادرة: هل يقدر يفتح الشات؟ وبعدها يرجع بالكود
            box = find(dump_xml(), "دور على دفعتك")
            if box and _leave_lbl:
                tap(box["cx"], box["cy"])
                time.sleep(1.5)
                sh('adb shell input text "%s"' % code, timeout=60)
                time.sleep(2)
                hide_keyboard()
                time.sleep(2)
                log("بعد المغادرة — البحث بالكود: %s | %s" % (shot(args.out, "E58_search_after_leave"), screen_labels(16)))
                hit = find(dump_xml(), batch_name)
                if hit:
                    tap(hit["cx"], hit["cy"])
                    time.sleep(3)
                    _x2 = dump_xml()
                    log("بعد المغادرة — فتحت الدفعة من البحث: %s | %s" % (shot(args.out, "E59_after_leave_open"), screen_labels(16)))
                    result("الطالب مش قادر يفتح شات الدفعة بعد المغادرة", "اكتب رسالة" not in _x2)
                    _memberish = ("تمت الموافقة" in _x2) or ("عضو ·" in _x2)
                    _joinish = any(w in _x2 for w in ("ادخل الدفعة", "طلب انضمام", "مش عضو", "مش في الدفعة", "ابعت طلب"))
                    log("بعد المغادرة — الشاشة: «تمت الموافقة»=%s «عضو ·»=%s كلمة انضمام=%s" % (
                        "تمت الموافقة" in _x2, "عضو ·" in _x2, _joinish))
                    result("بعد المغادرة مش رجع عضو تلقائيًا", (not _memberish))
                    if tap_scroll(("ادخل الدفعة", "اطلب الانضمام", "انضمام")):
                        time.sleep(7)
                        _x3 = dump_xml()
                        log("بعد محاولة الرجوع بالكود: %s | %s" % (shot(args.out, "E59b_rejoin"), screen_labels(16)))
                        result("الطالب قدر يبعت طلب انضمام تاني بعد المغادرة",
                               ("طلبك وصل" in _x3) or ("استنى" in _x3) or ("مستني" in _x3))
                    else:
                        log("مفيش زرار انضمام في الشاشة اللي فتحت بعد المغادرة")
                else:
                    log("البحث بالكود بعد المغادرة مالقاش الدفعة")

            # (ج) اقفل التطبيق وافتحه: الدفعة لازم تفضل غايبة، والعضوية لسه 404
            if cohort_id:
                sh("adb shell am force-stop %s" % args.package, timeout=60)
                time.sleep(2)
                start_app(args.package)
                time.sleep(7)
                dismiss_system_dialogs(log)
                for _ in range(4):
                    if find(dump_xml(), "دفعاتي") or find(dump_xml(), "دفعات"):
                        break
                    tap_first(("تخطي الآن والمتابعة", "تخطي الآن", "ليس الآن", "تخطي", "متابعة", "تم"))
                    time.sleep(2)
                if open_dofaati("b5"):
                    _x5 = dump_xml()
                    log("بعد إعادة تشغيل التطبيق: %s | %s" % (shot(args.out, "E5A_after_restart"), screen_labels(16)))
                    result("الدفعة فضلت غايبة بعد إعادة تشغيل التطبيق", batch_name not in _x5)
                _mst2, _mn2 = fs_member_count(token_a, uid_b)
                log("MEMBERSHIP_RESTART: كويري عضوية الطالب → %s عدد=%d" % (_mst2, _mn2))
                result("العضوية لسه متمسوحة بعد إعادة التشغيل (كويري)", _mst2 == 200 and _mn2 == 0)
                # (د) بعد دقيقة: نتأكد إن مفيش مسار بيعيد العضوية لوحده
                time.sleep(60)
                _mst3, _mn3 = fs_member_count(token_a, uid_b)
                log("MEMBERSHIP_1MIN: كويري عضوية الطالب → %s عدد=%d" % (_mst3, _mn3))
                result("مفيش مسار بيعيد العضوية تلقائيًا بعد دقيقة", _mst3 == 200 and _mn3 == 0)

    if not (chat_b_sent and code and args.leave == "1"):
        log("بند المغادرة متخطّى (--leave مش متظبّط على 1) — البناء ده مش فيه إصلاح المغادرة")

    # ---------- 7) الخروج من التطبيق والدخول بحساب تاني ----------
    log("--- بند ١٢: الخروج من التطبيق والدخول بحساب تاني ---")
    _fg = dump_xml()
    if not any(m in _fg for m in ("القائمة الجانبية", "تسجيل الدخول", "كلمة المرور", "دفعاتي")):
        log("التطبيق مش في المقدمة قبل بند الخروج — بشغّله")
        start_app(args.package)
        time.sleep(7)
        dismiss_system_dialogs(log)
    for _ in range(4):
        if find(dump_xml(), "القائمة الجانبية"):
            break
        back()
        time.sleep(1.2)
        _fg2 = dump_xml()
        if not any(m in _fg2 for m in ("القائمة الجانبية", "تسجيل الدخول", "كلمة المرور", "دفعاتي")):
            log("خرجت من التطبيق وأنا بدوّر على القائمة الجانبية — بشغّله تاني")
            start_app(args.package)
            time.sleep(7)
            break
    signed_out = False
    if tap_label("القائمة الجانبية", log):
        time.sleep(1.8)
        if tap_first(("تسجيل الخروج",)):
            time.sleep(4)
            dismiss_system_dialogs(log)
            tap_first(("تأكيد", "نعم", "موافق", "خروج"))
            time.sleep(3)
            signed_out = bool(find(dump_xml(), "تسجيل الدخول"))
    log("الخروج من التطبيق: %s | %s" % (signed_out, screen_labels(10)))
    session_ok = False
    if signed_out:
        login_with(email_a)
        time.sleep(2)
        finish_onboarding("a4")
        for _ in range(10):
            if any(m in dump_xml() for m in HOME_MARKERS):
                session_ok = True
                break
            time.sleep(1.5)
    log("بعد الدخول بحساب تاني: %s | %s" % (shot(args.out, "E81_switch_account"), screen_labels(16)))
    result("الخروج من التطبيق والدخول بحساب تاني", session_ok)
    _ag = sh("adb logcat -d -v time | grep -i AuthGate", timeout=90).strip()
    try:
        with open(os.path.join(args.out, "authgate.txt"), "w", encoding="utf-8") as _f:
            _f.write(_ag + "\n")
    except Exception:  # noqa: BLE001
        pass
    _agl = _ag.splitlines() if _ag else []
    log("AuthGate: %d سطر" % len(_agl))
    for _l in (_agl[-40:] if _agl else ["مفيش سطور AuthGate في اللوج"]):
        log("  AG " + _l[:220])

    # ---------- 8) مسح بيانات التطبيق وإعادة الدخول ----------
    log("--- بند ١٣: مسح بيانات التطبيق وإعادة تسجيل الدخول ---")
    sh("adb shell pm clear %s" % args.package, timeout=90)
    start_app(args.package)
    time.sleep(3)
    for _ in range(15):
        if find(dump_xml(), "تسجيل الدخول") or find(dump_xml(), "كلمة المرور"):
            break
        time.sleep(2)
    dismiss_system_dialogs(log)
    login_with(email_a)
    time.sleep(3)
    if find(dump_xml(), "تسجيل الدخول"):
        log("شاشة الدخول لسه ظاهرة بعد المحاولة الأولى — بدوس «تسجيل الدخول» تاني")
        tap_first(("تسجيل الدخول",))
        time.sleep(5)
    _home5 = False
    for _ in range(20):
        if any(m in dump_xml() for m in HOME_MARKERS):
            _home5 = True
            break
        tap_first(("تخطي الآن والمتابعة", "تخطي الآن", "ليس الآن", "تخطي", "متابعة", "تم"))
        time.sleep(2)
    log("بعد الدخول بالحساب قبل قياس الرجوع من السحابة: home=%s | %s" % (_home5, screen_labels(12)))
    if not _home5:
        log("الحساب ما وصلش للرئيسية — بدوس «تسجيل الدخول» تالتة")
        tap_first(("تسجيل الدخول",))
        time.sleep(6)
        for _ in range(10):
            if any(m in dump_xml() for m in HOME_MARKERS):
                _home5 = True
                break
            time.sleep(2)
    finish_onboarding("a5")
    open_dofaati("a5")
    xml = dump_xml()
    log("دفعاتي بعد مسح البيانات: %s | %s" % (shot(args.out, "E82_after_clear"), screen_labels(18)))
    result("الدفعات بترجع من السحابة بعد مسح البيانات", batch_name in xml)

    # ---------- 9) حذف دفعة ----------
    log("--- بند ١٤: حذف دفعة ---")
    delete_ok = False
    _tok_a, _uid_a = fs_signin(email_a, pwd)
    _del_cohort, _dq = fs_cohort_for_user(_tok_a, _uid_a)
    log("REST قبل الحذف: cohort_id=%s (collectionGroup %s)" % (_del_cohort or "؟", _dq))
    xml = dump_xml()
    card = find(xml, batch_name)
    if card:
        if tap_scroll(("حذف الدفعة",)):
            time.sleep(2)
            log("دست «حذف الدفعة» على الكارت: %s | %s" % (shot(args.out, "E83_delete_confirm"), screen_labels(16)))
            tap_first(("احذف", "تأكيد", "نعم", "موافق", "حذف نهائي", "حذف"))
            time.sleep(7)
            xml = dump_xml()
            log("بعد الحذف: %s | %s" % (shot(args.out, "E84_after_delete"), screen_labels(18)))
            delete_ok = batch_name not in xml
            _dst, _dn = fs_member_count(_tok_a, _uid_a)
            _bst, _bn = fs_member_count(_tok_a, uid_b) if uid_b else (_dst, _dn)
            log("MEMBERSHIP_DELETE: كويري عضوية المشرف → %s عدد=%d | كويري عضوية الطالب → %s عدد=%d" % (
                _dst, _dn, _bst, _bn))
            result("الدفعة اتمسحت من Firestore (كويري المشرف صفر)", _dst == 200 and _dn == 0)
        else:
            log("زرار «حذف الدفعة» مش على الكارت — مش هلف على شاشة الطلبات")
    else:
        log("كارت الدفعة مش ظاهر للمشرف وقت الحذف")
    result("حذف دفعة", delete_ok)

    log("آخر صورة: %s" % shot(args.out, "E99_last"))
    log("======= الملخص =======")
    for v in verdicts:
        log(v)
    return 0


def back():
    sh("adb shell input keyevent 4", timeout=30)
    time.sleep(1.2)


def swipe_up(times=1):
    for _ in range(times):
        sh("adb shell input swipe 540 1600 540 700 300", timeout=60)
        time.sleep(1.2)


if __name__ == "__main__":
    import traceback
    try:
        raise SystemExit(main())
    except SystemExit:
        raise
    except Exception:  # noqa: BLE001
        err = traceback.format_exc()
        print(err, flush=True)
        # لازم الخطأ يوصل للوج المرفوع، مش للـstdout بس
        try:
            with open(os.path.join(OUT_DIR, "walk_batches.log"), "a", encoding="utf-8") as f:
                f.write("\n=== استثناء وقف المشي ===\n" + err + "\n")
        except Exception:  # noqa: BLE001
            pass
        raise
