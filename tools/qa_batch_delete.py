#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
qa_batch_delete.py — «الدفعة الممسوحة تفضل ظاهرة» على إيموليتور واحد.

الفكرة: السيرفر شغال صح (اتأكد بالـAPI: بعد `DELETE /batch/<id>` القايمة بترجع
صفر لصاحب الدفعة وللأعضاء). اللي كان بايظ إن التطبيق بيفضل شايف النسخة المحلية.
السكربت ده بيقيس سلوك **التطبيق**:

  ١) B مسجل دخول وعلى شاشة «دفعاتي»، وفيه دفعة هو عضو فيها → لقطة.
  ٢) A يمسح الدفعة من الـAPI (مش من التطبيق).
  ٣) نستنى لحد ٧٥ ثانية (الـwatcher كل ٦٠) → لازم الدفعة تختفي من القايمة + لقطة.
  ٤) حالة تانية: B جوّه شاشة الدفعة، A يمسحها → الشاشة تقفل/تطلع رسالة،
     والدفعة تختفي من القايمة + لقطة.

بيطلع: qa-del/del_report.txt + لقطات + del.log
"""

import argparse
import json
import os
import sys
import time
import urllib.error
import urllib.request

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import qa_batches as Q  # noqa: E402
import qa_login  # noqa: E402

BASE = os.environ.get("QA_SERVER_BASE_URL", "https://2009.tail8bfb3b.ts.net").rstrip("/")
OUT = "qa-del"
REPORT = []


def note(msg):
    line = "%s  %s" % (time.strftime("%H:%M:%S"), msg)
    print(line, flush=True)
    REPORT.append(line)


def record(title, ok, evidence):
    verdict = "PASS" if ok is True else ("FAIL" if ok is False else "غير مُختبر")
    REPORT.append("| %s | %s | %s |" % (title, verdict, str(evidence)[:280]))
    note("%s → %s (%s)" % (title, verdict, str(evidence)[:180]))


def api(method, path, token, body=None, timeout=20):
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(
        BASE + path, data=data, method=method,
        headers={"Authorization": "Bearer " + token, "Content-Type": "application/json"},
    )
    try:
        r = urllib.request.urlopen(req, timeout=timeout)
        return r.status, json.loads(r.read() or b"{}")
    except urllib.error.HTTPError as e:
        try:
            return e.code, json.loads(e.read() or b"{}")
        except Exception:
            return e.code, {}
    except Exception as e:  # noqa: BLE001
        return 0, {"err": str(e)}


def shot(name):
    path = os.path.join(OUT, name + ".png")
    rc, data, _ = Q.sh("adb exec-out screencap -p", binary=True)
    if rc == 0 and isinstance(data, bytes) and data[:4] == b"\x89PNG":
        with open(path, "wb") as fh:
            fh.write(data)
        note("SHOT %s" % path)
        return path
    note("فشلت اللقطة %s" % name)
    return ""


def make_batch(acc, title):
    c, r = api("POST", "/batch", acc["A"]["token"], {
        "title": title, "educationalStage": "HIGH_SCHOOL", "gradeYear": "3",
        "visibility": "PRIVATE", "approvalRequired": True,
    })
    if c != 200:
        return "", "", "create %s %s" % (c, str(r)[:120])
    coh = r["cohort"]["id"]
    code = r.get("code") or r["cohort"].get("code") or ""
    c, r2 = api("POST", "/batch/join-by-code", acc["B"]["token"], {"code": code})
    if c != 200:
        return coh, code, "join %s %s" % (c, str(r2)[:120])
    c, r3 = api("POST", "/batch/%s/requests/%s" % (coh, acc["B"]["uid"]), acc["A"]["token"],
                {"action": "approve"})
    return coh, code, "approve %s %s" % (c, str(r3)[:80])


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--apk", default="/tmp/app.apk")
    ap.add_argument("--out", default="qa-del")
    ap.add_argument("--repo", default=".")
    args = ap.parse_args()

    global OUT
    OUT = args.out
    os.makedirs(OUT, exist_ok=True)
    Q.OUT = OUT
    Q.REPORT = REPORT

    rc, out, _ = Q.sh("adb devices")
    serials = [ln.split("\t")[0] for ln in (out or "").splitlines()[1:] if "\tdevice" in ln]
    note("الأجهزة: %s" % serials)
    if not serials:
        record("إيموليتور شغال", False, "مفيش جهاز")
        write_report()
        return 2
    Q.DEVICE[0] = serials[0]

    key = Q.load_api_key(args.repo)
    if not key:
        record("مفتاح Firebase", False, "google-services.json مش موجود")
        write_report()
        return 2
    stamp = time.strftime("%H%M%S")
    acc = {}
    for tag in ("A", "B"):
        mail = "qa.delui.%s.%s@example.com" % (tag.lower(), stamp)
        c, b = Q.sign_up(key, mail, "QaDelUi!%s" % stamp)
        note("حساب %s: %s" % (tag, c))
        if c != 200:
            record("إنشاء حساب %s" % tag, False, "code=%s" % c)
            write_report()
            return 2
        acc[tag] = {"token": b["idToken"], "uid": b["localId"], "email": mail}
        Q.seed_user_profile(key, b["idToken"], b["localId"], "Del %s" % tag,
                            "0100000002%s" % ("1" if tag == "A" else "2"),
                            "gen-lang-client-0819404609",
                            "ai-studio-android-rafeeqal-2a1cdf27-b344-4f10-b858-04c53610ba1d")

    # الدفعة قبل الدخول: القايمة بتتبني عند الدخول من السيرفر
    title1 = "QA-DelUI-" + stamp
    coh1, _code1, how1 = make_batch(acc, title1)
    note("دفعة ١: %s · %s" % (coh1, how1))
    if not coh1:
        record("تجهيز دفعة ١", False, how1)
        write_report()
        return 2

    Q.sh("adb install -r %s" % args.apk, timeout=300)
    for perm in ("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION"):
        Q.sh("adb shell pm grant %s android.permission.%s" % (Q.PKG, perm))
    Q.sh("adb shell settings put system accelerometer_rotation 0")

    logged = qa_login.login_verified(acc["B"]["email"], "QaDelUi!%s" % stamp, note=note)
    record("B داخل التطبيق (والشاشة الرئيسية ظهرت)", logged, "login_verified=%s" % logged)
    shot("01_logged_in")
    if not logged:
        write_report()
        return 3

    Q.open_batches()
    time.sleep(3)
    shot("02_list_with_batch")
    seen = title1 in (Q.screen_texts() or "")
    record("B شايف الدفعة في «دفعاتي» قبل الحذف", seen,
           "العنوان «%s» %s في الشاشة" % (title1, "موجود" if seen else "مش موجود"))
    if not seen:
        write_report()
        return 3

    # ---------- الحالة ١: B على القايمة ----------
    c, r = api("DELETE", "/batch/%s" % coh1, acc["A"]["token"], {"confirm": "delete"})
    note("A مسح الدفعة من الـAPI: %s %s" % (c, json.dumps(r)[:160]))
    record("السيرفر مسح الدفعة", c == 200, "deleted=%s" % json.dumps(r.get("deleted", {}))[:160])

    gone_at = None
    deadline = time.time() + 75
    while time.time() < deadline:
        if title1 not in (Q.screen_texts() or ""):
            gone_at = int(75 - (deadline - time.time()))
            break
        time.sleep(5)
    shot("03_list_after_delete")
    record("الحالة ١: الدفعة اختفت من القايمة وهي مفتوحة", gone_at is not None,
           ("اختفت بعد %d ثانية" % gone_at) if gone_at is not None else
           "لسه ظاهرة بعد ٧٥ ثانية — الشاشة: %s" % (Q.screen_texts() or "")[:160])

    # ---------- الحالة ٢: B جوّه الدفعة ----------
    title2 = "QA-DelUI2-" + stamp
    coh2, _c2, how2 = make_batch(acc, title2)
    note("دفعة ٢: %s · %s" % (coh2, how2))
    # إعادة تشغيل التطبيق عشان القايمة تتجدد من السيرفر
    Q.sh("adb shell am force-stop %s" % Q.PKG)
    time.sleep(2)
    Q.app_start()
    time.sleep(6)
    Q.open_batches()
    time.sleep(3)
    in_list = title2 in (Q.screen_texts() or "")
    record("دفعة ٢ ظهرت بعد إعادة التشغيل", in_list,
           "«%s» %s" % (title2, "موجود" if in_list else "مش موجود"))
    opened = False
    if in_list:
        opened = Q.tap_text(title2, wait=3, optional=True)
        time.sleep(2)
        Q.tap_text("شات", "الشات", "المحادثة", wait=3, optional=True)
    shot("04_inside_batch")
    record("B جوّه الدفعة", bool(opened), "فتح الدفعة=%s" % opened)

    c, r = api("DELETE", "/batch/%s" % coh2, acc["A"]["token"], {"confirm": "delete"})
    note("A مسح دفعة ٢: %s %s" % (c, json.dumps(r)[:120]))
    closed_at = None
    deadline = time.time() + 90
    while time.time() < deadline:
        txt = Q.screen_texts() or ""
        if title2 not in txt and ("دفعاتي" in txt or "دفعاتك" in txt or "الرئيسية" in txt
                                  or "مش موجودة" in txt or "مش متاحة" in txt):
            closed_at = int(90 - (deadline - time.time()))
            break
        time.sleep(5)
    shot("05_after_delete_inside")
    record("الحالة ٢: الشاشة قفلت/رجعت للقايمة بعد الحذف", closed_at is not None,
           ("بعد %d ثانية" % closed_at) if closed_at is not None else
           "لسه جوّه الدفعة بعد ٩٠ ثانية — الشاشة: %s" % (Q.screen_texts() or "")[:160])

    Q.open_batches()
    time.sleep(4)
    shot("06_list_after_case2")
    still = title2 in (Q.screen_texts() or "")
    record("الحالة ٢: الدفعة اتشالت من القايمة كمان", not still,
           "«%s» %s في القايمة" % (title2, "لسه موجود" if still else "مش موجود"))

    write_report()
    for tag in ("A", "B"):
        Q.delete_account(key, acc[tag]["token"])
    return 0


def write_report():
    path = os.path.join(OUT, "del_report.txt")
    with open(path, "w") as fh:
        fh.write("| البند | النتيجة | الدليل |\n|---|---|---|\n")
        for line in REPORT:
            if line.startswith("| "):
                fh.write(line + "\n")
        fh.write("\n" + "\n".join(l for l in REPORT if not l.startswith("| ")))
    note("التقرير: %s" % path)


if __name__ == "__main__":
    sys.exit(main())
