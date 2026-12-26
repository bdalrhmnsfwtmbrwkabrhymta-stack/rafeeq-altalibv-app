#!/usr/bin/env bash
# setup-tts-selftest — بيشغّل storage/tts-selftest.py على السيرفر الشغال ويطبع النتيجة في اللوج.
# من مسار الأدمن:
#     POST /admin/setup {"name":"tts-selftest","sha":"<commit>","confirm":"run"}
#     GET  /admin/setup-status     ← النتيجة (8 فحوص + RESULT: n/8)
# مبيطبعش التوكن — tts-selftest.py بيقراه من ~/rafiq-server/token جوه نفسه.
set -u
BASE="${RAFIQ_HOME:-$HOME/rafiq-server}"
SHA="${RAFIQ_SETUP_SHA:-}"
REPO="bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app"
PORT="${PORT:-8088}"
say() { echo "[$(date +%H:%M:%S)] $*"; }

say "== tts-selftest start =="
say "BASE=$BASE  sha=${SHA:-؟}  port=$PORT"
if [ -z "$SHA" ]; then
  say "FAIL: RAFIQ_SETUP_SHA مش موجود (المسار لازم يتبعت من /admin/setup)"
  exit 1
fi
URL="https://raw.githubusercontent.com/$REPO/$SHA/storage/tts-selftest.py"
OUT="/tmp/rafiq-tts-selftest.py"
if ! curl -fsSL "$URL" -o "$OUT"; then
  say "FAIL: تنزيل السكربت فشل: $URL"
  exit 1
fi
say "السكربت اتنزّل ($(stat -c%s "$OUT") بايت) — python3 $(python3 -V 2>&1 | awk '{print $2}')"
say "-- تشغيل الاختبار على http://127.0.0.1:$PORT --"
RAFIQ_BASE="http://127.0.0.1:$PORT" RAFIQ_HOME_DIR="$(dirname "$BASE")" python3 "$OUT"
CODE=$?
say "== exit=$CODE =="
if [ "$CODE" = "0" ]; then
  say "TTS_SELFTEST_OK"
else
  say "TTS_SELFTEST_FAILED"
fi
exit "$CODE"
