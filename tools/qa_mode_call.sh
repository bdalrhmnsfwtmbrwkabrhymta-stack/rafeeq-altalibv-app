#!/bin/sh
# qa_mode_call.sh — بيختار سكربت الاختبار جوه رن الـemulator.
#
# ليه ملف لوحده: android-emulator-runner بينفّذ بلوك `script:` سطر سطر عن طريق
# `sh -c`، فأي `if` متعدد السطور بيدّي "Syntax error: end of file unexpected".
# كل المنطق هنا، والـworkflow بينادي سطر واحد.
set +e
MODE="${1:-call}"
APK="${2:-/tmp/app.apk}"
echo "===== qa_mode_call mode=$MODE apk=$APK ====="
adb devices
if [ "$MODE" = "room" ]; then
  timeout 1500 python3 -u tools/qa_room_call.py --apk "$APK" --out qa-room-call > qa-room-call.log 2>&1
  RC=$?
  echo "===== ROOM CALL LOG (rc=$RC) ====="
  tail -200 qa-room-call.log 2>/dev/null
  echo "===== ROOM CALL REPORT ====="
  cat qa-room-call/room_call_report.txt 2>/dev/null || echo "NO ROOM CALL REPORT"
  exit $RC
fi
timeout 1500 python3 -u tools/qa_call.py --apk "$APK" --out qa-call > qa-call.log 2>&1
RC=$?
echo "===== CALL LOG (rc=$RC) ====="
tail -200 qa-call.log 2>/dev/null
echo "===== CALL REPORT ====="
cat qa-call/call_report.txt 2>/dev/null || echo "NO CALL REPORT"
exit $RC
