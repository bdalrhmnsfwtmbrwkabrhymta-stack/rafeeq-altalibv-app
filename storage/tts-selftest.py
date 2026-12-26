#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""اختبار مسار الصوت (/tts) على سيرفر متعلم — بيتشغّل على اللابتوب نفسه.

    python3 ~/rafiq-server/tts-selftest.py
    # أو من الفرع مباشرة:
    curl -fsSL <raw>/storage/tts-selftest.py | python3

المتوقع: صوت السيرفر = Gemini/Achird بس، والاحتياط = صوت الجهاز في التطبيق.
بيطبع سطر PASS/FAIL لكل بند وآخر سطر RESULT: n/8.
**مبيطبعش التوكن** — بيقراه من ~/rafiq-server/token جوه السكربت.
"""

import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

BASE = os.environ.get("RAFIQ_BASE", "http://127.0.0.1:8088").rstrip("/")
HOME = os.environ.get("RAFIQ_HOME_DIR") or os.path.expanduser("~")
TOKEN_FILE = os.path.join(HOME, "rafiq-server", "token")
LESSON = ("النهارده هنشرح درس الضوء. الضوء بينتشر في خطوط مستقيمة، "
          "وسرعته في الفراغ حوالي ٣٠٠ ألف كيلومتر في الثانية.")
results = []


def token():
    try:
        with open(TOKEN_FILE, "r", encoding="utf-8") as handle:
            return handle.read().strip()
    except OSError:
        return ""


TOKEN = token()


def report(number, name, ok, note=""):
    results.append(bool(ok))
    print("%d) %s: %s%s" % (number, name, "PASS" if ok else "FAIL", ("  " + note) if note else ""))


def fetch(path, with_token=True, timeout=120):
    """بيرجّع (status, headers, body) — ومش بيرفع استثناء على 4xx/5xx."""
    request = urllib.request.Request(BASE + path)
    if with_token and TOKEN:
        request.add_header("X-Token", TOKEN)
    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:
            return response.status, dict(response.headers), response.read()
    except urllib.error.HTTPError as error:
        return error.code, dict(error.headers or {}), error.read()
    except Exception as error:  # noqa: BLE001
        return 0, {}, str(error).encode("utf-8")


def tts_path(text, voice="achird", rate=None):
    query = {"text": text, "voice": voice}
    if rate:
        query["rate"] = rate
    return "/tts?" + urllib.parse.urlencode(query)


def audio_seconds(body, content_type):
    """مدة تقريبية من حجم الملف: WAV 24k mono 16-bit = 48 كيلو/ث، MP3 48k = 6 كيلو/ث."""
    if "wav" in content_type:
        return len(body) / 48000.0
    return len(body) / 6000.0


def main():
    print("BASE=%s  token=%s" % (BASE, "موجود" if TOKEN else "مش موجود (الاختبارات المحمية هتفشل)"))

    # ١) الأصوات: achird بس والاحتياط صوت الجهاز
    status, _headers, body = fetch("/tts/voices", timeout=30)
    try:
        payload = json.loads(body.decode("utf-8"))
        aliases = [item.get("alias") for item in payload.get("voices", [])]
    except Exception:  # noqa: BLE001
        payload, aliases = {}, []
    report(1, "GET /tts/voices = achird بس + fallback=device",
           status == 200 and aliases == ["achird"] and payload.get("default") == "achird"
           and payload.get("fallback") == "device",
           "status=%s voices=%s default=%s fallback=%s engine=%s"
           % (status, aliases, payload.get("default"), payload.get("fallback"),
              payload.get("engine")))

    # ٢) توليد درس حقيقي بصوت Achird (أول طلب — miss)
    started = time.time()
    status, headers, body = fetch(tts_path(LESSON))
    elapsed = time.time() - started
    content_type = headers.get("Content-Type", "")
    engine = headers.get("X-TTS-Engine", "")
    ok2 = status == 200 and content_type.startswith("audio/") and len(body) > 20000
    report(2, "GET /tts درس (achird)", ok2,
           "status=%s type=%s bytes=%d %.1fs engine=%s cache=%s"
           % (status, content_type, len(body), elapsed, engine, headers.get("X-TTS-Cache")))
    if status == 503:
        print("   ملاحظة: 503 = صوت السيرفر مش متاح (مفتاح مش موجود أو حصة جوجل خلصت) —"
              " التطبيق المفروض يستخدم صوت الجهاز. التفاصيل: %s"
              % body.decode("utf-8", "replace")[:200])

    # ٣) الملف صوت صالح ومدته معقولة
    seconds = audio_seconds(body, content_type)
    valid = (body[:4] == b"RIFF") if "wav" in content_type else (body[:3] == b"ID3" or
                                                                 (len(body) > 1 and body[0] == 0xFF))
    report(3, "ملف صوت صالح والمدة معقولة", valid and 2 <= seconds <= 180,
           "bytes=%d ≈%.1f ثانية" % (len(body), seconds))

    # ٤) نفس النص تاني — لازم كاش
    started = time.time()
    status2, headers2, body2 = fetch(tts_path(LESSON), timeout=30)
    elapsed2 = time.time() - started
    report(4, "نفس النص تاني من الكاش",
           status2 == 200 and headers2.get("X-TTS-Cache") == "hit" and len(body2) == len(body),
           "status=%s cache=%s %.3fs bytes=%d"
           % (status2, headers2.get("X-TTS-Cache"), elapsed2, len(body2)))

    # ٥) نص فاضي → 400
    status, _headers, _body = fetch("/tts?text=", timeout=20)
    report(5, "نص فاضي → 400", status == 400, "status=%s" % status)

    # ٦) من غير توكن → 401
    status, _headers, _body = fetch(tts_path("اختبار"), with_token=False, timeout=20)
    report(6, "من غير توكن → 401", status == 401, "status=%s" % status)

    # ٧) صوت معطّل (salma/edge) → 400
    status, _headers, body = fetch(tts_path("اختبار", "salma"), timeout=20)
    report(7, "صوت مش متاح (salma) → 400", status == 400,
           "status=%s %s" % (status, body.decode("utf-8", "replace")[:80]))

    # ٨) /health فيه tts
    status, _headers, body = fetch("/health", timeout=20)
    try:
        health = json.loads(body.decode("utf-8"))
    except Exception:  # noqa: BLE001
        health = {}
    tts = health.get("tts") or {}
    report(8, "/health فيه tts", status == 200 and "tts" in (health.get("features") or []),
           "build=%s engine=%s gemini_key=%s"
           % (health.get("build"), tts.get("engine"), tts.get("gemini_key")))

    passed = sum(1 for item in results if item)
    print("RESULT: %d/%d" % (passed, len(results)))
    return 0 if passed == len(results) else 1


if __name__ == "__main__":
    sys.exit(main())
