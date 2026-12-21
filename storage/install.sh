#!/usr/bin/env bash
# تثبيت سيرفر تخزين متعلم على اللابتوب (Ubuntu) — سطر واحد:
#   curl -fsSL https://raw.githubusercontent.com/bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app/feature/mahami/storage/install.sh | bash
set -euo pipefail

BRANCH="feature/mahami"
RAW="https://raw.githubusercontent.com/bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app/${BRANCH}/storage"
U="${USER:-$(id -un)}"
H="${HOME}"
BASE="${H}/rafiq-server"
UNIT_SRC="${BASE}/mutaalim-storage.service"
UNIT_DST="/etc/systemd/system/mutaalim-storage.service"

echo "== تثبيت سيرفر تخزين متعلم =="
echo "المستخدم: ${U}"
echo "المسار:   ${BASE}"

echo "1/6 تجهيز المجلدات"
mkdir -p "${BASE}/data"

echo "2/6 تنزيل الملفات"
curl -fsSL "${RAW}/server.py" -o "${BASE}/server.py"
curl -fsSL "${RAW}/mutaalim-storage.service" -o "${UNIT_SRC}"
chmod +x "${BASE}/server.py"

echo "3/6 فك الحجب ومسح أي unit قديم"
sudo systemctl unmask mutaalim-storage 2>/dev/null || true
sudo systemctl stop mutaalim-storage 2>/dev/null || true
sudo rm -f "${UNIT_DST}"

echo "4/6 كتابة الـunit"
sed "s/USER/${U}/g" "${UNIT_SRC}" | sudo tee "${UNIT_DST}" >/dev/null
sudo systemctl daemon-reload

echo "5/6 تشغيل الخدمة"
sudo systemctl enable --now mutaalim-storage

echo "6/6 فحص"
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

echo "البيانات: ${BASE}/data"
echo "التوكن:   ${BASE}/token"
echo "DONE"
