#!/bin/sh
# qa_mode.sh — بيتنادى من خطوة الإيموليتور في rooms-walk.yml.
#
# السبب: android-emulator-runner بينفّذ سكربت الـemulator **سطر سطر** بـ`sh -c`،
# فأي if/for متعدد السطور بيفشل بـ«Syntax error: end of file unexpected».
# فكل المنطق هنا في ملف واحد، والوركفلو بينادي سطر واحد بس.
#
#   sh tools/qa_mode.sh rooms   → المشي على القاعات بلقطات
#   sh tools/qa_mode.sh feed    → بوست واحد بصورة في «أفكار متعلم»
MODE="${1:-rooms}"
set +e

adb wait-for-device
adb devices

if [ "$MODE" = "feed" ]; then
  # صورة في معرض الإيموليتور. الـbroadcast بتاع MEDIA_SCANNER مش شغال على API 30+،
  # فبنفهرسها بـcontent insert مباشرة في MediaStore.
  adb push app/src/main/assets/qaada_character.png /sdcard/Pictures/qa_pick.png
  adb shell content insert --uri content://media/external/images/media --bind _data:s:/sdcard/Pictures/qa_pick.png --bind mime_type:s:image/png
  echo "===== MEDIASTORE ====="
  adb shell content query --uri content://media/external/images/media | head -5
  timeout 900 python3 -u tools/qa_feed_post.py --apk app/build/outputs/apk/store/app-store.apk --out qa-feed > qa-feed.log 2>&1
  RC=$?
  echo "===== FEED LOG (rc=$RC) ====="
  tail -180 qa-feed.log 2>/dev/null
  echo "===== FEED REPORT ====="
  cat qa-feed/feed_report.txt 2>/dev/null || echo "NO FEED REPORT"
else
  timeout 1500 python3 -u tools/qa_rooms_walk.py --apk app/build/outputs/apk/store/app-store.apk --out qa-rooms > qa-rooms.log 2>&1
  RC=$?
  echo "===== ROOMS LOG (rc=$RC) ====="
  tail -160 qa-rooms.log 2>/dev/null
  echo "===== ROOMS REPORT ====="
  cat qa-rooms/rooms_report.txt 2>/dev/null || echo "NO REPORT"
fi

exit 0
