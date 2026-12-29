#!/usr/bin/env bash
# deploy-server.sh — ينشر على سيرفر اللابتوب الحاجتين اللي محتاجين بعض:
#   ١) باتش القعدة الجماعية (quiz_json + room_quiz_answers + quiz_start/answer/reveal/next)
#      على نسخة server.py اللي على فرع السيرفر نفسها (مش نسخة أقدم ناقصة /tts و /media)
#   ٢) bot.py بتاع تقرير استهلاك اللابتوب (commit 63ca3c77)
#
# idempotent: لو الملف الشغال بالفعل هو نفسه (نفس sha256) والخدمة شغالة و/health تمام،
# مابيعملش نسخ ولا ريستارت، وبيطبع already=1 ويخلص بنجاح.
#
# الاستخدام على اللابتوب (مش محتاج git ولا clone):
#   bash deploy-server.sh
#   bash deploy-server.sh --force      # يجبر إعادة التثبيت والريستارت
#
# الفرع الافتراضي server-deploy: فرع للسيرفر بس، ومفيش وركفلو بيتبني عليه،
# فالبوش عليه مابيشغّلش أي رن ولا بيعمل ريلز.
#
# بيطبع في الآخر سطرين:
#   SERVER_OK sha=... size=... active=active health=ok already=0/1
#   BOT_OK    sha=... size=... active=active already=0/1
# وأي فشل بيطبع SERVER_FAIL / BOT_FAIL بالسبب وبيخرج بكود 1.

set -uo pipefail

REPO="bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app"
BRANCH="${RAFIQ_BRANCH:-server-deploy}"
APP="${RAFIQ_APP:-/home/et/rafiq-server}"
PORT="${RAFIQ_PORT:-8088}"
STORAGE_UNIT="mutaalim-storage"
BOT_UNIT="mutaalim-bot"

# بصمة الملف اللي اتجرّب فعليًا. لو اللي نزل مش بنفس البصمة، السكربت بيقف
# بدل ما ينشر نسخة مش اللي اتفحصت (الفروع على raw بيتكاش على الـCDN).
SERVER_SHA256="${RAFIQ_SERVER_SHA256:-a3429fe734e5c05d5609d09f05ff558566f5c9aeeea91a9a6d17550a14483d49}"
SERVER_SIZE_EXPECT=590027

# بوت تقرير الاستهلاك: commit كامل، مش اسم فرع.
BOT_SHA="${RAFIQ_BOT_SHA:-63ca3c77a1ccd683ec501210673c3c5f83c1b83a}"
BOT_SHA_FULL="${RAFIQ_BOT_SHA_FULL:-}"

FORCE=0
[ "${1:-}" = "--force" ] && FORCE=1

say()  { echo "[$(date -u +%H:%M:%S)] $*"; }
fail() { echo "$1"; exit 1; }

STAMP=$(date +%Y%m%d-%H%M%S)
TMPDIR_DEPLOY=$(mktemp -d /tmp/rafiq-deploy.XXXXXX)
trap 'rm -rf "$TMPDIR_DEPLOY"' EXIT

# ---------------------------------------------------------------- فحص أولي
say "== deploy-server start: user=$(id -un) app=$APP port=$PORT force=$FORCE =="
command -v python3 >/dev/null || fail "SERVER_FAIL python3 مش موجود"
command -v curl    >/dev/null || fail "SERVER_FAIL curl مش موجود"
python3 -c 'import sqlite3' 2>/dev/null || fail "SERVER_FAIL مكتبة sqlite3 مش موجودة"
[ -d "$APP" ] || fail "SERVER_FAIL المجلد $APP مش موجود — السيرفر مش متثبت على الجهاز ده"
say "python3 $(python3 -V 2>&1 | awk '{print $2}') · sqlite $(python3 -c 'import sqlite3;print(sqlite3.sqlite_version)')"

as_root() {
  # systemctl محتاج صلاحية؛ بنجرّب sudo من غير كلمة سر، وإلا بنفشل بمزاج واضح.
  if command -v sudo >/dev/null && sudo -n true 2>/dev/null; then
    sudo -n "$@"
  else
    "$@"
  fi
}

service_active() { systemctl is-active "$1" 2>/dev/null | head -n 1; }

health_ok() {
  local body
  body=$(curl -fsS --max-time 5 "http://127.0.0.1:${PORT}/health" 2>/dev/null) || return 1
  case "$body" in *'"ok"'*) return 0 ;; *) return 1 ;; esac
}

wait_health() {
  local i=0
  while [ "$i" -lt 60 ]; do
    if health_ok; then return 0; fi
    sleep 1
    i=$((i + 1))
  done
  return 1
}

# ---------------------------------------------------------------- ١) السيرفر
say "1/6 تنزيل server.py من $BRANCH (مع كسر الكاش) والتحقق من البصمة"
SERVER_URL="https://raw.githubusercontent.com/${REPO}/${BRANCH}/storage/server.py?t=${STAMP}"
curl -fsSL --retry 3 --connect-timeout 20 -o "$TMPDIR_DEPLOY/server.py" "$SERVER_URL" \
  || fail "SERVER_FAIL download server.py"
GOT_SHA256=$(sha256sum "$TMPDIR_DEPLOY/server.py" | cut -d' ' -f1)
GOT_SIZE=$(stat -c %s "$TMPDIR_DEPLOY/server.py")
say "نزل: size=$GOT_SIZE sha256=${GOT_SHA256:0:16}…"
if [ "$GOT_SHA256" != "$SERVER_SHA256" ] || [ "$GOT_SIZE" != "$SERVER_SIZE_EXPECT" ]; then
  fail "SERVER_FAIL الملف اللي نزل مش النسخة اللي اتجرّبت (متوقع sha256=${SERVER_SHA256:0:16}… size=$SERVER_SIZE_EXPECT) — مش هنشر نسخة مش مفحوصة"
fi

say "2/6 فحص server.py: صياغة + وجود القعدة الجماعية + وجود /tts و /media (مافيش رجوع لنسخة ناقصة)"
python3 -c 'import py_compile,sys;py_compile.compile(sys.argv[1],doraise=True)' "$TMPDIR_DEPLOY/server.py" \
  || fail "SERVER_FAIL صياغة server.py"
for marker in "quiz_start" "_room_quiz_json" "room_quiz_answers" '"/tts"' '"/media/"'; do
  grep -q -- "$marker" "$TMPDIR_DEPLOY/server.py" \
    || fail "SERVER_FAIL العلامة $marker مش موجودة — الملف مش هو المطلوب"
done
say "العلامات كلها موجودة"

CUR_SHA256=""
[ -f "$APP/server.py" ] && CUR_SHA256=$(sha256sum "$APP/server.py" | cut -d' ' -f1)
STORAGE_STATE=$(service_active "$STORAGE_UNIT")

if [ "$FORCE" = "0" ] && [ "$CUR_SHA256" = "$GOT_SHA256" ] && [ "$STORAGE_STATE" = "active" ] && health_ok; then
  say "3/6 السيرفر متحدّث بالفعل وشغال — مفيش نسخ ولا ريستارت"
  SERVER_ALREADY=1
else
  say "3/6 نسخة احتياطية + تثبيت + ريستارت $STORAGE_UNIT"
  if [ -f "$APP/server.py" ]; then
    cp -p "$APP/server.py" "$APP/server.py.bak.$STAMP" || fail "SERVER_FAIL backup server.py"
    say "backup: $APP/server.py.bak.$STAMP"
  else
    say "مفيش server.py قديم — تثبيت أول"
  fi
  install -m 755 "$TMPDIR_DEPLOY/server.py" "$APP/server.py" || fail "SERVER_FAIL install server.py"
  if [ "$STORAGE_STATE" = "active" ]; then
    if ! as_root systemctl restart "$STORAGE_UNIT" 2>/dev/null; then
      # نفس مسار البوت: لو الريستارت محتاج صلاحية مش متاحة، منقتلش العملية
      # ونسيبها كده — بنقتلها وسيستم دي (Restart=always) بيقومها بالكود الجديد.
      OLD_SPID=$(pgrep -f "$APP/server.py" 2>/dev/null | head -n 1)
      [ -n "$OLD_SPID" ] && kill "$OLD_SPID" 2>/dev/null
      say "ريستارت systemd مش متاح — قتلت العملية $OLD_SPID وسيستم دي هيقومها"
    fi
  else
    as_root systemctl start "$STORAGE_UNIT" 2>/dev/null || {
      nohup /usr/bin/python3 "$APP/server.py" >> "$APP/server.log" 2>&1 &
      say "الخدمة مش active والـsystemd مش متاح — شغّلت السيرفر بـnohup"
    }
  fi
  wait_health || fail "SERVER_FAIL الخدمة قامت بس /health مش بيرد على 127.0.0.1:$PORT (بص في: journalctl -u $STORAGE_UNIT -n 50)"
  SERVER_ALREADY=0
fi
STORAGE_STATE=$(service_active "$STORAGE_UNIT")
[ "$STORAGE_STATE" = "active" ] || fail "SERVER_FAIL $STORAGE_UNIT حالته $STORAGE_STATE"

# ---------------------------------------------------------------- ٢) البوت
say "4/6 تنزيل bot.py من $BOT_SHA والتحقق منه"
if [ -n "$BOT_SHA_FULL" ]; then BOT_REF="$BOT_SHA_FULL"; else BOT_REF="$BOT_SHA"; fi
curl -fsSL --retry 3 --connect-timeout 20 -o "$TMPDIR_DEPLOY/bot.py" \
  "https://raw.githubusercontent.com/${REPO}/${BOT_REF}/storage/bot.py" \
  || fail "BOT_FAIL download bot.py من $BOT_REF"
BOT_SIZE=$(stat -c %s "$TMPDIR_DEPLOY/bot.py")
[ "$BOT_SIZE" -gt 20000 ] || fail "BOT_FAIL حجم bot.py صغير ($BOT_SIZE) — يمكن صفحة خطأ"
python3 -c 'import ast,sys;ast.parse(open(sys.argv[1],encoding="utf-8").read())' "$TMPDIR_DEPLOY/bot.py" \
  || fail "BOT_FAIL صياغة bot.py"
for marker in "def answer_in_background" "الاستهلاك التقديري" "_usage_cost"; do
  grep -q -- "$marker" "$TMPDIR_DEPLOY/bot.py" || fail "BOT_FAIL العلامة $marker مش في bot.py"
done
say "bot.py size=$BOT_SIZE والعلامات موجودة"

BOT_NEW_SHA256=$(sha256sum "$TMPDIR_DEPLOY/bot.py" | cut -d' ' -f1)
BOT_CUR_SHA256=""
[ -f "$APP/bot.py" ] && BOT_CUR_SHA256=$(sha256sum "$APP/bot.py" | cut -d' ' -f1)
BOT_STATE=$(service_active "$BOT_UNIT")

if [ "$FORCE" = "0" ] && [ "$BOT_CUR_SHA256" = "$BOT_NEW_SHA256" ] && [ "$BOT_STATE" = "active" ]; then
  say "5/6 البوت متحدّث بالفعل وشغال — مفيش نسخ ولا ريستارت"
  BOT_ALREADY=1
else
  say "5/6 نسخة احتياطية + تثبيت + ريستارت $BOT_UNIT"
  if [ -f "$APP/bot.py" ]; then
    cp -p "$APP/bot.py" "$APP/bot.py.bak.$STAMP" || fail "BOT_FAIL backup bot.py"
    say "backup: $APP/bot.py.bak.$STAMP"
  else
    say "مفيش bot.py قديم — تثبيت أول"
  fi
  install -m 755 "$TMPDIR_DEPLOY/bot.py" "$APP/bot.py" || fail "BOT_FAIL install bot.py"
  if [ "$BOT_STATE" = "active" ]; then
    if ! as_root systemctl restart "$BOT_UNIT" 2>/dev/null; then
      # نفس مسار setup-bot.sh: قتل العملية وسيستم دي بيقومها (Restart=always)
      OLD_PID=$(pgrep -f "$APP/bot.py" 2>/dev/null | head -n 1)
      [ -n "$OLD_PID" ] && kill "$OLD_PID" 2>/dev/null
      say "ريستارت systemd مش متاح — قتلت العملية $OLD_PID وسيستم دي هيقومها"
    fi
  else
    nohup /usr/bin/python3 "$APP/bot.py" >> "$APP/bot.log" 2>&1 &
    say "الخدمة مش active — شغّلت البوت بـnohup"
  fi
  BOT_ALREADY=0
fi

# البوت مالوش /health، فبنشوف العملية نفسها شغالة على الملف الصح.
# بنستنى لحد ٢٥ ثانية: systemd بيرجع بعد ما يبدأ العملية، والبايثون محتاج وقت.
bot_pid_now() {
  local p first
  for p in $(pgrep -f "$APP/bot.py" 2>/dev/null); do
    [ "$p" = "$$" ] && continue
    first=$(tr '\0' '\n' < "/proc/$p/cmdline" 2>/dev/null | head -n 1)
    case "$(basename "${first:-}")" in
      python3|python|python3.*) echo "$p"; return 0 ;;
    esac
  done
  return 1
}

BOT_PID=""
i=0
while [ "$i" -lt 25 ]; do
  BOT_PID=$(bot_pid_now) && [ -n "$BOT_PID" ] && break
  BOT_PID=""
  sleep 1
  i=$((i + 1))
done
BOT_STATE=$(service_active "$BOT_UNIT")

# ---------------------------------------------------------------- ٣) التأكيد
say "6/6 تأكيد نهائي"
SERVER_FINAL_SHA=$(sha256sum "$APP/server.py" | cut -d' ' -f1)
SERVER_FINAL_SIZE=$(stat -c %s "$APP/server.py")
BOT_FINAL_SHA=$(sha256sum "$APP/bot.py" | cut -d' ' -f1)
BOT_FINAL_SIZE=$(stat -c %s "$APP/bot.py")

QUIZ_LIVE=no
grep -q "quiz_start" "$APP/server.py" && QUIZ_LIVE=yes
HEALTH_LIVE=bad
health_ok && HEALTH_LIVE=ok

echo "SERVER_OK sha=${SERVER_FINAL_SHA:0:16} size=$SERVER_FINAL_SIZE active=${STORAGE_STATE:-unknown} health=$HEALTH_LIVE quiz=$QUIZ_LIVE already=$SERVER_ALREADY"
if [ -n "$BOT_PID" ]; then
  echo "BOT_OK    sha=${BOT_FINAL_SHA:0:16} size=$BOT_FINAL_SIZE active=${BOT_STATE:-unknown} pid=$BOT_PID already=$BOT_ALREADY"
fi

RC=0
[ "$HEALTH_LIVE" = "ok" ] || { echo "SERVER_FAIL /health مش بيرد على 127.0.0.1:$PORT"; RC=1; }
[ "$QUIZ_LIVE" = "yes" ] || { echo "SERVER_FAIL باتش القعدة مش في الملف الشغال"; RC=1; }
[ -n "$BOT_PID" ] || { echo "BOT_FAIL مفيش عملية بوت شغالة على $APP/bot.py"; RC=1; }
[ "$STORAGE_STATE" = "active" ] || { echo "SERVER_FAIL $STORAGE_UNIT حالته $STORAGE_STATE"; RC=1; }

if [ "$RC" = "0" ]; then
  say "خلص: الاتنين شغالين. جرّب من بره: curl -fsS https://<tailnet>/health"
else
  say "خلص بمشكلة — شوف SERVER_FAIL / BOT_FAIL فوق"
fi
exit "$RC"
