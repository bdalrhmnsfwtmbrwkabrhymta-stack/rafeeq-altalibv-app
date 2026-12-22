#!/usr/bin/env bash
# تثبيت سيرفر متعلم على اللابتوب (Ubuntu) — سطر واحد:
#   curl -fsSL https://raw.githubusercontent.com/bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app/feature/mahami/storage/install.sh | bash
set -euo pipefail

BRANCH="feature/mahami"
RAW="https://raw.githubusercontent.com/bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app/${BRANCH}/storage"
U="${USER:-$(id -un)}"
H="${HOME}"
BASE="${H}/rafiq-server"
UNIT_SRC="${BASE}/mutaalim-storage.service"
UNIT_DST="/etc/systemd/system/mutaalim-storage.service"

echo "== تثبيت سيرفر متعلم (ملفات + شات) =="
echo "المستخدم: ${U}"
echo "المسار:   ${BASE}"

echo "1/8 تجهيز المجلدات"
mkdir -p "${BASE}/data"

echo "2/8 التأكد من python3 و sqlite3"
command -v python3 >/dev/null || { echo "python3 مش موجود"; exit 1; }
python3 -c 'import sqlite3' || { echo "مكتبة sqlite3 مش موجودة في python3"; exit 1; }
echo "python3: $(python3 -V 2>&1) — sqlite: $(python3 -c 'import sqlite3;print(sqlite3.sqlite_version)')"

echo "3/8 تنزيل الملفات"
curl -fsSL "${RAW}/server.py" -o "${BASE}/server.py"
curl -fsSL "${RAW}/push.py" -o "${BASE}/push.py"
curl -fsSL "${RAW}/setup-fcm.sh" -o "${BASE}/setup-fcm.sh"
curl -fsSL "${RAW}/deploy_rules.py" -o "${BASE}/deploy_rules.py"
curl -fsSL "https://raw.githubusercontent.com/bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app/${BRANCH}/firestore.rules" -o "${BASE}/firestore.rules"
curl -fsSL "${RAW}/mutaalim-storage.service" -o "${UNIT_SRC}"
chmod +x "${BASE}/server.py" "${BASE}/push.py" "${BASE}/setup-fcm.sh" "${BASE}/deploy_rules.py"

echo "4/8 فك الحجب ومسح أي unit قديم"
sudo systemctl unmask mutaalim-storage 2>/dev/null || true
sudo systemctl stop mutaalim-storage 2>/dev/null || true
sudo rm -f "${UNIT_DST}"

echo "5/8 كتابة الـunit"
sed "s/USER/${U}/g" "${UNIT_SRC}" | sudo tee "${UNIT_DST}" >/dev/null
sudo systemctl daemon-reload

echo "6/8 تشغيل الخدمة"
sudo systemctl enable --now mutaalim-storage

echo "7/8 فحص"
sleep 2
ACTIVE="$(systemctl is-active mutaalim-storage 2>/dev/null || true)"
HEALTH="$(curl -s --max-time 5 http://127.0.0.1:8088/health || true)"
echo "is-active: ${ACTIVE}"
echo "health:    ${HEALTH}"
if [ "${ACTIVE}" != "active" ] || [ -z "${HEALTH}" ]; then
  echo "--- آخر اللوج ---"
  sudo journalctl -u mutaalim-storage -n 30 --no-pager || true
  echo "FAILED"
  exit 1
fi

echo "8/8 فحص الشات (لازم يرد 401 من غير توكن)"
CHAT_CODE="$(curl -s -o /dev/null -w '%{http_code}' --max-time 5 'http://127.0.0.1:8088/msgs?room=test' || true)"
echo "GET /msgs: ${CHAT_CODE}"
if [ "${CHAT_CODE}" != "401" ]; then
  echo "--- آخر اللوج ---"
  sudo journalctl -u mutaalim-storage -n 30 --no-pager || true
  echo "FAILED"
  exit 1
fi

echo "البيانات:  ${BASE}/data"
echo "الشات:     ${BASE}/data/chat.db"
echo "التوكن:    ${BASE}/token"
echo "DONE"
