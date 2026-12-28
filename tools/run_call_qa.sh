#!/usr/bin/env bash
# مكالمة حقيقية بين إيموليترين على نفس الـrunner.
# الإيموليتر الأول بيبقى شغال من android-emulator-runner، وبنقلع التاني
# من نفس الـAVD بـ-read-only على بورت 5556، وبعدين qa_call.py بيتعامل مع الاتنين.
set +e
AVD="${AVD_NAME:-qaavd}"
EMU="${ANDROID_SDK_ROOT:-$ANDROID_HOME}/emulator/emulator"
echo "AVD=$AVD EMU=$EMU"
adb devices
"$EMU" -avd "$AVD" -read-only -port 5556 -no-window -no-audio -no-boot-anim \
  -no-snapshot -gpu swiftshader_indirect -no-metrics > /tmp/emu2.log 2>&1 &
echo "second emulator pid=$!"
adb -s emulator-5556 wait-for-device
i=0
while [ $i -lt 120 ]; do
  b=$(adb -s emulator-5556 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')
  [ "$b" = "1" ] && break
  i=$((i+1))
  sleep 5
done
echo "boot wait loops=$i"
adb devices
python3 -u tools/qa_call.py --apk app/build/outputs/apk/store/app-store.apk --out qa-call > qa-call.log 2>&1
RC=$?
echo "===== CALL LOG (tail 160) ====="; tail -160 qa-call.log
echo "===== CALL REPORT ====="; cat qa-call/call_report.txt 2>/dev/null || echo "NO CALL REPORT"
echo "===== EMU2 LOG (tail 40) ====="; tail -40 /tmp/emu2.log
echo "===== END CALL (rc=$RC) ====="

# ---- شات الدفعة بين الجهازين: نص + صورة + صوت + ملف، ولقطات من شاشة B.
python3 -u tools/qa_chat.py --apk app/build/outputs/apk/store/app-store.apk --out qa-chat > qa-chat.log 2>&1
CHAT_RC=$?
echo "===== CHAT LOG (tail 140) ====="; tail -140 qa-chat.log
echo "===== CHAT REPORT ====="; cat qa-chat/chat_report.txt 2>/dev/null || echo "NO CHAT REPORT"
echo "===== END CHAT (rc=$CHAT_RC) ====="
if [ "$CHAT_RC" -ne 0 ]; then echo "::error::CHAT_TEST_FAILED — شات الدفعة بين الإيميوليترين خرج بكود $CHAT_RC"; fi
exit $RC
