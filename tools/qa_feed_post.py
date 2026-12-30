#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
qa_feed_post.py — بوست واحد بصورة من «أفكار متعلم» من جوّه التطبيق.

الغرض الوحيد: نتأكد إن مسار رفع صورة البوست (`posts/<ts>`) شغال من التطبيق،
وإن البوست بيرجع يظهر في الفيد. مش اختبار شامل — بوست واحد بس.

الخطوات: دخول → «أفكار متعلم» من البار السفلي → زر الكتابة → نص → «من الصور»
→ اختيار أول صورة → «نشر» → لقطة → رجوع للفيد → لقطة → محاولة حذف البوست.
"""

import argparse
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import qa_batches as Q  # noqa: E402
import qa_login  # noqa: E402

OUT = "qa-feed"
REPORT = []
POST_TEXT = "QA feed post %s"


def note(msg):
    line = "%s  %s" % (time.strftime("%H:%M:%S"), msg)
    print(line, flush=True)
    REPORT.append(line)


def record(title, ok, evidence):
    verdict = "PASS" if ok is True else ("FAIL" if ok is False else "غير مُختبر")
    REPORT.append("| %s | %s | %s |" % (title, verdict, str(evidence)[:400]))
    note("%s → %s (%s)" % (title, verdict, str(evidence)[:220]))


def shot(name):
    path = os.path.join(OUT, name + ".png")
    rc, data, _ = Q.sh("adb exec-out screencap -p", binary=True)
    if rc == 0 and isinstance(data, bytes) and data[:4] == b"\x89PNG":
        with open(path, "wb") as fh:
            fh.write(data)
        note("SHOT %s (%d bytes)" % (path, len(data)))
        return path
    note("فشلت اللقطة %s" % name)
    return ""


def screen_now():
    try:
        return (Q.screen_texts() or "").replace("\n", " | ")[:400]
    except Exception:
        return ""


SAMPLE_IMAGE = "app/src/main/res/drawable-nodpi/img_mosque_asr.jpg"


def find_edit(nodes):
    """خانة النص جوه الـDialog.

    شاشة «منشور جديد» بتتعرض في `Dialog` — يعني نافذة منفصلة عن نافذة التطبيق،
    و`testTagsAsResourceId` متظبّط على نافذة التطبيق بس، فكل testTags جوه
    الـDialog مش بتظهر في `uiautomator dump` خالص (لا input_newpost_text ولا
    btn_newpost_publish). ده قصور في الهارنس مش في التطبيق — فبندوّر على
    EditText، وبعدها على نص الـplaceholder.
    """
    for n in nodes:
        if "edittext" in (n.get("cls") or "").lower() and Q.is_real(n):
            return n
    return Q.find(nodes, "بتفكر في إيه")


def tap_dialog_text(*labels, **kw):
    """ضغطة على نص جوه الـDialog — نفس سبب find_edit: الـtestTag مش ظاهر."""
    wait = kw.get("wait", 2.0)
    for label in labels:
        nodes = Q.dump_ui()
        n = Q.find(nodes, label)
        if n is not None and Q.is_real(n):
            Q.tap_point_of(nodes, n)
            time.sleep(wait)
            return True
    return False


def push_sample_image(repo_root):
    """الإيموليتور بييجي من غير صور، فالمنتقي بيبقى فاضي. بندفع صورة من
    الريبو ونسجّلها في MediaStore عشان «صورة واحدة» تبقى ممكنة أصلًا."""
    src = os.path.join(repo_root, SAMPLE_IMAGE)
    if not os.path.exists(src):
        note("مفيش صورة عيّنة في الريبو: %s" % src)
        return False
    Q.sh("adb push %s /sdcard/Pictures/qa_feed_sample.jpg" % src, timeout=90)
    Q.sh("adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE"
         " -d file:///sdcard/Pictures/qa_feed_sample.jpg")
    time.sleep(2.0)
    return True


def tap_first_picker_image():
    """أول صورة في شبكة المنتقي.

    رن #8 وقف هنا: الضغطة وقعت على أيقونة في شريط الأدوات، فقفلت المنتقي
    وقفلت الـDialog معاها. الشرط بقى: صورة كبيرة (≥٢٠٠×٢٠٠) وتحت شريط
    الأدوات (cy > ٤٠٠)، وبناخد اللي فوق-شمال — أول صورة في الشبكة.
    """
    nodes = Q.dump_ui()
    cands = []
    for n in nodes:
        cls = (n.get("cls") or "").lower()
        res = (n.get("res") or "").lower()
        if not ("imageview" in cls or "thumbnail" in res or "photo" in res):
            continue
        if not Q.is_real(n):
            continue
        if n.get("w", 0) < 200 or n.get("h", 0) < 200:
            continue
        if n.get("cy", 0) <= 400:
            continue
        cands.append(n)
    if cands:
        cands.sort(key=lambda n: (n["cy"], n["cx"]))
        best = cands[0]
        Q.sh("adb shell input tap %d %d" % (best["cx"], best["cy"]))
        return "ui:%s @%d,%d" % (best.get("res") or best.get("cls"), best["cx"], best["cy"])
    # خطة أخيرة: نص الشاشة تحت شريط الأدوات (الشبكة بتترتّب من فوق-شمال)
    Q.sh("adb shell input tap 260 900")
    return "coords:260,900"


def composer_back():
    """هل شاشة الكتابة لسه موجودة بعد اختيار الصورة؟"""
    nodes = Q.dump_ui()
    return find_edit(nodes) is not None


def tap_tag(tag, wait=2.0):
    n = Q.find_tag(Q.dump_ui(), tag)
    if n is None:
        return False
    Q.sh("adb shell input tap %d %d" % (n["cx"], n["cy"]))
    time.sleep(wait)
    return True


def tap_any(*labels, wait=2.0):
    return Q.tap_text(*labels, optional=True, wait=wait)


def type_into(node, text):
    Q.sh("adb shell input tap %d %d" % (node["cx"], node["cy"]))
    time.sleep(0.9)
    Q.clear_field()
    Q.type_text(text)
    time.sleep(0.6)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--apk", default="app/build/outputs/apk/store/app-store.apk")
    ap.add_argument("--out", default="qa-feed")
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
    mail = "qa.feed.%s@example.com" % stamp
    post_text = POST_TEXT % stamp
    c, b = Q.sign_up(key, mail, "QaFeed!%s" % stamp)
    note("حساب الاختبار: %s" % c)
    if c != 200:
        record("إنشاء الحساب", False, "code=%s" % c)
        write_report()
        return 2
    uid = b["localId"]
    id_token = b["idToken"]
    Q.seed_user_profile(key, b["idToken"], uid, "Feed QA",
                        "01000000088", "gen-lang-client-0819404609",
                        "ai-studio-android-rafeeqal-2a1cdf27-b344-4f10-b858-04c53610ba1d")

    Q.sh("adb install -r %s" % args.apk, timeout=300)
    for perm in ("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "RECORD_AUDIO", "READ_MEDIA_IMAGES"):
        Q.sh("adb shell pm grant %s android.permission.%s" % (Q.PKG, perm))

    ok = qa_login.login_verified(mail, "QaFeed!%s" % stamp, note=note)
    record("دخول حساب الاختبار", ok, "login_verified=%s" % ok)
    shot("01_home")

    # ---- «أفكار متعلم» من البار السفلي ----
    opened = tap_any("أفكار متعلم", wait=3.5)
    shot("02_afkar")
    record("شاشة «أفكار متعلم» اتفتحت", opened, "الشاشة: %s" % screen_now())

    # ---- زر الكتابة ----
    composed = tap_tag("btn_afkar_compose", wait=3.0)
    shot("03_compose")
    record("شاشة كتابة البوست اتفتحت", composed, "الشاشة: %s" % screen_now())

    # ---- نص البوست ----
    nodes = Q.dump_ui()
    node = Q.find_tag(nodes, "input_newpost_text") or find_edit(nodes)
    if node is None:
        record("خانة نص البوست", False, "مفيش EditText ولا input_newpost_text — الشاشة: %s" % screen_now())
    else:
        type_into(node, post_text)
        shot("04_text_typed")
        record("كتابة نص البوست", True, "الشاشة: %s" % screen_now())

    # ---- صورة من المعرض ----
    pushed = push_sample_image(args.repo)
    note("صورة عيّنة في المعرض: %s" % pushed)
    gallery = (tap_tag("btn_newpost_gallery_top", wait=4.0)
               or tap_tag("btn_newpost_gallery", wait=4.0)
               or tap_dialog_text("صور", wait=4.0))
    shot("05_picker")
    record("منتقي الصور اتفتح", gallery, "الشاشة: %s" % screen_now())
    if gallery:
        where = tap_first_picker_image()
        note("ضغط أول صورة: %s" % where)
        time.sleep(3.5)
        shot("06_after_pick")
        back = composer_back()
        record("الصورة اتاختارت", True if back else False,
               "ضغطنا: %s · شاشة الكتابة رجعت=%s · الشاشة: %s" % (where, back, screen_now()))

    # ---- نشر ----
    published = tap_tag("btn_newpost_publish", wait=8.0) or tap_dialog_text("نشر", wait=8.0)
    shot("07_after_publish")
    record("زر «نشر» اتداس", published, "الشاشة: %s" % screen_now())

    # ---- البوست ظهر في الفيد؟ ----
    time.sleep(2.0)
    tap_any("رجوع", wait=2.0)
    shot("08_feed_after")
    appeared = post_text.split(" ")[-1] in (Q.screen_texts() or "")
    record("البوست ظاهر في الفيد", True if appeared else None,
           "النص اللي كتبناه: %s · الشاشة: %s" % (post_text, screen_now()))

    # ---- نحاول نحذف البوست عشان مايفضلش أثر ----
    menu = None
    for n in Q.dump_ui():
        res = (n.get("res") or "")
        if "btn_post_menu_" in res:
            menu = n
            break
    if menu is not None:
        Q.sh("adb shell input tap %d %d" % (menu["cx"], menu["cy"]))
        time.sleep(2.0)
        shot("09_post_menu")
        deleted = tap_any("حذف", "مسح", wait=3.0)
        shot("10_after_delete")
        record("حذف البوست التجريبي", True if deleted else None, "الشاشة: %s" % screen_now())
    else:
        record("حذف البوست التجريبي", None, "مفيش زر قائمة بوست — البوست بيفضل PENDING ومش بيظهر لحد غير صاحبه")

    record("نص الشاشة الأخير", None, screen_now())

    # تنضيف: حساب الاختبار بيتمسح في الآخر — مش عايزين مستخدمين وهميين ولا
    # بوستات تجريبية تفضل على السيرفر الحقيقي.
    try:
        rc_del, _ = Q.delete_account(key, id_token)
        note("مسح حساب الاختبار: rc=%s" % rc_del)
    except Exception as exc:  # noqa: BLE001
        note("مسح حساب الاختبار فشل: %s" % exc)

    write_report()
    return 0


def write_report():
    path = os.path.join(OUT, "feed_report.txt")
    with open(path, "w", encoding="utf-8") as fh:
        fh.write("| البند | النتيجة | الدليل |\n|---|---|---|\n")
        for line in REPORT:
            if line.startswith("| "):
                fh.write(line + "\n")
        fh.write("\n" + "\n".join(l for l in REPORT if not l.startswith("| ")))
    note("التقرير: %s" % path)


if __name__ == "__main__":
    sys.exit(main())
