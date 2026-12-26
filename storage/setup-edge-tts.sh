#!/usr/bin/env bash
# setup-edge-tts — يثبّت edge-tts (صوت عربي عصبي مجاني) عشان سيرفر متعلم يولّد الصوت بنفسه.
#
# ليه venv؟ عشان ما نلمسش بايثون النظام خالص (Ubuntu 24 بيمنع pip في النظام).
# آمن يتشغّل أكتر من مرة: لو edge-tts شغال، مش بيعيد أي تنصيب.
# ولو فيه venv ناقص من محاولة فاشلة (اتعمل من غير pip) بيمسحه ويكمّل بمسار تاني.
#
# الاستخدام على اللابتوب:
#     bash storage/setup-edge-tts.sh
# أو من مسار الأدمن (بعد deploy لسيرفر فيه "edge-tts" في SETUP_SCRIPTS):
#     POST /admin/setup  {"name":"edge-tts","sha":"<commit>","confirm":"run"}
#
# مفيش أي مفتاح ولا حساب ولا فلوس — edge-tts بستخدم خدمة القراءة المجانية بتاعة Edge.
set -u
BASE="${RAFIQ_HOME:-$HOME/rafiq-server}"
VENV="$BASE/tts/venv"
VENV_PY="$VENV/bin/python3"
CACHE="$BASE/tts/cache"
TMP="$BASE/tts/tmp"
LIBS="$BASE/tts/pylibs"       # تنصيب بديل (pip --target) لما الـvenv مش متاح
PY_FILE="$BASE/tts/python"    # المفسّر اللي السيرفر بيستخدمه — بيتكتب هنا بعد التأكد
TOKEN_FILE="$BASE/token"
PORT="${PORT:-8088}"
say() { echo "[$(date +%H:%M:%S)] $*"; }

# بيعرف يستورد edge_tts؟ (بياخد في الحسبان تنصيب pylibs لو موجود)
has_tts() {
  PYTHONPATH="$LIBS${PYTHONPATH:+:$PYTHONPATH}" "$1" -c "import edge_tts" >/dev/null 2>&1
}

say "== setup-edge-tts start =="
say "BASE=$BASE"
say "python3: $(python3 -V 2>&1)"
mkdir -p "$CACHE" "$TMP" || { say "FAIL: مش قادر أعمل مجلدات الكاش في $BASE/tts"; exit 1; }
say "-- مجلدات الكاش جاهزة"

# ---------- ١) المفسّر اللي فيه edge-tts ----------
PY=""

# venv شغال من مرة قبل كده؟
if [ -x "$VENV_PY" ] && has_tts "$VENV_PY"; then
  PY="$VENV_PY"
  say "-- edge-tts متسطّب بالفعل في الـvenv — مفيش تنصيب جديد"
fi

# venv موجود بس مفيهوش pip (python3-venv مش متسطّب) → بنمسحه عشان ما يخبّيش تنصيب شغال
if [ -z "$PY" ] && [ -e "$VENV" ]; then
  if [ -x "$VENV_PY" ] && "$VENV_PY" -m pip --version >/dev/null 2>&1; then
    say "-- الـvenv موجود وفيه pip — هننصّب جواه"
  else
    say "-- الـvenv موجود بس مفيهوش pip (python3-venv ناقص) — بنمسحه: $VENV"
    rm -rf "$VENV"
  fi
fi

# إنشاء venv جديد
if [ -z "$PY" ] && [ ! -e "$VENV" ]; then
  say "-- إنشاء venv في $VENV"
  python3 -m venv "$VENV" 2>&1 | tail -3
  if [ -x "$VENV_PY" ] && ! "$VENV_PY" -m pip --version >/dev/null 2>&1; then
    say "-- الـvenv الجديد مفيهوش pip — بنمسحه عشان ما يخبّيش أي تنصيب تاني"
    rm -rf "$VENV"
  fi
fi

# تنصيب في الـvenv
if [ -z "$PY" ] && [ -x "$VENV_PY" ]; then
  say "-- تنصيب edge-tts في الـvenv (حزمة صغيرة، مجانية)"
  "$VENV_PY" -m pip install --quiet --disable-pip-version-check edge-tts 2>&1 | tail -5
  if has_tts "$VENV_PY"; then
    PY="$VENV_PY"
  else
    say "-- التنصيب في الـvenv ما نجحش — بنمسحه وبنكمّل بمسار تاني"
    rm -rf "$VENV"
  fi
fi

# مسار تاني: تنصيب للمستخدم (ده اللي اشتغل على اللابتوب)
if [ -z "$PY" ]; then
  say "-- بننصّب للمستخدم (pip --user)"
  python3 -m pip install --user --quiet --disable-pip-version-check --break-system-packages edge-tts 2>&1 | tail -5
  if ! has_tts "$(command -v python3)"; then
    python3 -m pip install --user --quiet --disable-pip-version-check edge-tts 2>&1 | tail -5
  fi
  if has_tts "$(command -v python3)"; then
    PY="$(command -v python3)"
  fi
fi

# مسار أخير: تنصيب جوّه مجلد السيرفر (pip --target) — مستقل عن HOME وعن بايثون النظام
if [ -z "$PY" ]; then
  say "-- بننصّب في مجلد جوّه السيرفر (pip --target $LIBS)"
  mkdir -p "$LIBS"
  python3 -m pip install --target "$LIBS" --quiet --disable-pip-version-check --break-system-packages edge-tts 2>&1 | tail -5
  if has_tts "$(command -v python3)"; then
    PY="$(command -v python3)"
  fi
fi

# ---------- ٢) تأكيد نهائي وتسجيل المفسّر ----------
if [ -z "$PY" ] || ! has_tts "$PY"; then
  say "FAIL: edge-tts مش متسطّب"
  say "     لو الرسالة بتقول python3-venv ناقص:  sudo apt install -y python3-venv  وبعدين شغّل السكربت تاني."
  exit 1
fi
printf '%s\n' "$PY" > "$PY_FILE"
say "-- المفسّر المسجّل في $PY_FILE: $PY"
PYTHONPATH="$LIBS${PYTHONPATH:+:$PYTHONPATH}" "$PY" -c \
  "import edge_tts, sys; print('    edge-tts', getattr(edge_tts, '__version__', '?'), '| python', sys.version.split()[0])" 2>&1 | tail -2

# ---------- ٣) توليد تجريبي حقيقي ----------
say "-- توليد تجريبي (جملة مصرية)"
OUT="$TMP/setup-check.mp3"
rm -f "$OUT"
PYTHONPATH="$LIBS${PYTHONPATH:+:$PYTHONPATH}" "$PY" -m edge_tts --voice ar-EG-SalmaNeural --rate=+0% \
  --text "أهلاً بيك يا عبد الرحمن، الصوت العربي شغال من السيرفر." \
  --write-media "$OUT" --no-progress 2>&1 | tail -3
SIZE=$(stat -c%s "$OUT" 2>/dev/null || echo 0)
say "    حجم الملف: $SIZE بايت"
if [ "$SIZE" -lt 1024 ]; then
  say "FAIL: edge-tts رجع ملف فاضي — غالبًا النت على اللابتوب مقطوع أو مايكروسوفت بترفض مؤقتًا"
  say "     جرّب: \"$PY\" -m edge_tts --voice ar-EG-SalmaNeural --text \"تجربة\" --write-media /tmp/t.mp3"
  rm -f "$OUT"
  exit 1
fi
rm -f "$OUT"

# ---------- ٤) اختبار الـendpoint نفسه (لو السيرفر شغال) ----------
say "-- اختبار /tts من السيرفر (بورت $PORT)"
if [ ! -f "$TOKEN_FILE" ]; then
  say "    تخطي: ملف التوكن $TOKEN_FILE مش موجود (السيرفر لسه ما اشتغلش)"
else
  TK=$(cat "$TOKEN_FILE")
  URL="http://127.0.0.1:$PORT/tts"
  # /tts/voices بيجبر السيرفر يفحص المفسّر وedge-tts من جديد (عشان التنصيب يبان من غير restart)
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

# ---------- ٥) ملخص ----------
say "-- الكاش: $(find "$CACHE" -type f 2>/dev/null | wc -l) ملف، $(du -sh "$CACHE" 2>/dev/null | cut -f1)"
say "-- الأصوات المتاحة: ar-EG-SalmaNeural (بنت) و ar-EG-ShakirNeural (ولد)"
say "SETUP_EDGE_TTS_DONE"
