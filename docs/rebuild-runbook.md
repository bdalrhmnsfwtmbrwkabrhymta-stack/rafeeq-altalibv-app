# دليل استعادة بيئة البناء (بعد أي إعادة ضبط للجهاز)

الجهاز اللي بيتبني عليه بيتصفّر من غير سابق إنذار: مجلد التنزيلات و`/tmp` والبيت بيرجعوا فاضيين.
اللي بيتصفّر: النسخة المحلية من الريبو، الـJDK، الـAndroid SDK، أي ملفات نزلت، وأي سجلّات.
اللي بيفضل: كل حاجة اتعملت push على الـremote، والـvault.

## حدود الجهاز (متقاسة، مش تقديرات)

- ذاكرة 1.9 جيجا، نواتين، مفيش swap.
- محاولة بناء المشروع بتتقتل من الـOOM killer عند 1.75 جيجا.
- بهيب 1 جيجا البناء مابيتقتلش بس مابيخلصش جوه حد الأمر الواحد.
- العمليات اللي بتتسيّر في الخلفية بتتقتل أول ما الأمر يرجّع.

الخلاصة: الجهاز ده **مش** بيبني المشروع. البناء لازم ييجي من CI أو من جهاز أكبر.

## الاستعادة في تلات أوامر

```bash
# 1) التوكن من الـvault لملف خاص، من غير ما القيمة تظهر في أي مخرجات
tools vault write-file --name "GitHub token rafeeq-altalibv-app (push)" --key password --return-channel whatsapp

# 2) clone بالتوكن من غير ما يتحط في الـURL أو في .git/config
VF=/home/sandbox/.vault/github-token-rafeeq-altalibv-app-push-e8a46b/password
printf '#!/bin/sh\ncat %s\n' "$VF" > /tmp/ap.sh && chmod 700 /tmp/ap.sh
GIT_ASKPASS=/tmp/ap.sh GIT_TERMINAL_PROMPT=0 git clone https://x-access-token@github.com/bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app.git /downloads/rafeeq-repo
rm -f /tmp/ap.sh

# 3) الـtoolchain (حوالي 90 ثانية على الجهاز ده)
curl -sL -o /tmp/jdk17.tar.gz "https://api.adoptium.net/v3/binary/latest/17/ga/linux/x64/jdk/hotspot/normal/eclipse"
mkdir -p /tmp/jdk && tar xzf /tmp/jdk17.tar.gz -C /tmp/jdk --strip-components=1
curl -sL -o /tmp/cmdtools.zip "https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip"
mkdir -p ~/android-sdk/cmdline-tools && cd ~/android-sdk/cmdline-tools && rm -rf latest tmp && mkdir tmp && cd tmp
unzip -q /tmp/cmdtools.zip && mv cmdline-tools ../latest
export JAVA_HOME=/tmp/jdk
yes | ~/android-sdk/cmdline-tools/latest/bin/sdkmanager --sdk_root=$HOME/android-sdk --licenses > /dev/null
~/android-sdk/cmdline-tools/latest/bin/sdkmanager --sdk_root=$HOME/android-sdk "platform-tools" "platforms;android-36" "build-tools;36.0.0"
```

## لو حاولت البناء على الجهاز ده رغم كل حاجة

```bash
cd /downloads/rafeeq-repo
export JAVA_HOME=/tmp/jdk ANDROID_HOME=$HOME/android-sdk ANDROID_SDK_ROOT=$HOME/android-sdk
echo "sdk.dir=$ANDROID_HOME" > local.properties   # مستثنى في .gitignore
bash ./gradlew :app:compileDebugKotlin --no-daemon --max-workers=1 \
  -Dorg.gradle.jvmargs="-Xmx1024m -XX:MaxMetaspaceSize=384m" \
  -Dkotlin.compiler.execution.strategy=in-process -Dorg.gradle.parallel=false
```

ده بيمنع القتل لكنه ما بيخلصش. متضيّعش وقت في تظبيط الأرقام: المشكلة ذاكرة مش إعدادات.

## اللي بيتحقق منه في CI

- الـworkflow `.github/workflows/build-apk.yml` هو مسار البناء الوحيد الحالي.
- الـcanary بيبعت حكمه كـrelease asset باسم `canary-<run>-<attempt>`، فغياب الـtag معناه إن الـjob ما اشتغلش.
- آخر أثر ناجح معروف: `splash-shots-30-178-1` الساعة 11:32 UTC يوم 10 ديسمبر 2026.
