#!/usr/bin/env bash
# تثبيت سيرفر متعلم على اللابتوب (Ubuntu) — سطر واحد:
#   curl -fsSL https://raw.githubusercontent.com/bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app/feature/calls/storage/install.sh | bash
set -euo pipefail

BRANCH="${RAFIQ_BRANCH:-feature/calls}"
RAW="${RAFIQ_RAW:-https://raw.githubusercontent.com/bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app/${BRANCH}/storage}"
U="${USER:-$(id -un)}"
H="${HOME}"
CHECK_ONLY=0
if [ "${1:-}" = "--check" ]; then
  CHECK_ONLY=1
  H="$(mktemp -d)"
  echo "== وضع الفحص: هننزل كل الملفات في ${H} ونتأكد منهم من غير أي تثبيت =="
fi
BASE="${H}/rafiq-server"
UNIT_DIR="${UNIT_DIR:-/etc/systemd/system}"
UNIT_SRC="${BASE}/mutaalim-storage.service"
BACKUP_UNIT_SRC="${BASE}/mutaalim-storage-backup.service"
BACKUP_TIMER_SRC="${BASE}/mutaalim-storage-backup.timer"
SPEED_UNIT_SRC="${BASE}/mutaalim-storage-speedtest.service"
SPEED_TIMER_SRC="${BASE}/mutaalim-storage-speedtest.timer"
UNIT_DST="${UNIT_DIR}/mutaalim-storage.service"
BACKUP_UNIT_DST="${UNIT_DIR}/mutaalim-storage-backup.service"
BACKUP_TIMER_DST="${UNIT_DIR}/mutaalim-storage-backup.timer"
SPEED_UNIT_DST="${UNIT_DIR}/mutaalim-storage-speedtest.service"
SPEED_TIMER_DST="${UNIT_DIR}/mutaalim-storage-speedtest.timer"
PROJECT_ID="gen-lang-client-0819404609"
PROJECT_NUMBER="538453565193"
DATABASE_ID="ai-studio-android-rafeeqal-2a1cdf27-b344-4f10-b858-04c53610ba1d"

echo "== تثبيت سيرفر متعلم (ملفات + شات) =="
echo "المستخدم: ${U}"
echo "المسار:   ${BASE}"

echo "1/11 تجهيز المجلدات"
mkdir -p "${BASE}/data" "${BASE}/backups"

echo "2/11 التأكد من python3 و sqlite3"
command -v python3 >/dev/null || { echo "python3 مش موجود"; exit 1; }
python3 -c 'import sqlite3' || { echo "مكتبة sqlite3 مش موجودة في python3"; exit 1; }
echo "python3: $(python3 -V 2>&1) — sqlite: $(python3 -c 'import sqlite3;print(sqlite3.sqlite_version)')"

# تنزيل ملف واحد مع رسالة واضحة لو فشل (بدل ما السكربت يموت بـ404 مبهم)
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

echo "3/11 تنزيل الملفات من فرع ${BRANCH}"
FAILED=0
fetch "server.py" "${BASE}/server.py" 5000 || FAILED=1
fetch "mutaalim-storage.service" "${UNIT_SRC}" 100 || FAILED=1
fetch "mutaalim-storage-backup.service" "${BACKUP_UNIT_SRC}" 50 || FAILED=1
fetch "mutaalim-storage-backup.timer" "${BACKUP_TIMER_SRC}" 50 || FAILED=1
fetch "mutaalim-storage-speedtest.service" "${SPEED_UNIT_SRC}" 50 || FAILED=1
fetch "mutaalim-storage-speedtest.timer" "${SPEED_TIMER_SRC}" 50 || FAILED=1
fetch "calltest.py" "${BASE}/calltest.py" 1000 || FAILED=1
fetch "netcheck.py" "${BASE}/netcheck.py" 1000 || FAILED=1
fetch "test_isolation.py" "${BASE}/test_isolation.py" 3000 || FAILED=1
fetch "test_notify.py" "${BASE}/test_notify.py" 3000 || FAILED=1
fetch "ROUTER-PORTS.md" "${BASE}/ROUTER-PORTS.md" 200 || FAILED=1
if [ "${FAILED}" -ne 0 ]; then
  echo "تنزيل الملفات فشل — مش هكمّل عشان ما نسيبش تثبيت ناقص."
  echo "راجع إن الفرع ${BRANCH} فيه الملفات دي: ${RAW}/"
  exit 1
fi
chmod +x "${BASE}/server.py" "${BASE}/calltest.py" "${BASE}/netcheck.py" "${BASE}/test_isolation.py" "${BASE}/test_notify.py"

# تدقيق الملفات اللي نزلت
python3 -c 'import ast,sys; ast.parse(open(sys.argv[1],encoding="utf-8").read())' "${BASE}/server.py" \
  || { echo "server.py نزل بس مش سليم (مش بيتفسّر)"; exit 1; }
for unit in "${UNIT_SRC}" "${BACKUP_UNIT_SRC}" "${SPEED_UNIT_SRC}"; do
  grep -q '^\[Service\]' "${unit}" || { echo "الملف ${unit} مش unit سليم"; exit 1; }
done
for timer in "${BACKUP_TIMER_SRC}" "${SPEED_TIMER_SRC}"; do
  grep -q '^\[Timer\]' "${timer}" || { echo "الملف ${timer} مش timer سليم"; exit 1; }
done
echo "  كل الملفات نزلت وسليمة"
if [ "${CHECK_ONLY}" = "1" ]; then
  echo "== الفحص نجح: ${RAW} كله 200 والملفات سليمة =="
  rm -rf "${H}"
  exit 0
fi

echo "4/11 إعدادات (config.json) — مش بيتمسح لو موجود"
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

echo "5/11 فك الحجب ومسح أي unit قديم"
sudo systemctl unmask mutaalim-storage 2>/dev/null || true
sudo systemctl stop mutaalim-storage 2>/dev/null || true
sudo rm -f "${UNIT_DST}"

echo "6/11 كتابة الـunits"
sed "s/USER/${U}/g" "${UNIT_SRC}" | sudo tee "${UNIT_DST}" >/dev/null
sed "s/USER/${U}/g" "${BACKUP_UNIT_SRC}" | sudo tee "${BACKUP_UNIT_DST}" >/dev/null
sed "s/USER/${U}/g" "${BACKUP_TIMER_SRC}" | sudo tee "${BACKUP_TIMER_DST}" >/dev/null
sed "s/USER/${U}/g" "${SPEED_UNIT_SRC}" | sudo tee "${SPEED_UNIT_DST}" >/dev/null
sed "s/USER/${U}/g" "${SPEED_TIMER_SRC}" | sudo tee "${SPEED_TIMER_DST}" >/dev/null
sudo systemctl daemon-reload

echo "7/11 تشغيل الخدمة"
sudo systemctl enable --now mutaalim-storage

echo "8/11 فحص"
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

echo "9/11 فحص الشات (لازم يرد 401 من غير توكن)"
CHAT_CODE="$(curl -s -o /dev/null -w '%{http_code}' --max-time 5 'http://127.0.0.1:8088/msgs?room=test' || true)"
echo "GET /msgs: ${CHAT_CODE}"
if [ "${CHAT_CODE}" != "401" ]; then
  echo "--- آخر اللوج ---"
  sudo journalctl -u mutaalim-storage -n 30 --no-pager || true
  echo "FAILED"
  exit 1
fi

echo "10/11 النسخة الاحتياطية اليومية"
sudo systemctl enable --now mutaalim-storage-backup.timer
python3 "${BASE}/server.py" --backup || true
echo "المؤقت: $(systemctl is-active mutaalim-storage-backup.timer 2>/dev/null || true)"
systemctl list-timers mutaalim-storage-backup.timer --no-pager 2>/dev/null | head -3 || true

echo "11/11 قياس السرعة (النتيجة بتظهر في /health)"
sudo systemctl enable --now mutaalim-storage-speedtest.timer
python3 "${BASE}/server.py" --speedtest || true
echo "المؤقت: $(systemctl is-active mutaalim-storage-speedtest.timer 2>/dev/null || true)"

echo "بصمة server.py: $(sha256sum "${BASE}/server.py" | cut -c1-12)"
echo "البيانات:  ${BASE}/data"
echo "الشات:     ${BASE}/data/chat.db"
echo "النسخ:     ${BASE}/backups (آخر ٧)"
echo "الإعدادات: ${BASE}/config.json"
echo "التوكن:    ${BASE}/token"
echo "فحص مكالمة: python3 ${BASE}/calltest.py"
echo "بورتات الراوتر: ${BASE}/ROUTER-PORTS.md (أو python3 ${BASE}/netcheck.py)"
echo "DONE"
