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
BACKUP_UNIT_SRC="${BASE}/mutaalim-storage-backup.service"
BACKUP_TIMER_SRC="${BASE}/mutaalim-storage-backup.timer"
UNIT_DST="/etc/systemd/system/mutaalim-storage.service"
BACKUP_UNIT_DST="/etc/systemd/system/mutaalim-storage-backup.service"
BACKUP_TIMER_DST="/etc/systemd/system/mutaalim-storage-backup.timer"
PROJECT_ID="gen-lang-client-0819404609"
PROJECT_NUMBER="538453565193"
DATABASE_ID="ai-studio-android-rafeeqal-2a1cdf27-b344-4f10-b858-04c53610ba1d"

echo "== تثبيت سيرفر متعلم (ملفات + شات) =="
echo "المستخدم: ${U}"
echo "المسار:   ${BASE}"

echo "1/10 تجهيز المجلدات"
mkdir -p "${BASE}/data" "${BASE}/backups"

echo "2/10 التأكد من python3 و sqlite3"
command -v python3 >/dev/null || { echo "python3 مش موجود"; exit 1; }
python3 -c 'import sqlite3' || { echo "مكتبة sqlite3 مش موجودة في python3"; exit 1; }
echo "python3: $(python3 -V 2>&1) — sqlite: $(python3 -c 'import sqlite3;print(sqlite3.sqlite_version)')"

echo "3/10 تنزيل الملفات"
curl -fsSL "${RAW}/server.py" -o "${BASE}/server.py"
curl -fsSL "${RAW}/mutaalim-storage.service" -o "${UNIT_SRC}"
curl -fsSL "${RAW}/mutaalim-storage-backup.service" -o "${BACKUP_UNIT_SRC}"
curl -fsSL "${RAW}/mutaalim-storage-backup.timer" -o "${BACKUP_TIMER_SRC}"
chmod +x "${BASE}/server.py"

echo "4/10 إعدادات (config.json) — مش بيتمسح لو موجود"
if [ ! -f "${BASE}/config.json" ]; then
  cat > "${BASE}/config.json" <<JSON
{
  "auth_mode": "shared",
  "firebase_project_id": "${PROJECT_ID}",
  "firebase_project_number": "${PROJECT_NUMBER}",
  "firestore_database_id": "${DATABASE_ID}",
  "membership_check": false,
  "membership_cache_seconds": 60
}
JSON
  chmod 600 "${BASE}/config.json"
  echo "اتعمل config.json جديد (توكن مشترك، من غير Firebase)"
else
  # ملف قديم ناقص معرّف المشروع؟ نكمّله من غير ما نلمس أي إعداد تاني
  python3 - "${BASE}/config.json" "${PROJECT_ID}" "${PROJECT_NUMBER}" "${DATABASE_ID}" <<'CONFIGFIX'
import json, sys
path, project, number, database = sys.argv[1:5]
with open(path, encoding="utf-8") as handle:
    data = json.load(handle)
defaults = {
    "firebase_project_id": project,
    "firebase_project_number": number,
    "firestore_database_id": database,
}
changed = False
for key, value in defaults.items():
    if not data.get(key):
        data[key] = value
        changed = True
if changed:
    with open(path, "w", encoding="utf-8") as handle:
        json.dump(data, handle, ensure_ascii=False, indent=2)
    print("config.json اتكمّل بمعرّف المشروع")
else:
    print("config.json موجود وكامل — سيبه زي ما هو")
CONFIGFIX
fi

echo "5/10 فك الحجب ومسح أي unit قديم"
sudo systemctl unmask mutaalim-storage 2>/dev/null || true
sudo systemctl stop mutaalim-storage 2>/dev/null || true
sudo rm -f "${UNIT_DST}"

echo "6/10 كتابة الـunits"
sed "s/USER/${U}/g" "${UNIT_SRC}" | sudo tee "${UNIT_DST}" >/dev/null
sed "s/USER/${U}/g" "${BACKUP_UNIT_SRC}" | sudo tee "${BACKUP_UNIT_DST}" >/dev/null
sed "s/USER/${U}/g" "${BACKUP_TIMER_SRC}" | sudo tee "${BACKUP_TIMER_DST}" >/dev/null
sudo systemctl daemon-reload

echo "7/10 تشغيل الخدمة"
sudo systemctl enable --now mutaalim-storage

echo "8/10 فحص"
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

echo "9/10 فحص الشات (لازم يرد 401 من غير توكن)"
CHAT_CODE="$(curl -s -o /dev/null -w '%{http_code}' --max-time 5 'http://127.0.0.1:8088/msgs?room=test' || true)"
echo "GET /msgs: ${CHAT_CODE}"
if [ "${CHAT_CODE}" != "401" ]; then
  echo "--- آخر اللوج ---"
  sudo journalctl -u mutaalim-storage -n 30 --no-pager || true
  echo "FAILED"
  exit 1
fi

echo "10/10 النسخة الاحتياطية اليومية"
sudo systemctl enable --now mutaalim-storage-backup.timer
python3 "${BASE}/server.py" --backup || true
echo "المؤقت: $(systemctl is-active mutaalim-storage-backup.timer 2>/dev/null || true)"
systemctl list-timers mutaalim-storage-backup.timer --no-pager 2>/dev/null | head -3 || true

echo "البيانات:  ${BASE}/data"
echo "الشات:     ${BASE}/data/chat.db"
echo "النسخ:     ${BASE}/backups (آخر ٧)"
echo "الإعدادات: ${BASE}/config.json"
echo "التوكن:    ${BASE}/token"
echo "DONE"
