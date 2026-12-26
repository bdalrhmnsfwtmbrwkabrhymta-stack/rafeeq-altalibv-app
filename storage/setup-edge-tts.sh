#!/usr/bin/env bash
# setup-edge-tts — يثبّت edge-tts (صوت عربي عصبي مجاني) عشان سيرفر متعلم يولّد الصوت بنفسه.
#
# ليه venv؟ عشان ما نلمسش بايثون النظام خالص (Ubuntu 24 بيمنع pip في النظام)،
# والسيرفر بيلاقي الـvenv لوحده على $BASE/tts/venv/bin/python3.
#
# آمن يتشغّل أكتر من مرة: لو edge-tts متسطّب بالفعل، مش بيعيد أي تنصيب.
# الاستخدام على اللابتوب:
#     bash storage/setup-edge-tts.sh
# أو من مسار الأدمن (بعد ما يتعمل deploy لسيرفر فيه "edge-tts" في SETUP_SCRIPTS):
#     POST /admin/setup  {"name":"edge-tts","sha":"<commit>","confirm":"run"}
#
# مفيش أي مفتاح ولا حساب ولا فلوس — edge-tts بستخدم خدمة القراءة المجانية بتاعة Edge.
set -u
BASE="${RAFIQ_HOME:-$HOME/rafiq-server}"
VENV="$BASE/tts/venv"
CACHE="$BASE/tts/cache"
TMP="$BASE/tts/tmp"
TOKEN_FILE="$BASE/token"
PORT="${PORT:-8088}"
say() { echo "[$(date +%H:%M:%S)] $*"; }

say "== setup-edge-tts start =="
say "BASE=$BASE"
say "python3: $(python3 -V 2>&1)"

mkdir -p "$CACHE" "$TMP" || { say "FAIL: مش قادر أعمل مجلدات الكاش في $BASE/tts"; exit 1; }
say "-- مجلدات الكاش جاهزة"

# ---------- 1) المفسّر اللي فيه edge-tts ----------
PY=""
if [ -x "$VENV/bin/python3" ] && "$VENV/bin/python3" -c "import edge_tts" >/dev/null 2>&1; then
  PY="$VENV/bin/python3"
  say "-- edge-tts متسطّب بالفعل في الـvenv — مفيش تنصيب جديد"
else
  say "-- إنشاء venv في $VENV"
  if [ ! -x "$VENV/bin/python3" ]; then
    python3 -m venv "$VENV" 2>&1 | tail -3
  fi
  if [ -x "$VENV/bin/python3" ]; then
    say "-- تنصيب edge-tts (حزمة صغيرة، مجانية)"
    "$VENV/bin/python3" -m pip install --quiet --disable-pip-version-check edge-tts 2>&1 | tail -5
    if "$VENV/bin/python3" -c "import edge_tts" >/dev/null 2>&1; then
      PY="$VENV/bin/python3"
    fi
  fi
fi

# ---------- 2) لو الـvenv مش متاح (python3-venv ناقص) → تنصيب للمستخدم ----------
if [ -z "$PY" ]; then
  say "-- الـvenv مش متاح — بنجرّب تنصيب للمستخدم (--user)"
  python3 -m pip install --user --quiet --disable-pip-version-check --break-system-packages edge-tts 2>&1 | tail -5
  if ! python3 -c "import edge_tts" >/dev/null 2>&1; then
    python3 -m pip install --user --quiet --disable-pip-version-check edge-tts 2>&1 | tail -5
  fi
  if python3 -c "import edge_tts" >/dev/null 2>&1; then
    PY="$(command -v python3)"
  fi
fi

if [ -z "$PY" ]; then
  say "FAIL: edge-tts مش متسطّب"
  say "     لو الرسالة بتقول python3-venv ناقص:  sudo apt install -y python3-venv"
  say "     وبعدين شغّل السكربت تاني."
  exit 1
fi
say "-- المفسّر: $PY"
"$PY" -c "import edge_tts, sys; print('    edge-tts', getattr(edge_tts, '__version__', '?'), '| python', sys.version.split()[0])" 2>&1 | tail -2

# ---------- 3) توليد تجريبي حقيقي ----------
say "-- توليد تجريبي (جملة مصرية)"
OUT="$TMP/setup-check.mp3"
rm -f "$OUT"
"$PY" -m edge_tts --voice ar-EG-SalmaNeural --rate=+0% \
  --text "أهلاً بيك يا عبد الرحمن، الصوت العربي شغال من السيرفر." \
  --write-media "$OUT" --no-progress 2>&1 | tail -3
SIZE=$(stat -c%s "$OUT" 2>/dev/null || echo 0)
say "    حجم الملف: $SIZE بايت"
if [ "$SIZE" -lt 1024 ]; then
  say "FAIL: edge-tts رجع ملف فاضي — غالبًا النت على اللابتوب مقطوع أو مايكروسوفت بترفض مؤقتًا"
  say "     جرّب: $PY -m edge_tts --voice ar-EG-SalmaNeural --text \"تجربة\" --write-media /tmp/t.mp3"
  rm -f "$OUT"
  exit 1
fi
rm -f "$OUT"

# ---------- 4) اختبار الـendpoint نفسه (لو السيرفر شغال) ----------
say "-- اختبار /tts من السيرفر (بورت $PORT)"
if [ ! -f "$TOKEN_FILE" ]; then
  say "    تخطي: ملف التوكن $TOKEN_FILE مش موجود (السيرفر لسه ما اشتغلش)"
else
  TK=$(cat "$TOKEN_FILE")
  URL="http://127.0.0.1:$PORT/tts"
  # /tts/voices بيجبر السيرفر يفحص edge-tts من جديد (عشان التنصيب يبان فورًا)
  curl -s -m 30 -o /dev/null -H "X-Token: $TK" "http://127.0.0.1:$PORT/tts/voices"
  TEXT=$(python3 -c "import urllib.parse; print(urllib.parse.quote('اختبار الصوت من السيرفر بعد التنصيب'))")
  RESULT=""
  ENDPOINT_FAIL=0
  for attempt in 1 2 3 4 5; do
    RESULT=$(curl -s -m 60 -o "$TMP/endpoint-check.mp3" -w '%{http_code} %{size_download} %{time_total}' \
      -H "X-Token: $TK" "$URL?text=$TEXT&voice=salma" 2>&1)
    case "$RESULT" in
      200\ *) break ;;
    esac
    sleep 3
  done
  say "    الرد (http حجم ثواني): $RESULT"
  case "$RESULT" in
    200\ *)
      say "    ENDPOINT OK — الملف: $(stat -c%s "$TMP/endpoint-check.mp3" 2>/dev/null) بايت"
      HIT=$(curl -s -m 20 -o /dev/null -D - -H "X-Token: $TK" "$URL?text=$TEXT&voice=salma" | tr -d '\r' | grep -i '^x-tts-cache' || true)
      say "    الكاش في الطلب التاني: ${HIT:-مش واضح}"
      ;;
    000*|404*)
      say "    مش متحقق: السيرفر مش شغال دلوقتي أو النسخة اللي شغالة مش فيها /tts بعد"
      say "    (التنصيب نفسه تمام — اعمل deploy للنسخة الجديدة وبعدين اختبر)"
      ;;
    *)
      say "    فشل: /tts رجّع $RESULT"
      head -c 400 "$TMP/endpoint-check.mp3" 2>/dev/null; echo
      say "    شوف لوج السيرفر: tail -50 $BASE/server.log"
      ENDPOINT_FAIL=1
      ;;
  esac
  rm -f "$TMP/endpoint-check.mp3"
  if [ "$ENDPOINT_FAIL" = "1" ]; then
    say "SETUP_EDGE_TTS_FAILED (التنصيب تمام بس الـendpoint مش شغال)"
    exit 1
  fi
fi

# ---------- 5) ملخص ----------
say "-- الكاش: $(find "$CACHE" -type f 2>/dev/null | wc -l) ملف، $(du -sh "$CACHE" 2>/dev/null | cut -f1)"
say "-- الأصوات المتاحة: ar-EG-SalmaNeural (بنت) و ar-EG-ShakirNeural (ولد)"
say "SETUP_EDGE_TTS_DONE"
