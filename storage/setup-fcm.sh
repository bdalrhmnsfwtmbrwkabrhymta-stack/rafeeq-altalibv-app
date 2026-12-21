#!/usr/bin/env bash
# تجهيز مفتاح التنبيهات (FCM) على اللابتوب.
# الخطوة اللي عليك: افتح Firebase console → Project settings → Service accounts
# → Generate new private key (بيتنزّل في Downloads)، وبعدها شغّل السكربت ده.
set -euo pipefail
DIR="$HOME/rafiq-server"
mkdir -p "$DIR"
NEWEST=$(ls -t "$HOME"/Downloads/*firebase-adminsdk*.json "$HOME"/Downloads/*gen-lang-client*.json 2>/dev/null | head -1 || true)
if [ -z "${NEWEST:-}" ]; then
  echo "مفيش ملف مفتاح في Downloads."
  echo "افتح: https://console.firebase.google.com/project/gen-lang-client-0819404609/settings/serviceaccounts/adminsdk"
  echo "واضغط Generate new private key، وبعدين شغّل السكربت ده تاني."
  exit 1
fi
install -m 600 "$NEWEST" "$DIR/fcm-service-account.json"
echo "المفتاح اتحفظ في $DIR/fcm-service-account.json (صلاحيات 600)"
cd "$DIR" && python3 push.py --selftest
systemctl --user restart mutaalim-storage 2>/dev/null || sudo systemctl restart mutaalim-storage 2>/dev/null || true
echo "تمام. جرّب: python3 $DIR/push.py --title 'تجربة' --body 'التنبيهات شغالة'"
