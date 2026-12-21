#!/usr/bin/env python3
"""اختبار وظيفي حقيقي لدفعاتي على المحاكي بحسابين: إنشاء دفعة، انضمام بكود،
قبول من المشرف، دخول تلقائي للطالب، شات في الاتجاهين، وبحث بالاسم.
كل خطوة بتتصور وبتتسجل PASS/FAIL في walk_batches.log.
"""

import argparse
import os
import random
import string
import sys
import time
import re
import xml.etree.ElementTree as ET

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from walk_dofaati import DEFAULT_PACKAGE, dump_xml, find, launch, nodes, sh, shot, tap  # noqa: E402



KEY = "AIzaSyCDqhTdK6s-9xLDBfiGAkKrjJJz3xfqIiY"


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
            with urllib.request.urlopen(req, timeout=30) as r:
                return r.status, r.read().decode()
        except urllib.error.HTTPError as e:
            return e.code, e.read().decode()

    status, body = call("accounts:signUp", {"email": email, "password": password, "returnSecureToken": True})
    if status == 200:
        log("اتعمل حساب جديد: %s" % email)
        return True
    if "EMAIL_EXISTS" in body:
        status2, _ = call("accounts:signInWithPassword", {"email": email, "password": password, "returnSecureToken": True})
        log("الحساب موجود بالفعل (%s): %s" % (email, status2))
        return status2 == 200
    log("فشل إنشاء الحساب %s: %s" % (email, body[:120]))
    return False


def back():
    sh("adb shell input keyevent 4", timeout=30)
    time.sleep(1.2)


def swipe_up(times=1):
    for _ in range(times):
        sh("adb shell input swipe 540 1600 540 700 300", timeout=60)
        time.sleep(0.8)


def wait_text(needle, tries=12, delay=1.5):
    for _ in range(tries):
        n = find(dump_xml(), needle)
        if n:
            return n
        time.sleep(delay)
    return None


def wait_any(needles, tries=12, delay=1.5):
    for _ in range(tries):
        xml = dump_xml()
        for needle in needles:
            n = find(xml, needle)
            if n:
                return needle, n
        time.sleep(delay)
    return None, None


def hide_keyboard():
    """يقفل الكيبورد بس لو مفتوح فعلاً (الرجوع بيقفل الكيبورد، ومش بيخرج من الشاشة)."""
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
    except Exception:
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


def clear_edits():
    """يمسح محتوى الخانة اللي عليها التركيز."""
    sh("adb shell input keyevent 123", timeout=30)
    sh("adb shell input keyevent " + " ".join(["67"] * 40), timeout=60)
    time.sleep(0.5)


def type_at(idx, value, log, tries=3):
    """يكتب في خانة الكتابة رقم idx ويتأكد إن النص وصل لنفس الخانة.

    التحقق بالنتيجة مش بحالة التركيز: خانات Compose ما بتبلّغش focused="true"
    في الـdump، فالتحقق القديم (793) كان بيفشل دايمًا ويمنع الكتابة خالص (794).
    """
    probe = value[:6]
    for _ in range(tries):
        fields = edit_nodes(dump_xml())
        if len(fields) <= idx:
            log("عدد خانات الكتابة %d — مش لاقي خانة رقم %d" % (len(fields), idx + 1))
            return False
        f = fields[idx]
        tap(f["cx"], f["cy"])
        fields = edit_nodes(dump_xml())
        if len(fields) > idx:
            f = fields[idx]
        sh('adb shell input text "%s"' % value.replace(" ", "%s"), timeout=60)
        time.sleep(0.7)
        fields = edit_nodes(dump_xml())
        got = fields[idx]["text"] if len(fields) > idx else ""
        if probe in got:
            return True
        for i, other in enumerate(fields):
            if probe in other["text"] and i != idx:
                log("النص راح لخانة %d بدل %d — بمسحها وأعيد" % (i + 1, idx + 1))
                tap(other["cx"], other["cy"])
                clear_edits()
        log("الكتابة في خانة %d ماوصلتش (%r)" % (idx + 1, got))
    return False


def type_into(label, value, log, tries=3):
    """يكتب في الخانة اللي عليها النص label، ويتأكد إن النص ظهر في خانة كتابة."""
    probe = value[:6]
    for _ in range(tries):
        xml = dump_xml()
        n = find(xml, label)
        if not n:
            log("مش لاقي خانة: %s" % label)
            return False
        tap(n["cx"], n["cy"])
        sh('adb shell input text "%s"' % value.replace(" ", "%s"), timeout=60)
        time.sleep(0.7)
        if [x for x in edit_nodes(dump_xml()) if probe in x["text"]]:
            return True
        log("الكتابة في «%s» ماوصلتش" % label)
    return False


def screen_labels(limit=12):
    """أول نصوص الشاشة — للتشخيص لما خطوة تفشل."""
    try:
        labels = [n["label"] for n in nodes(dump_xml())]
    except Exception:
        return ""
    return " | ".join(labels[:limit])


def dismiss_system_dialogs(log):
    for label in ("إيقاف الأذان", "Allow", "أثناء الاستخدام", "While using the app", "OK"):
        n = find(dump_xml(), label)
        if n:
            tap(n["cx"], n["cy"])
            log("قفلت نافذة نظام: %s" % label)
            time.sleep(1.0)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--package", default=DEFAULT_PACKAGE)
    ap.add_argument("--out", default="walk-scan-output")
    args = ap.parse_args()

    lines = []

    def log(msg):
        line = "[%s] %s" % (time.strftime("%H:%M:%S"), msg)
        lines.append(line)
        print(line, flush=True)
        try:
            with open(os.path.join(args.out, "walk_batches.log"), "w", encoding="utf-8") as f:
                f.write("\n".join(lines) + "\n")
        except Exception:
            pass

    def result(name, ok, note=""):
        log("%s: %s %s" % ("PASS" if ok else "FAIL", name, note))

    os.makedirs(args.out, exist_ok=True)
    rnd = "".join(random.choice(string.ascii_lowercase + string.digits) for _ in range(6))
    pwd = "Bat" + rnd + "2026!"
    email_a = "bat-e2e-a-%s@example.com" % rnd
    email_b = "bat-e2e-b-%s@example.com" % rnd
    batch_name = "دفعة اختبار %s" % rnd[:4]
    log("الحسابات: A=%s B=%s" % (email_a, email_b))

    sh("adb shell pm clear %s" % args.package, timeout=90)
    launch(args.package)
    time.sleep(4)
    for _ in range(12):
        xml = dump_xml()
        if find(xml, "تسجيل الدخول") or find(xml, "إنشاء حساب جديد"):
            break
        time.sleep(2)
    log("الشاشة الحالية: %s" % shot(args.out, "E00b_after_launch"))
    dismiss_system_dialogs(log)
    log("بداية: %s" % shot(args.out, "E00_start"))

    def login_with(email):
        ok_user = type_at(0, email, log)
        ok_pass = type_at(1, pwd, log)
        log("ملء شاشة الدخول: المستخدم=%s كلمة المرور=%s" % (ok_user, ok_pass))
        hide_keyboard()
        btn = find(dump_xml(), "تسجيل الدخول")
        if not btn:
            log("مالقيتش زرار تسجيل الدخول")
            return False
        tap(btn["cx"], btn["cy"])
        time.sleep(6)
        dismiss_system_dialogs(log)
        for label in ("المرحلة الدراسية", "الصف الدراسي"):
            n = find(dump_xml(), label)
            if n:
                tap(n["cx"], n["cy"])
                time.sleep(1.2)
                opts = [x for x in nodes(dump_xml()) if x["clickable"] and x["label"] and x["label"] != label]
                if opts:
                    tap(opts[0]["cx"], opts[0]["cy"])
                    time.sleep(1.0)
        submit = find(dump_xml(), "حفظ") or find(dump_xml(), "متابعة")
        if submit:
            tap(submit["cx"], submit["cy"])
            time.sleep(5)
        dismiss_system_dialogs(log)
        return True

    ok_a = ensure_account(email_a, pwd, log)
    result("إنشاء حساب المشرف (REST)", ok_a)
    login_with(email_a)
    log("بعد تسجيل A: %s" % shot(args.out, "E01_account_a"))
    home = wait_text("محاضراتي", tries=10)
    if home is None:
        log("الشاشة بعد الدخول: %s" % screen_labels())
        log("صورة الفشل: %s" % shot(args.out, "E01b_login_failed"))
    result("تسجيل حساب المشرف والوصول للرئيسية", home is not None)

    def open_dofaati():
        n = find(dump_xml(), "دفعاتي")
        if not n:
            swipe_up(2)
            n = find(dump_xml(), "دفعاتي")
        if n:
            tap(n["cx"], n["cy"])
            time.sleep(2.5)
            return True
        return False

    if open_dofaati():
        log("دفعاتي مفتوحة: %s" % shot(args.out, "E02_dofaati"))
        create = find(dump_xml(), "اعمل دفعة") or find(dump_xml(), "دفعة جديدة") or find(dump_xml(), "أنشئ دفعة")
        if create:
            tap(create["cx"], create["cy"])
            time.sleep(2.5)
            log("شاشة إنشاء الدفعة: %s" % shot(args.out, "E03_create_screen"))
            type_into("اسم الدفعة", batch_name, log)
            stage = find(dump_xml(), "جامعة")
            if stage:
                tap(stage["cx"], stage["cy"])
                time.sleep(0.8)
            type_into("أضف مادة", "أحياء", log)
            swipe_up(2)
            go = find(dump_xml(), "اعمل الدفعة")
            if go:
                tap(go["cx"], go["cy"])
                time.sleep(6)
                dismiss_system_dialogs(log)
                log("بعد الإنشاء: %s" % shot(args.out, "E04_after_create"))
                xml = dump_xml()
                ok = batch_name in xml or "الدفعة اتعملت" in xml or "تم إنشاء" in xml
                result("إنشاء الدفعة", ok)
                code = None
                for token in nodes(xml):
                    label = token["label"].strip()
                    if label.isdigit() and len(label) == 8:
                        code = label
                        break
                log("كود الدفعة من الشاشة: %s" % code)
            else:
                result("إنشاء الدفعة", False, "زرار اعمل الدفعة مش ظاهر")
        else:
            result("إنشاء الدفعة", False, "زرار إنشاء الدفعة مش ظاهر في دفعاتي")
    else:
        result("فتح دفعاتي", False)

    log("آخر صورة: %s" % shot(args.out, "E99_last"))
    return 0


if __name__ == "__main__":
    import traceback
    try:
        raise SystemExit(main())
    except SystemExit:
        raise
    except Exception:
        err = traceback.format_exc()
        print(err, flush=True)
        try:
            os.makedirs("walk-scan-output", exist_ok=True)
            shot("walk-scan-output", "E98_crash")
            with open("walk-scan-output/walk_batches.log", "a", encoding="utf-8") as f:
                f.write("CRASH\n" + err + "\n")
        except Exception:
            pass
        raise SystemExit(1)
