#!/usr/bin/env bash
# تجهيز مفتاح التنبيهات (FCM) على اللابتوب — أمر واحد بس.
#   bash ~/rafiq-server/setup-fcm.sh
# بيلاقي أحدث ملف مفتاح نزّلته من Firebase Console، يحطه في مكانه، يفحصه فحص حقيقي،
# ويعيد تشغيل الخدمة. مابيطلبش أي إذن إضافي ومابيطبعش أي سر.
set -uo pipefail

DIR="$HOME/rafiq-server"
DEST="$DIR/fcm-service-account.json"
URL="https://console.firebase.google.com/project/gen-lang-client-0819404609/settings/serviceaccounts/adminsdk"

mkdir -p "$DIR"

find_key() {
  ls -t "$HOME"/Downloads/*firebase-adminsdk*.json \
        "$HOME"/Downloads/*gen-lang-client*.json 2>/dev/null | head -1
}

KEY="$(find_key || true)"
if [ -z "${KEY:-}" ]; then
  echo "مفيش ملف مفتاح في مجلد التنزيلات."
  echo "افتح اللينك ده من المتصفح على اللابتوب:"
  echo "  $URL"
  echo "واضغط الزرار «Generate new private key»، وبعد كده شغّل الأمر ده تاني:"
  echo "  bash $DIR/setup-fcm.sh"
  exit 1
fi

install -m 600 "$KEY" "$DEST" || { echo "مش قادر أحفظ المفتاح في $DEST"; exit 1; }
echo "المفتاح اتحفظ: $DEST (صلاحيات 600)"

if ! command -v python3 >/dev/null 2>&1; then
  echo "python3 مش موجود على اللابتوب — نزّله (sudo apt install python3) وشغّل الأمر تاني."
  exit 1
fi

cd "$DIR" || exit 1
if python3 push.py --selftest; then
  echo "الفحص نجح."
else
  echo "الفحص فشل — شوف الرسالة اللي فوق (غالبًا المفتاح لمشروع تاني أو النت واقف)."
  exit 1
fi

if systemctl restart mutaalim-storage 2>/dev/null; then
  echo "الخدمة اتعادت."
elif sudo -n systemctl restart mutaalim-storage 2>/dev/null; then
  echo "الخدمة اتعادت."
else
  echo "ملاحظة: مقدرتش أعيد تشغيل الخدمة لوحدي. شغّل: sudo systemctl restart mutaalim-storage"
fi

echo "تمام ✅ التنبيهات جاهزة."
