#!/usr/bin/env bash
# اختبار شات الدفعة بين إميوليترين — كله في عملية واحدة، وكل انتظار له حد.
set +e
AVD="${AVD_NAME:-qaavd}"
EMU="${ANDROID_SDK_ROOT:-$ANDROID_HOME}/emulator/emulator"
echo "AVD=$AVD EMU=$EMU"
echo "--- AVDs المتاحة:"; "$EMU" -list-avds 2>&1 | head -10
AVDS=$("$EMU" -list-avds 2>/dev/null)
if ! printf '%s\n' "$AVDS" | grep -qx "$AVD"; then
  FIRST=$(printf '%s\n' "$AVDS" | head -1)
  echo "AVD $AVD مش موجود — هستخدم $FIRST"
  AVD="$FIRST"
fi
adb devices
"$EMU" -avd "$AVD" -read-only -port 5556 -no-window -no-audio -no-boot-anim \
  -no-snapshot -gpu swiftshader_indirect -no-metrics > /tmp/emu2.log 2>&1 &
echo "emu2 pid=$!"
timeout 240 adb -s emulator-5556 wait-for-device
if [ $? -ne 0 ]; then
  echo "===== EMU2 ما قلعش — آخر اللوج ====="; tail -40 /tmp/emu2.log
  echo "===== END CHAT (rc=3) ====="
  exit 3
fi
i=0
while [ $i -lt 90 ]; do
  b=$(adb -s emulator-5556 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')
  [ "$b" = "1" ] && break
  i=$((i+1)); sleep 5
done
echo "boot wait loops=$i"
adb devices
timeout 900 python3 -u tools/qa_chat.py --apk app/build/outputs/apk/store/app-store.apk --out qa-chat > qa-chat.log 2>&1
RC=$?
echo "===== CHAT LOG (tail 160) ====="; tail -160 qa-chat.log
echo "===== CHAT REPORT ====="; cat qa-chat/chat_report.txt 2>/dev/null || echo "NO CHAT REPORT"
echo "===== EMU2 LOG (tail 30) ====="; tail -30 /tmp/emu2.log
echo "===== END CHAT (rc=$RC) ====="
exit $RC
