#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""اختبار مسار الصوت (/tts) على سيرفر متعلم — بيتشغّل على اللابتوب نفسه.

    python3 ~/rafiq-server/tts-selftest.py
    # أو من الفرع مباشرة:
    curl -fsSL <raw>/storage/tts-selftest.py | python3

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


def fetch(path, with_token=True, timeout=90):
    """بيرجّع (status, headers, body) — ومش بيرفع استثناء على 4xx/5xx."""
    url = BASE + path
    request = urllib.request.Request(url)
    if with_token and TOKEN:
        request.add_header("X-Token", TOKEN)
    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:
            return response.status, dict(response.headers), response.read()
    except urllib.error.HTTPError as error:
        return error.code, dict(error.headers or {}), error.read()
    except Exception as error:  # noqa: BLE001
        return 0, {}, str(error).encode("utf-8")


def tts_path(text, voice="salma", rate=None):
    query = {"text": text, "voice": voice}
    if rate:
        query["rate"] = rate
    return "/tts?" + urllib.parse.urlencode(query)


def is_mp3(body):
    return len(body) > 1024 and (body[:3] == b"ID3" or (body[0] == 0xFF and (body[1] & 0xE0) == 0xE0))


def main():
    print("BASE=%s  token=%s" % (BASE, "موجود" if TOKEN else "مش موجود (الاختبارات المحمية هتفشل)"))

    # ١) الأصوات
    status, _headers, body = fetch("/tts/voices", timeout=30)
    try:
        payload = json.loads(body.decode("utf-8"))
        aliases = [item.get("alias") for item in payload.get("voices", [])]
    except Exception:  # noqa: BLE001
        payload, aliases = {}, []
    report(1, "GET /tts/voices", status == 200 and "salma" in aliases and "shakir" in aliases,
           "status=%s voices=%s engine=%s" % (status, aliases, payload.get("engine")))

    # ٢) توليد درس حقيقي (أول طلب — miss)
    started = time.time()
    status, headers, body = fetch(tts_path(LESSON, "shakir"))
    elapsed = time.time() - started
    content_type = headers.get("Content-Type", "")
    report(2, "GET /tts درس (شاكر)", status == 200 and content_type.startswith("audio/mpeg")
           and len(body) > 3000,
           "status=%s type=%s bytes=%d %.2fs cache=%s"
           % (status, content_type, len(body), elapsed, headers.get("X-TTS-Cache")))

    # ٣) الملف صوت MP3 صالح ومدته معقولة (48 kbps → ~6000 بايت/ثانية)
    seconds = len(body) / 6000.0
    report(3, "ملف MP3 صالح والمدة معقولة", is_mp3(body) and 2 <= seconds <= 180,
           "bytes=%d ≈%.1f ثانية" % (len(body), seconds))

    # ٤) نفس النص تاني — لازم كاش
    started = time.time()
    status2, headers2, body2 = fetch(tts_path(LESSON, "shakir"))
    elapsed2 = time.time() - started
    report(4, "نفس النص تاني من الكاش",
           status2 == 200 and headers2.get("X-TTS-Cache") == "hit" and len(body2) == len(body),
           "status=%s cache=%s %.3fs bytes=%d" % (status2, headers2.get("X-TTS-Cache"),
                                                  elapsed2, len(body2)))

    # ٥) نص فاضي → 400
    status, _headers, _body = fetch("/tts?text=", timeout=20)
    report(5, "نص فاضي → 400", status == 400, "status=%s" % status)

    # ٦) من غير توكن → 401
    status, _headers, _body = fetch(tts_path("اختبار"), with_token=False, timeout=20)
    report(6, "من غير توكن → 401", status == 401, "status=%s" % status)

    # ٧) صوت مش موجود → 400
    status, _headers, _body = fetch(tts_path("اختبار", "nobody"), timeout=20)
    report(7, "صوت غير معروف → 400", status == 400, "status=%s" % status)

    # ٨) /health فيه tts
    status, _headers, body = fetch("/health", timeout=20)
    try:
        health = json.loads(body.decode("utf-8"))
    except Exception:  # noqa: BLE001
        health = {}
    report(8, "/health فيه tts", status == 200 and "tts" in (health.get("features") or []),
           "build=%s tts=%s" % (health.get("build"), json.dumps(health.get("tts"), ensure_ascii=False)))

    passed = sum(1 for item in results if item)
    print("RESULT: %d/%d" % (passed, len(results)))
    return 0 if passed == len(results) else 1


if __name__ == "__main__":
    sys.exit(main())
