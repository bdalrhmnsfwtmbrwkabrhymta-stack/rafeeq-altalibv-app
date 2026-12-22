#!/usr/bin/env bash
# تثبيت بوت متعلم (تليجرام) على اللابتوب — سطر واحد:
#   curl -fsSL https://raw.githubusercontent.com/bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app/feature/calls/storage/install-bot.sh | bash
#
# محتاج توكن البوت من BotFather. لو مش موجود في ~/rafiq-server/telegram.token
# السكربت هيطلبه منك من غير ما يظهر على الشاشة. تقدر كمان تمرره من غير سؤال:
#   curl -fsSL .../install-bot.sh -o /tmp/ib.sh && MUTAALIM_BOT_TOKEN='123:ABC' bash /tmp/ib.sh
set -euo pipefail

BRANCH="${RAFIQ_BRANCH:-feature/calls}"
RAW="${RAFIQ_RAW:-https://raw.githubusercontent.com/bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app/${BRANCH}/storage}"
U="${USER:-$(id -un)}"
CHECK_ONLY=0
if [ "${1:-}" = "--check" ]; then
  CHECK_ONLY=1
  HOME="$(mktemp -d)"
  echo "== وضع الفحص: هننزل كل الملفات في ${HOME} ونتأكد منهم من غير أي تثبيت =="
fi
BASE="${HOME}/rafiq-server"
UNIT_SRC="${BASE}/mutaalim-bot.service"
UNIT_DIR="${UNIT_DIR:-/etc/systemd/system}"
UNIT_DST="${UNIT_DIR}/mutaalim-bot.service"
TOKEN_FILE="${BASE}/telegram.token"

echo "== تثبيت بوت متعلم =="
echo "المستخدم: ${U}"
echo "المسار:   ${BASE}"

echo "1/8 تجهيز المجلدات"
mkdir -p "${BASE}/content" "${BASE}/assets"

echo "2/8 التأكد من python3"
command -v python3 >/dev/null || { echo "python3 مش موجود"; exit 1; }
python3 -c 'import sqlite3, urllib.request' || { echo "مكتبات python3 الناقصة"; exit 1; }
echo "python3: $(python3 -V 2>&1)"

fetch() {
  local rel="$1" dest="$2" min="${3:-1}" code size
  code="$(curl -sSL -w '%{http_code}' --retry 2 --retry-delay 2 -o "${dest}" "${RAW}/${rel}" 2>/dev/null || echo 000)"
  if [ "${code}" != "200" ]; then
    echo "  ✗ ${rel} → HTTP ${code}"
    echo "    الرابط: ${RAW}/${rel}"
    return 1
  fi
  size="$(wc -c < "${dest}" | tr -d ' ')"
  if [ "${size}" -lt "${min}" ]; then
    echo "  ✗ ${rel} → الملف نزل فاضي (${size} بايت)"
    return 1
  fi
  echo "  ✓ ${rel} (${size} بايت)"
}

echo "3/8 تنزيل ملفات البوت من فرع ${BRANCH}"
FAILED=0
fetch "bot.py" "${BASE}/bot.py" 10000 || FAILED=1
fetch "mutaalim-bot.service" "${UNIT_SRC}" 100 || FAILED=1
for name in alkahf ayat_alkursi muawwidhat; do
  fetch "content/${name}.txt" "${BASE}/content/${name}.txt" 100 || FAILED=1
done
fetch "assets/sura18.pdf" "${BASE}/assets/sura18.pdf" 100000 || FAILED=1
if [ "${FAILED}" -ne 0 ]; then
  echo "تنزيل الملفات فشل — مش هكمّل."
  echo "راجع إن الفرع ${BRANCH} فيه الملفات دي: ${RAW}/"
  exit 1
fi
chmod +x "${BASE}/bot.py"
python3 -c 'import ast,sys; ast.parse(open(sys.argv[1],encoding="utf-8").read())' "${BASE}/bot.py" \
  || { echo "bot.py نزل بس مش سليم (مش بيتفسّر)"; exit 1; }
grep -q '^\[Service\]' "${UNIT_SRC}" || { echo "mutaalim-bot.service مش unit سليم"; exit 1; }
head -c 4 "${BASE}/assets/sura18.pdf" | grep -q '%PDF' || { echo "sura18.pdf مش PDF سليم"; exit 1; }
echo "bot.py: $(wc -l < "${BASE}/bot.py") سطر"
echo "الكهف:  $(grep -c '﴿' "${BASE}/content/alkahf.txt") آية نص + PDF $(du -h "${BASE}/assets/sura18.pdf" | cut -f1)"
if [ "${CHECK_ONLY}" = "1" ]; then
  echo "== الفحص نجح: ${RAW} كله 200 والملفات سليمة =="
  rm -rf "${HOME}"
  exit 0
fi

echo "4/8 توكن البوت"
if [ -n "${MUTAALIM_BOT_TOKEN:-}" ]; then
  printf '%s' "${MUTAALIM_BOT_TOKEN}" > "${TOKEN_FILE}"
  echo "التوكن اتاخد من MUTAALIM_BOT_TOKEN"
elif [ -s "${TOKEN_FILE}" ]; then
  echo "التوكن موجود بالفعل في ${TOKEN_FILE} — سيبه زي ما هو"
else
  if [ -r /dev/tty ]; then
    echo "الصق توكن البوت من BotFather وبعدين Enter (مش هيظهر على الشاشة):"
    read -rsp "> " TOK </dev/tty
    echo
    if [ -z "${TOK}" ]; then echo "مفيش توكن — وقفت."; exit 1; fi
    printf '%s' "${TOK}" > "${TOKEN_FILE}"
  else
    echo "مش قادر أقرأ من الشاشة. اعمل الملف بنفسك:"
    echo "  printf '%s' 'التوكن' > ${TOKEN_FILE} && chmod 600 ${TOKEN_FILE}"
    exit 1
  fi
fi
chmod 600 "${TOKEN_FILE}"

echo "5/8 فحص التوكن مع تليجرام (getMe)"
python3 - "${TOKEN_FILE}" <<'GETME'
import json, sys, urllib.request
token = open(sys.argv[1], encoding="utf-8").read().strip()
try:
    with urllib.request.urlopen("https://api.telegram.org/bot%s/getMe" % token, timeout=15) as response:
        data = json.load(response)
except Exception as error:
    print("getMe فشل: %s" % error)
    sys.exit(1)
if not data.get("ok"):
    print("getMe رجّع ok=false: %s" % data.get("description"))
    sys.exit(1)
bot = data["result"]
print("البوت: @%s — الاسم: %s" % (bot.get("username"), bot.get("first_name")))
GETME

echo "6/8 فحص المنطقة الزمنية (التذكيرات بتوقيت القاهرة)"
echo "توقيت النظام: $(timedatectl show -p Timezone --value 2>/dev/null || echo 'مش معروف')"
echo "ساعة النظام:  $(date '+%Y-%m-%d %H:%M %Z')"
python3 - <<'TZCHECK'
from datetime import datetime, timezone
try:
    from zoneinfo import ZoneInfo
    cairo = datetime.now(ZoneInfo("Africa/Cairo"))
    print("ساعة القاهرة عند البوت: %s (%s)" % (cairo.strftime("%Y-%m-%d %H:%M"), cairo.tzname()))
    print("فرق القاهرة عن UTC: %s" % (cairo.utcoffset()))
except Exception as error:
    print("zoneinfo مش شغال: %s — البوت هيستخدم توقيت النظام" % error)
TZCHECK

echo "7/8 تشغيل الخدمة"
if [ ! -s "${BASE}/internal.secret" ]; then
  echo "تنبيه: ${BASE}/internal.secret مش موجود — البوت مش هيعرف يقرا الجدول."
  echo "        شغّل install.sh بتاع السيرفر الأول (بيعمل الملف ده)."
fi
sudo systemctl unmask mutaalim-bot 2>/dev/null || true
sudo systemctl stop mutaalim-bot 2>/dev/null || true
sed "s/USER/${U}/g" "${UNIT_SRC}" | sudo tee "${UNIT_DST}" >/dev/null
sudo systemctl daemon-reload
sudo systemctl enable --now mutaalim-bot

echo "8/8 فحص"
sleep 3
ACTIVE="$(systemctl is-active mutaalim-bot 2>/dev/null || true)"
echo "is-active: ${ACTIVE}"
if [ "${ACTIVE}" != "active" ]; then
  echo "--- آخر اللوج ---"
  sudo journalctl -u mutaalim-bot -n 30 --no-pager || true
  echo "FAILED"
  exit 1
fi
echo "--- آخر اللوج ---"
sudo journalctl -u mutaalim-bot -n 8 --no-pager || true

echo
echo "البوت شغال. افتح تليجرام وابعت /start لـ @motaaalim_helper_bot."
echo "ملفات:  ${BASE}/bot.py  ${BASE}/bot.db  ${BASE}/content/  ${BASE}/assets/  ${BASE}/bot.log"
echo "أوامر:  sudo systemctl restart mutaalim-bot   |   sudo journalctl -u mutaalim-bot -f"
