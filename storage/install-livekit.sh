#!/usr/bin/env bash
# تثبيت LiveKit على لابتوب المستخدم — أمر واحد:
#   curl -fsSL https://raw.githubusercontent.com/bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app/feature/calls/storage/install-livekit.sh | bash
set -euo pipefail

VERSION="1.14.1"
RAW="https://raw.githubusercontent.com/bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app/feature/calls/storage"
U="${USER:-$(id -un)}"
BASE="${HOME}/rafiq-server"
BIN="${BASE}/livekit-server"
CFG="${BASE}/livekit.yaml"
TPL="${BASE}/livekit.yaml.tpl"
KEYS="${BASE}/livekit-keys"
UNIT="/etc/systemd/system/mutaalim-livekit.service"

echo "== تثبيت LiveKit ${VERSION} =="
mkdir -p "${BASE}"

if [ -x "${BIN}" ]; then
  echo "1/5 الملف التنفيذي موجود — تخطي التنزيل"
else
  echo "1/5 تنزيل LiveKit (~٢١ ميجا)"
  TMP="$(mktemp -d)"
  curl -fsSL "https://github.com/livekit/livekit/releases/download/v${VERSION}/livekit_${VERSION}_linux_amd64.tar.gz" -o "${TMP}/lk.tar.gz"
  tar xzf "${TMP}/lk.tar.gz" -C "${TMP}"
  install -m 755 "${TMP}/livekit-server" "${BIN}"
  rm -rf "${TMP}"
fi
echo "الإصدار: $("${BIN}" --version)"

echo "2/5 مفاتيح API"
if [ -f "${KEYS}" ]; then
  echo "المفاتيح موجودة — سيبتها زي ما هي"
else
  umask 077
  printf 'API_KEY=API%s\nAPI_SECRET=%s\n' \
    "$(head -c 6 /dev/urandom | od -An -tx1 | tr -d ' \n')" \
    "$(head -c 32 /dev/urandom | od -An -tx1 | tr -d ' \n')" > "${KEYS}"
  echo "اتولّدت مفاتيح جديدة (مش بتتطبع)"
fi
# shellcheck disable=SC1090
. "${KEYS}"

# IP البيت من بره — عشان السيرفر يبني عنوان الغرف ws://IP:7880 من غير إعداد يدوي
PUBLIC_IP="$(curl -fsS --max-time 8 https://api.ipify.org 2>/dev/null || true)"
if [ -n "${PUBLIC_IP}" ]; then
  grep -v '^PUBLIC_IP=' "${KEYS}" > "${KEYS}.tmp" 2>/dev/null || true
  printf 'PUBLIC_IP=%s\n' "${PUBLIC_IP}" >> "${KEYS}.tmp"
  mv "${KEYS}.tmp" "${KEYS}"
  chmod 600 "${KEYS}"
  echo "IP العام: ${PUBLIC_IP}"
else
  echo "تحذير: مقدرتش أعرف الـIP العام — السيرفر محتاج livekit_public_url في config.json"
fi

echo "3/5 ملف الإعدادات"
curl -fsSL "${RAW}/livekit.yaml" -o "${TPL}"
sed -e "s/__API_KEY__/${API_KEY}/" -e "s/__API_SECRET__/${API_SECRET}/" "${TPL}" > "${CFG}"
chmod 600 "${CFG}"

echo "4/5 خدمة systemd"
sudo systemctl stop mutaalim-livekit 2>/dev/null || true
sudo tee "${UNIT}" >/dev/null <<UNITEOF
[Unit]
Description=Mutaalim LiveKit (SFU — مكالمات جماعية)
After=network-online.target
Wants=network-online.target

[Service]
Type=simple
User=${U}
Group=${U}
WorkingDirectory=${BASE}
ExecStart=${BIN} --config ${CFG}
Restart=always
RestartSec=3
MemoryMax=512M
Nice=5

[Install]
WantedBy=multi-user.target
UNITEOF
sudo systemctl daemon-reload
sudo systemctl enable --now mutaalim-livekit

echo "5/5 فحص"
sleep 3
echo "is-active: $(systemctl is-active mutaalim-livekit 2>/dev/null || true)"
curl -s -o /dev/null -w 'http: %{http_code}\n' --max-time 5 http://127.0.0.1:7880/ || true
(systemctl is-active mutaalim-livekit >/dev/null 2>&1) || sudo journalctl -u mutaalim-livekit -n 20 --no-pager || true

echo "الملفات: ${BIN} — ${CFG} — ${KEYS} (المفاتيح مش بتتطبع)"
echo "البورتات المطلوبة في الراوتر: 7880/tcp (signaling) + 7881/tcp (احتياطي) + 50000-50100/udp (الصوت)"
echo "DONE"
