#!/usr/bin/env bash
# تثبيت بوت متعلم (تليجرام) على اللابتوب — سطر واحد:
#   curl -fsSL https://raw.githubusercontent.com/bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app/feature/calls/storage/install-bot.sh | bash
#
# محتاج توكن البوت من BotFather. لو مش موجود في ~/rafiq-server/telegram.token
# السكربت هيطلبه منك من غير ما يظهر على الشاشة. تقدر كمان تمرره من غير سؤال:
#   curl -fsSL .../install-bot.sh -o /tmp/ib.sh && MUTAALIM_BOT_TOKEN='123:ABC' bash /tmp/ib.sh
set -euo pipefail

BRANCH="feature/calls"
RAW="https://raw.githubusercontent.com/bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app/${BRANCH}/storage"
U="${USER:-$(id -un)}"
BASE="${HOME}/rafiq-server"
UNIT_SRC="${BASE}/mutaalim-bot.service"
UNIT_DST="/etc/systemd/system/mutaalim-bot.service"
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

echo "3/8 تنزيل ملفات البوت"
curl -fsSL "${RAW}/bot.py" -o "${BASE}/bot.py"
curl -fsSL "${RAW}/mutaalim-bot.service" -o "${UNIT_SRC}"
for name in alkahf ayat_alkursi muawwidhat; do
  curl -fsSL "${RAW}/content/${name}.txt" -o "${BASE}/content/${name}.txt"
done
curl -fsSL "${RAW}/assets/sura18.pdf" -o "${BASE}/assets/sura18.pdf"
chmod +x "${BASE}/bot.py"
echo "bot.py: $(wc -l < "${BASE}/bot.py") سطر"
echo "الكهف:  $(grep -c '﴿' "${BASE}/content/alkahf.txt") آية نص + PDF $(du -h "${BASE}/assets/sura18.pdf" | cut -f1)"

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
