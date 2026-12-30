#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
qa_screens.py — يفتح كل وجهة في التطبيق على المحاكي، يصوّرها، ويسجّل حالتها.

بيروح لكل route عن طريق `am start --es NAVIGATE_TO <route>`
(MainActivity بتقرا الـextra ده وبتوجّه الشاشة)، وبعدها بيصوّر ويقرا شجرة
الـUI وبيدوّر على FATAL في اللوج.

بيطلع:
    screens/<route>.png        صورة لكل شاشة
    screens/screens_report.txt جدول: الشاشة / الحالة / ملاحظة
"""

import argparse
import os
import re
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import qa_batches as Q  # noqa: E402
import qa_login  # noqa: E402

ROUTES = [
    "home", "library", "shantaty", "lectures_section", "book_trainer", "games",
    "educational_games_hub", "plans", "tools", "account", "telegram_link", "irab",
    "calculator", "tasks", "home_challenges", "quests", "schedule",
    "study_schedule_ai", "pomodoro", "chemistry", "english_learning",
    "computer_learning", "courses", "flashcards", "notes", "whiteboard",
    "pdf_studio", "grade_selection", "prayer", "qibla", "afkar_mutallim",
    "dofaati", "study_tools", "study_timer", "study_inheritance", "study_irab",
    "study_dictionary", "study_scanner", "study_files", "study_translator",
    "study_gpa", "zakat", "god_names", "azkar", "quran", "quran_audio", "ai",
    "fahim_whiteboard", "copy", "dictionary", "numbers", "documents",
    "brain_games", "chess", "habits", "memory_book", "idea_vault",
    "image_ocr_summary", "addons", "notification_reliability_check",
    "app_diagnostics", "settings", "app_theme", "app_look", "app_sound",
    "app_widgets", "onboarding", "exam_simulator", "login", "register",
    "feedback", "subscription", "privacy",
]


def open_route(route, wait=2.6):
    Q.sh("adb shell am start -n %s/com.example.MainActivity --es NAVIGATE_TO %s"
         % (Q.PKG, route))
    time.sleep(wait)


def texts():
    return [n["text"] for n in Q.dump_ui() if n["text"]]


def _tap_node(nodes, n, wait=1.5):
    pt = Q.tap_point_of(nodes, n)
    if not pt:
        return False
    Q.sh("adb shell input tap %d %d" % (pt[0], pt[1]))
    time.sleep(wait)
    return True


def walk_rooms(rows):
    """القاعة: الهَب + الأربع خطوات + جوّه القاعة.

    المسار `challenge_rooms` بيفتح الهَب بس. المعالج والقاعة حالة داخلية في
    ChallengeRoomsHost مش routes، فبندخل بالدوس زي المستخدم — عشان الصورة
    تكون للشاشة الحقيقية مش لشاشة مقطوعة.
    """
    def snap(name):
        if STALL[0] is not None:
            Q.note("مش بصوّر %s — الهارنس واقف" % name)
            return False
        clean = clear_blockers()
        path = Q.shot("screen_" + name + ("" if clean else "_BAD"))
        post_ok, post_why = postprocess(path)
        same_text, same_img, streak = note_sig(name, path)
        shot_ok, shot_why = shot_status(path, same_text, same_img, streak)
        if not post_ok:
            shot_ok, shot_why = False, post_why
            if not post_ok:
                shot_ok, shot_why = False, post_why
        t = texts()
        note_txt = " | ".join(t[:5])[:140]
        if not clean:
            rows.append((name, "BAD", "شيت فوق الشاشة · " + note_txt))
        elif STALL[0] is not None:
            rows.append((name, "STALL", "الهارنس وقف · " + note_txt))
        elif not shot_ok:
            rows.append((name, "DUPLICATE", shot_why + " · " + note_txt))
        else:
            rows.append((name, "OK", note_txt))
        Q.note("شاشة %s → %s" % (name, rows[-1][1]))
        return STALL[0] is None

    open_route("challenge_rooms", wait=4.0)
    snap("rooms_hub")

    if not Q.tap_text("اعمل قعدة", wait=3.0):
        rows.append(("rooms_wizard", "NOT_OPEN", "مالقيتش زر «اعمل قعدة»"))
        return
    snap("rooms_wizard_1_name")

    nodes = Q.dump_ui()
    node = Q.find_tag(nodes, "input_room_name")
    if node is not None:
        _tap_node(nodes, node, 1.0)
        Q.type_text("QA Screens Room")
        time.sleep(1.0)
        snap("rooms_wizard_1_typed")
    Q.tap_text("التالي", wait=2.5)
    snap("rooms_wizard_2_seats")

    seat = Q.find_tag(Q.dump_ui(), "seat_2")
    if seat is not None:
        _tap_node(Q.dump_ui(), seat, 1.5)
    snap("rooms_wizard_2_selected")
    Q.tap_text("التالي", wait=2.5)
    snap("rooms_wizard_3_character")

    Q.tap_text("احفظ شخصيتي", wait=10.0)
    snap("rooms_wizard_4_code")
    Q.tap_text("ادخل القعدة", wait=8.0)
    time.sleep(6.0)
    snap("rooms_inside")

    # لوحة الشات: الشريط الرفيع بيفتح اللوحة
    Q.tap_text("الشات", wait=2.5, optional=True)
    snap("rooms_inside_chat")
    # رفع الإيد + التفاعلات — عشان تبان في الصورة مش في الكود
    Q.tap_text("ارفع إيدك", wait=2.0, optional=True)
    Q.tap_text("✋", "👏", "❤️", wait=1.5, optional=True)
    snap("rooms_inside_hand")


# ---- الشيتات اللي بتغطي الشاشة قبل التصوير ----
# رن ٥: شيت «نظام إنذار ذكي». رن ٦: قفلناه فطلع شيت «تحديد الموقع» — whack-a-mole.
# الحل مش «دوس على أي Dialog»: قايمة نصوص معروفة، وأي واحدة فيها = الشاشة مش
# نضيفة، والصورة تتحفظ _BAD ومتتحسبش ناجحة. وأي صورة BAD = الرن فاشل.
# ملاحظة مهمة: «استكمال بيانات الحساب» **مش** في القايمة. بصّيت على الصورة
# (01_profile_completion في رن ٦): دي شاشة كاملة حقيقية بفورم الاسم والموبايل
# والمرحلة، مش شيت فوق شاشة تانية، وبتظهر مرة واحدة بعد إنشاء الحساب. حطها
# هنا كانت هتخلّي كل رن يفشل على صورة سليمة.
BLOCKERS = ("تحديد الموقع", "تثبيت الموقع تلقائيًا", "نظام إنذار ذكي",
            "منح الأذونات الآن", "تخطي الآن والمتابعة")
DISMISS_TEXTS = ("تخطي الآن والمتابعة", "تخطي الآن", "تأكيد والمتابعة",
                 "إغلاق", "متابعة", "لاحقًا", "لاحقا", "تخطي", "ليس الآن",
                 "مش دلوقتي", "تم", "حسنًا", "موافق", "✕", "×")


# ---- حارِس التكرار + كاشف التوقف ----
# رن ٨: ٧٣ من ٨٤ لقطة نفس شاشة «استكمال بيانات الحساب» — حارِس الحجم مش كفاية
# (الساعة في شريط الحالة بتغيّر بايتات كل دقيقة).
# رن ١٢: حارِس النص لوحده بقى بيفشل صور سليمة — `rooms_wizard_1_name` و
# `_typed` نفس النص بالحرف والصورتين مختلفتين (الكيبورد ظاهر).
# الصح: نص + بصمة صورة **بعد قص شريط الحالة**. الاتنين نفسهم = تكرار.
# نص واحد وصورة مختلفة = شاشة اتغيّرت فعلًا (كيبورد، اختيار، إلخ) = سليمة.
LAST_SIG = [None]
LAST_IMG = [None]
SIG_STREAK = [0]
STALL = [None]          # (route, أول ٣ نصوص) لو الهارنس وقف
SIGS_SEEN = set()
EARLY = [False]


def screen_sig(nodes=None):
    """بصمة الشاشة من نصها — مش من الصورة."""
    nodes = nodes if nodes is not None else Q.dump_ui()
    parts = []
    for n in nodes:
        t = (n.get("text") or "").strip()
        if len(t) > 1 and t not in parts:
            parts.append(t)
    return "|".join(parts[:40])


def image_sig(path):
    """بصمة الصورة بعد قص شريط الحالة العلوي (الساعة بتغيّر البكسلات).

    بترجع None لو ImageMagick مش موجود — وساعتها بنعتمد على النص بس.
    """
    if not path or not os.path.exists(path):
        return None
    rc, sz, _ = Q.sh("identify -format '%%w %%h' %s 2>/dev/null" % path)
    try:
        w, h = [int(x) for x in (sz or "").split()]
    except ValueError:
        return None
    cut = int(h * 0.06)          # ~٦٪ = شريط الحالة
    rc2, out, _ = Q.sh("convert %s -crop %dx%d+0+%d +repage -format '%%#' info: 2>/dev/null"
                       % (path, w, h - cut, cut))
    return (out or "").strip() or None


def note_sig(route, path=None):
    """يحدّث التتبّع ويرجّع (نفس_النص, نفس_الصورة, streak)."""
    prev = LAST_SIG[0]
    sig = screen_sig()
    img = image_sig(path)
    same_text = sig == prev
    same_img = img is not None and img == LAST_IMG[0]
    LAST_SIG[0] = sig
    LAST_IMG[0] = img
    SIGS_SEEN.add(sig)
    SIG_STREAK[0] = SIG_STREAK[0] + 1 if (same_text and same_img) else 1
    if SIG_STREAK[0] >= 3 and STALL[0] is None:
        STALL[0] = (route, " / ".join(x for x in sig.split("|")[:3])[:120])
        Q.note("توقّف: نفس النص ونفس الصورة %d مرات ورا بعض عند %s — الهارنس واقف"
               % (SIG_STREAK[0], route))
        _rc, fg, _ = Q.sh("adb shell dumpsys activity activities | grep -m2 mResumedActivity")
        Q.note("التطبيق في المقدمة؟ %s" % (fg or "").strip()[:160])
        _rc, crash, _ = Q.sh("adb logcat -d -s AndroidRuntime:E | tail -40", timeout=60)
        Q.note("كراش (AndroidRuntime): %s" % ((crash or "").strip()[-800:] or "مفيش"))
    return same_text, same_img, SIG_STREAK[0]


def shot_status(path, same_text, same_img, streak):
    """(ok, reason) — نسخة من اللي قبلها بس لو النص والصورة الاتنين نفسهم."""
    if not path:
        return False, "اللقطة نفسها فشلت"
    if "_DUPLICATE" in os.path.basename(path):
        return False, "نفس الصورة بالبايت (هاش مطابق)"
    if same_text and same_img:
        return False, "نفس نص الشاشة ونفس الصورة"
    if same_text and not same_img:
        return True, ""      # النص نفسه بس الشكل اتغيّر (كيبورد/اختيار)
    return True, ""


SEEN_MD5 = {}


def postprocess(path):
    """قص شريط الحالة + منع الإيميل التجريبي + شيل المكرّر بايت ببايت."""
    if not path or not os.path.exists(path):
        return False, "مفيش صورة"
    rc, sz, _ = Q.sh("identify -format '%%w %%h' %s 2>/dev/null" % path)
    try:
        w, h = [int(x) for x in (sz or "").split()]
        cut = int(h * 0.06)
        Q.sh("convert %s -crop %dx%d+0+%d +repage %s 2>/dev/null"
             % (path, w, h - cut, cut, path))
    except ValueError:
        pass
    if "example.com" in (Q.screen_texts() or ""):
        try:
            os.remove(path)
        except OSError:
            pass
        return False, "فيها إيميل تجريبي — اتشالت"
    rc, md5, _ = Q.sh("md5sum %s 2>/dev/null | cut -d' ' -f1" % path)
    md5 = (md5 or "").strip()
    if md5 and md5 in SEEN_MD5:
        try:
            os.remove(path)
        except OSError:
            pass
        return False, "نسخة بايت ببايت من %s" % SEEN_MD5[md5]
    if md5:
        SEEN_MD5[md5] = os.path.basename(path)
    return True, ""


def blockers_in(nodes):
    hits = []
    for t in BLOCKERS:
        if Q.find(nodes, t) is None:
            continue
        # «تحديد الموقع» لوحدها مش دليل: شاشة المواقيت نفسها فيها زرار بالاسم
        # ده. الشيت بيتميّز بجسمه «لتشغيل مواقيت الصلاة والأذان التلقائي».
        if t == "تحديد الموقع" and Q.find(nodes, "لتشغيل مواقيت الصلاة") is None:
            continue
        hits.append(t)
    return hits


def screen_clean():
    return not blockers_in(Q.dump_ui())


def clear_blockers(rounds=4):
    """يقفل أي شيت محجوب. True = نص الشاشة نضيف."""
    for i in range(rounds):
        nodes = Q.dump_ui()
        hits = blockers_in(nodes)
        if not hits:
            return True
        Q.note("محجوب بـ %s — محاولة %d" % (" / ".join(hits), i + 1))
        # ١) زرار نصي (تخطي / تأكيد والمتابعة / إغلاق ...)
        if Q.tap_text(*DISMISS_TEXTS, optional=True, wait=2.0):
            continue
        # ٢) زرار ✕ بالـcontentDescription «إغلاق» (شيت الموقع)
        nodes = Q.dump_ui()
        n = Q.find(nodes, "إغلاق")
        if n is not None and Q.is_real(n):
            pt = Q.tap_point_of(nodes, n)
            if pt:
                Q.sh("adb shell input tap %d %d" % (pt[0], pt[1]))
                time.sleep(2.0)
                continue
        # ٣) رجوع — بيقفل الـModalBottomSheet ويثبت الإغلاق (onDismissRequest)
        Q.back()
        time.sleep(2.0)
    return not blockers_in(Q.dump_ui())


def prepare_app():
    """force-stop + تشغيل مرة واحدة + قفل كل الشيتات. True = نضيف."""
    Q.sh("adb shell am force-stop %s" % Q.PKG)
    time.sleep(2.0)
    open_route("home", wait=5.0)
    # شاشة «استكمال بيانات الحساب» لازم تكون عدّت — لو لسه، بنكملها بالإحداثيات
    # ولو ما اتعدهتش بنفشل بدل ما نصوّر ٨٤ نسخة منها (رن ٨).
    if qa_login._profile_screen_visible():
        Q.note("شاشة استكمال البيانات لسه ظاهرة — بنكملها بالإحداثيات")
        qa_login.complete_profile_by_coords(say=Q.note)
        time.sleep(3.0)
    if qa_login._profile_screen_visible():
        Q.note("فشل: شاشة استكمال البيانات ما اتعدهتش")
        return False
    if clear_blockers():
        return True
    Q.note("لسه محجوب — إعادة تشغيل تانية")
    Q.sh("adb shell am force-stop %s" % Q.PKG)
    time.sleep(2.0)
    open_route("home", wait=5.0)
    return clear_blockers()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="screens")
    ap.add_argument("--repo", default=".")
    ap.add_argument("--project", default="gen-lang-client-0819404609")
    ap.add_argument("--database", default="ai-studio-android-rafeeqal-2a1cdf27-b344-4f10-b858-04c53610ba1d")
    args = ap.parse_args()

    Q.OUT = args.out
    os.makedirs(Q.OUT, exist_ok=True)

    api_key = Q.load_api_key(args.repo)
    if not api_key:
        Q.note("مفيش API key — وقفت")
        return 2
    stamp = time.strftime("%H%M%S")
    email = "qa.screens.%s@example.com" % stamp
    pw = "QaTest!%s" % stamp
    code, body = Q.sign_up(api_key, email, pw)
    Q.note("حساب الشاشات: %s %s" % (code, body.get("localId", body)))
    if code != 200:
        return 2
    uid, token = body["localId"], body["idToken"]
    Q.seed_user_profile(api_key, token, uid, "فحص الشاشات", "01000000010",
                        args.project, args.database)

    rows = []
    exit_code = 0
    try:
        # qa_login بيكمّل شاشة «استكمال بيانات الحساب» بالكتابة بالإحداثيات.
        # Q.login كان بيحاول بالـEditText، الشاشة دي مفيهاش EditText في
        # uiautomator dump، فكان بيستسلم والتطبيق يفضل واقف عليها (رن ٨).
        logged = qa_login.login_verified(email, pw, note=Q.note)
        Q.note("دخول الشاشات: %s" % logged)
        first_clean = prepare_app()
        rows.append(("first_run_sheets",
                     "OK" if first_clean else "BAD",
                     "الشيتات اتقفلت" if first_clean else "الشيتات لسه فوق الشاشة"))
        Q.note("الشيتات: %s" % ("اتقفلت" if first_clean else "لسه ظاهرة"))
        if not first_clean:
            # مش بنمشي على ٨٤ شاشة عشان نسجّل ٨٤ نسخة من نفس الشاشة (رن ٨).
            STALL[0] = ("first_run_sheets",
                        "شاشة أول التشغيل / استكمال البيانات ما اتعدهتش")
            Q.note("فشل قبل المشوار: %s" % STALL[0][1])
        route_shots = 0
        for route in (ROUTES if first_clean else []):
            Q.sh("adb logcat -c")
            open_route(route)
            shot_name = re.sub(r"[^A-Za-z0-9_.-]+", "_", route)
            clean = clear_blockers()
            path = Q.shot("screen_" + shot_name + ("" if clean else "_BAD"))
            post_ok, post_why = postprocess(path)
            same_text, same_img, streak = note_sig(route, path)
            shot_ok, shot_why = shot_status(path, same_text, same_img, streak)
            alive = Q.app_in_foreground()
            rc, crash, _ = Q.sh("adb logcat -d | grep -a 'FATAL EXCEPTION' -A4 | head -12")
            t = texts()
            empty = len([x for x in t if len(x) > 2]) <= 2
            status = "OK"
            if (crash or "").strip():
                status = "CRASH"
            elif not alive:
                status = "NOT_OPEN"
            elif not clean:
                status = "BAD"
            elif STALL[0] is not None:
                status = "STALL"
            elif not shot_ok:
                status = "DUPLICATE"
            elif empty:
                status = "EMPTY"
            note = " | ".join(t[:4])[:120]
            if not shot_ok and shot_why:
                note = shot_why + " · " + note
            route_shots += 1
            rows.append((route, status, note))
            Q.note("شاشة %s → %s %s" % (route, status, note))
            if STALL[0] is not None:
                Q.note("بوقف المشوار: الهارنس واقف على %s" % (STALL[0][1],))
                break
            if not EARLY[0] and route_shots >= 10:
                EARLY[0] = True
                Q.note("بعد أول ١٠ شاشات: %d نص مختلف" % len(SIGS_SEEN))
                if len(SIGS_SEEN) < 8:
                    STALL[0] = ("first10",
                                "١٠ شاشات بـ%d نص مختلف بس — الـnavigation مش بيعمل حاجة"
                                % len(SIGS_SEEN))
                    Q.note("وقف: أقل من ٨ نصوص مختلفة في أول ١٠ شاشات")
                    break
        server_ok = (os.environ.get("SERVER_OK", "true").lower() == "true")
        if not server_ok:
            rows.append(("rooms", "SKIP_SERVER",
                         "السيرفر مش متاح — قاعة التحديات ما اتصورتش. ده مش عيب في التطبيق."))
            Q.note("تخطّي القاعة: السيرفر مش متاح (SERVER_OK=false)")
        if STALL[0] is None and server_ok:
            try:
                walk_rooms(rows)
            except Exception as exc:  # noqa: BLE001
                rows.append(("rooms_walk", "CRASH", str(exc)[:140]))
                Q.note("مسار القاعة وقع: %s" % exc)
        else:
            Q.note("تخطّي مسار القاعة: الهارنس واقف")
    finally:
        Q.fs_delete_doc(api_key, token, args.project, args.database, "users/" + uid)
        Q.delete_account(api_key, token)
        lines = ["| الشاشة | الحالة | ملاحظة |", "|---|---|---|"]
        for r, s, n in rows:
            lines.append("| %s | %s | %s |" % (r, s, n.replace("|", "/")))
        bad = [r for r in rows if r[1] != "OK"]
        dialogs = [r for r in rows if r[1] in ("BAD", "DIALOG", "DUPLICATE", "STALL")]
        dialog_gate = bool(dialogs)
        lines.append("")
        try:
            n_png = len([f for f in os.listdir(Q.OUT) if f.lower().endswith(".png")])
        except OSError:
            n_png = -1
        lines.append("الصور: %d · الصفوف: %d · سليمة: %d · فيها مشكلة: %d"
                     % (n_png, len(rows), len(rows) - len(bad), len(bad)))
        p = os.path.join(Q.OUT, "screens_report.txt")
        with open(p, "w", encoding="utf-8") as f:
            f.write("\n".join(lines) + "\n")
        Q.note("التقرير: %s" % p)
        for line in lines:
            Q.note(line)
        if dialog_gate:
            if STALL[0] is not None:
                Q.note("فشل: الهارنس وقف على %s — الشاشة: %s"
                       % (STALL[0][0], STALL[0][1]))
            Q.note("فشل: %d من %d صورة مش صالحة — BAD أو DUPLICATE (%s)"
                   % (len(dialogs), len(rows), ", ".join(r[0] for r in dialogs[:12])))
            exit_code = 1
    return exit_code


if __name__ == "__main__":
    sys.exit(main())
