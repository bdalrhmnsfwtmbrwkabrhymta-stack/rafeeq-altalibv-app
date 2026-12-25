# تغييرات الكود اللازمة لنسخة المتجر — أمر شغل لخليفة

الملف ده قايمة تنفيذية مرتبة. كل بند فيه: الملف، والتغيير بالظبط، وإزاي نتحقق إنه اشتغل.
الملفات الجاهزة موجودة في نفس الشجرة اللي معايا (`repo-files/`)، وأي بند مكتوب «spec» معناه
شغل كود جديد محتاج كومبايل واختبار من اللي عنده حلقة البناء.

**قاعدة حاكمة:** كل حاجة خاصة بالمتجر تتحط في **build type اسمه `store`**، مش product flavor.
السبب: إضافة flavor بتغيّر أسماء مهام Gradle كلها (`assembleDebug` تبقى `assembleDistDebug`)
ودي هتكسر كل الـworkflows الحالية. الـbuild type بتضيف مهمة جديدة (`bundleStore`) من غير ما تلمس القديم.

---

## ٠) ملاحظة تصحيحية على تقريري الأول

قلت إن `app/google-services.json` فيه عدم تطابق في اسم الحزمة. **ده كان غلط.**
الملف فيه **اثنين** client: `...chvazy` و`...tlzqbp`، والتاني هو اسم الحزمة الفعلي، وفيه
OAuth client خاص بيه (`certificate_hash` بيبدأ بـ`6fc03b67…`). يعني إعداد Firebase سليم.
اللي **فعلاً** مطلوب: إضافة بصمة شهادة **توقيع جوجل** (Play App Signing) لنفس الـOAuth client
بعد أول رفع، وإلا تسجيل الدخول بجوجل هيفشل لمستخدمين المتجر (بند ٥ تحت).

---

## ١) build type للـمتجر — `app/build.gradle.kts`

**أ) في `defaultConfig` (جوه `android { }`)، بعد `buildConfigField("String", "BATCH_BACKEND", …)`:**

```kotlin
    buildConfigField("boolean", "STORE_BUILD", "false")
```

**ب) في `buildTypes { }`، بعد بلوك `release { … }`:**

```kotlin
    // نسخة المتجر: نفس نسخة الإصدار، بس بمكوّنات وأذونات مسموحة على Google Play.
    create("store") {
      initWith(getByName("release"))
      buildConfigField("boolean", "STORE_BUILD", "true")
      matchingFallbacks += listOf("release")
      signingConfig = signingConfigs.getByName("release")
    }
```

**ج) النتيجة:** مهام جديدة `assembleStore` و`bundleStore` (المخرج في `app/build/outputs/bundle/store/`)، والقديم زي ما هو.

**التحقق:** `gradle :app:assembleDebug` و`gradle :app:assembleRelease` لسه بيشتغلوا،
و`gradle :app:bundleStore` بيطلع `.aab`.

---

## ٢) المانيفست — جاهز في `app/src/store/AndroidManifest.xml`

الملف مكتوب بالفعل ومحتواه: شيل `USE_EXACT_ALARM`، `SYSTEM_ALERT_WINDOW`، `PACKAGE_USAGE_STATS`،
`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`، وشيل `<receiver .domain.pomodoro.StrictFocusDeviceAdminReceiver>`،
وشيل `<meta-data com.google.android.gms.ads.APPLICATION_ID>`.

**مطلوب معاه في الكود (وإلا الشاشات هتفشل بصمت):**

1. `app/src/main/java/com/example/domain/pomodoro/` — أي مكان بيفتح `ACTION_ADD_DEVICE_ADMIN`
   أو بيعمل `dpm.setComponentEnabledSetting` يتحاط جوه:
   ```kotlin
   if (!BuildConfig.STORE_BUILD) { /* الكود القديم زي ما هو */ }
   ```
   وفي نسخة المتجر يظهر بدالها سطر: «منع إلغاء التثبيت متاح في نسخة التحميل المباشر بس».
2. أي طلب لـ`Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` يتحول في نسخة المتجر لـ
   `Settings.ACTION_APPLICATION_DETAILS_SETTINGS` (فتح صفحة التطبيق) بدل الطلب المباشر.
3. `Settings.canDrawOverlays` / `AppOpsManager` — لو مستخدمين، يتلفّوا بنفس الشرط.

**التحقق:** بعد البناء، `aapt2 dump badging` + فحص `base/manifest/AndroidManifest.xml` جوه الـAAB
مفيهومش الأذونات الأربعة ولا الـreceiver (سكربت `store-release.yml` بيعمل الفحص ده تلقائيًا).

---

## ٣) شيل SDK الإعلانات بالكامل

| الملف | التغيير |
|---|---|
| `app/build.gradle.kts` | اشيل سطر `implementation(libs.play.services.ads)` |
| `app/src/main/java/com/example/domain/ads/AdMobManager.kt` | يُحذف |
| `app/src/main/java/com/example/domain/ads/AdMobConfig.kt` | يُحذف |
| `app/src/main/java/com/example/ui/components/AdBannerWidget.kt` | يتحوّل لـcomposable فاضي بنفس التوقيع (الكود تحت) |
| `app/src/main/java/com/example/MainActivity.kt` | اشيل `import com.example.domain.ads.AdMobManager` وبلوك `AdMobManager.initialize { … }` (حوالي سطر ٢٧٥) |
| `app/src/main/AndroidManifest.xml` | اشيل بلوك `<meta-data android:name="com.google.android.gms.ads.APPLICATION_ID" …>` (بيتشال من نسخة المتجر بالـoverlay، والأفضل يتشال من الأصل خلاص) |

محتوى `AdBannerWidget.kt` الجديد:

```kotlin
package com.example.ui.components

import androidx.compose.runtime.Composable

/**
 * نسخة المتجر مالهاش إعلانات: المكتبة اتشالت من الاعتماديات، والودجت بقى no-op
 * عشان أي شاشة لسه بتناديه تفضل بتترجم من غير ما نلمس كل الشاشات.
 */
@Composable
fun AdBannerWidget(isAdsEnabled: Boolean = false) {
    // لا شيء: لا إعلانات ولا تتبّع إعلاني.
}
```

**التحقق:** `grep -r "play-services-ads\|AdMobManager\|AdMobConfig" app/` مايرجّعش حاجة،
والتطبيق بيفتح ويشتغل عادي.

---

## ٤) مفتاح الرفع والتوقيع

- **مفتاح جديد** يتولّد مرة واحدة خارج المستودع (2048-bit RSA، صلاحية ٢٥ سنة على الأقل، alias `upload`).
- يتخزن في GitHub Secrets: `UPLOAD_KEYSTORE_BASE64`، `UPLOAD_STORE_PASSWORD`، `UPLOAD_KEY_ALIAS`، `UPLOAD_KEY_PASSWORD`.
- **ممنوع** يدخل المستودع أو أي فرع أو أي artifact عام.
- `debug.keystore` يتشال من المستودع ويتضاف لـ`.gitignore`؛ الـworkflows الحالية تفضل تستخدمه
  لبناء التوزيع المباشر **بس لو** لزم، والأفضل يتولّد في الـCI لكل بناء.
- `store-release.yml` (جاهز في `.github/workflows/`) بيبني الحزمة الموقّعة ويفحصها.

**التحقق:** `jarsigner -verify` على الـAAB، و`keytool -list` يطبع SHA-1/SHA-256 للمفتاح —
البصمتين دول هما اللي هيتضافوا في Firebase (بند ٥) وفي Play Console.

---

## ٥) Firebase بعد أول رفع على Play

1. أول رفع على Play Console (Play App Signing) بيطلع **App signing key certificate**.
2. من Play Console ← Setup ← App signing: انسخ **SHA-1** و**SHA-256**.
3. Firebase Console ← Project settings ← تطبيق أندرويد `com.aistudio.rafiqaltalib.app.tlzqbp`
   ← Add fingerprint: الصق الاتنين.
4. نزّل `google-services.json` الجديد وحدّثه في المستودع.
5. كرر نفس البصمتين في Google Cloud Console ← Credentials ← الـOAuth client من نوع Android،
   لو مش بيتزامن تلقائيًا.

**من غير الخطوة دي:** تسجيل الدخول بجوجل بيرجع خطأ في كل نسخة مثبّتة من Play.

---

## ٦) حذف الحساب (شرط إلزامي عند جوجل)

**المطلوب في التطبيق:** «شخصي» ← «حذف الحساب» ← تأكيد ← حذف فعلي.

**البيانات اللي بتتمسح:** مستند المستخدم في Firestore، رسايليه في الدفعات، منشوراته في «أفكار متعلم»،
ملفاته وتسجيلات المحلية، وحساب Firebase Auth نفسه.

**الحساب:** الحذف الفوري للمستندات من العميل محتاج صلاحيات حذف واسعة في القواعد، وده خطر.
الطريق الآمن: **Cloud Function callable** باسم `deleteAccount` بتشتغل بمفتاح إداري، بتحذف
بيانات المستخدم من كل المجموعات وبعدها `admin.auth().deleteUser(uid)`.
لو مفيش Functions في المشروع، البديل: علامة `deletionRequestedAt` على مستند المستخدم،
وظيفة مجدولة (أو تشغيل يدوي من الأدمن) بتنفذ الحذف، والتطبيق بيعرض للمستخدم «اتطلب الحذف،
بيتم خلال ٣٠ يوم» ويسجّل خروج فورًا.

**الكود (spec) — `AccountDeletionRepository.kt`:**

```kotlin
suspend fun requestDeletion(uid: String): Result<Unit>   // يكتب deletionRequestedAt
suspend fun deleteLocalData(context: Context)            // يمسح الملفات والـprefs المحلية
suspend fun signOut()                                    // FirebaseAuth.signOut()
```
الشاشة: تأكيد بكتابة كلمة «حذف»، وبعد النجاح: مسح محلي + خروج + رسالة.

**التحقق:** حساب اختبار → حذف → المستند مش موجود، ومحاولة الدخول تاني بتعمل حساب جديد فاضي،
والرسايل القديمة مالهاش أثر باسم المستخدم.

---

## ٧) الإبلاغ والحظر (شرط إلزامي لتطبيقات المحتوى)

`ModerationHelper.submitReport(...)` موجود ومكتوب بالكامل وقواعده في `firestore.rules` جاهزة،
**بس مفيش أي شاشة بتناديه.** ناقص واجهة فقط.

**أ) زر «إبلاغ»:**
- في `DofaatiCloudCohortChatPanel.kt` (قايمة الرسالة اللي فيها «حذف» عند سطر ~٢٣١٤): نضيف عنصر
  «إبلاغ عن الرسالة» بيظهر لكل مستخدم مش بس المشرف.
- في شاشة «أفكار متعلم» (`publicchat`): نفس العنصر على المنشور.
- دايالوج بسيط: أسباب جاهزة (`MODERATION_REPORT_REASONS` موجودة) + زرار إرسال + رسالة نجاح.

**ب) زر «حظر»:**
- مستند `blocks/{blockerUid}/users/{blockedUid}` (أو حقل `blocked` في مستند المستخدم).
- الفلترة: الرسايل والمنشورات من مستخدم محظور ماتظهرش للمستخدم اللي حظره، وماتقدرش تبعتله رسالة.
- محتاج سطر في `firestore.rules`: المستخدم يقرا ويكتب مستنداته في `blocks` بس.
- لازم كمان يمنع المحظور من إرسال رسالة للمحظور في الدفعة (تحقق على مستوى الكتابة).

**التحقق:** حسابين على محاكيين: أ يبلّغ عن رسالة ب تظهر في `reports`، أ يحظر ب فيختفي كلام ب
عند أ ومش بيقدر يبعتله.

---

## ٨) إفصاح إمكانية الوصول (شرط سياسة Accessibility API)

جوجل بتطلب إفصاح بارز جوه التطبيق وموافقة صريحة قبل ما المستخدم يفعّل خدمة إمكانية الوصول
(لأن متعلم مش أداة مخصصة للإعاقة، ومش هيستخدم `isAccessibilityTool`).

**المطلوب:** في شاشة المؤقت الصارم، قبل فتح إعدادات إمكانية الوصول، دايالوج:

> «عشان نقفل التطبيقات المشتتة أثناء جلسة المذاكرة، متعلم محتاج إذن إمكانية الوصول.
> الخدمة بتقرا اسم التطبيق المفتوح على شاشتك بس، وبتقفل التطبيقات اللي إنت اخترتها.
> مفيش أي محتوى شاشة بيتخزن أو بيتبعت. تقدر تقفلها في أي وقت من إعدادات الجهاز.»
> [أوافق وأفتح الإعدادات] [مش دلوقتي]

ومطلوب كمان في Play Console: تعبئة استمارة AccessibilityService + فيديو توضيحي قصير.

**التحقق:** لقطة للدايالوج قبل الإعدادات، ولقطة لشاشة القفل شغالة.

### نص جاهز لاستمارة Play Console (AccessibilityService)

**What feature uses the Accessibility API?**
> The app's study-focus feature ("الوضع الصارم"). When a student starts a study session, the app blocks the distracting apps the student chose, and shows a full-screen block screen until the session ends.

**Why can't you achieve this with a narrower API?**
> The app needs to know which app is in the foreground so it can show its own block screen immediately. Android offers no public API for continuous foreground-app detection except the Accessibility API; Usage Access is less reliable on modern Android and can be revoked without the app noticing. The app reads only the package name of the foreground app and never reads, stores, or transmits screen content or text.

**How does the user consent?**
> Before opening the system accessibility settings, the app shows a prominent in-app dialog that explains what the service does, what it reads (the foreground app's package name only), and that it never stores or sends screen content. The dialog has an explicit "I agree" button and a "Not now" button. The feature is off by default, works only while a study session the user started is running, and can be disabled at any time from Android Settings.

**Does the app use IsAccessibilityTool?**
> No. The app's core purpose is education, not disability support, so it does not set `isAccessibilityTool=true`.

**Does the app prevent uninstalling or changing settings?**
> No. Device Admin is not used in the Play version, and the user can always uninstall the app or stop the service.

---

## ٩) شاشة الاشتراك المدفوع

القرار: **تتشال من نسخة المتجر** (مفيش نظام دفع حقيقي، وعرض سعر بدون شراء = تضليل).
- في نسخة المتجر: الشاشة تتعرض بحالة «قريبًا» من غير أي سعر ولا مزايا مدفوعة.
- التحقق: `grep` على أرقام/كلمات الأسعار في نسخة المتجر، ولقطة للشاشة.

---

## ١٠) السيرفر والنسخ الاحتياطي (مهم للوظائف، مش للسياسة)

نسخة المتجر لازم تشتغل من غير سيرفر المالك:
- `MUTAALIM_SERVER_STORAGE_ENABLED=false` و`MUTAALIM_BATCH_BACKEND=firestore` (مظبوطين في `store-release.yml`).
- **مخاطرة:** لو الكود بيعتمد على السيرفر في أي مسار إلزامي (رفع ملفات الدفعة مثلًا)،
  نسخة المتجر هتفشل عنده. لازم المشي الآلي على `bundleStore` يجرّب: إنشاء دفعة، إرسال رسالة،
  إرسال ملف، رسالة صوتية — كلها من غير سيرفر.

---

## ١١) استبعاد محتوى المناهج من نسخة المتجر (قرار المالك)

المحتوى في `app/src/main/assets/curriculum/` مستخرج من كتب الوزارة، وقررنا إنه **مايظهرش في نسخة المتجر**.
أسهل طريقة من غير ما نلمس نسخة التوزيع المباشر: نحذفه من مخرجات دمج الأصول لنسخة `store` بس.

**في `app/build.gradle.kts`، بعد بلوك `android { … }`:**

```kotlin
// محتوى المناهج مستخرج من كتب الوزارة (حقوق نشر) — بيتشال من نسخة المتجر بس.
tasks.matching { it.name == "mergeStoreAssets" }.configureEach {
  doLast {
    outputs.files.files.forEach { dir ->
      File(dir, "curriculum").takeIf { it.exists() }?.deleteRecursively()
    }
  }
}
```

**وفحص في `store-release.yml` (ضيفه في خطوة التحقق):**

```bash
if unzip -l "$AAB" | grep -q "assets/curriculum/"; then
  echo "::error::Store bundle still contains curriculum assets"
  exit 1
fi
```

**في الكود:** أي مكان بيقرا `assets/curriculum` لازم يتعامل مع غياب الملف بهدوء (يرجّع قائمة فاضية
ويظهر رسالة «المحتوى غير متاح في نسخة المتجر» بدل كراش). اتأكد من `OfflineCurriculumBooksRepository`
و`CurriculumQuestionBank`.

**التحقق:** `unzip -l` على الـAAB مالوش أي أثر لـ`curriculum`، وفتح شاشة الألعاب/المنهج في نسخة
المتجر مابيكسرش التطبيق.

---

## ١٢) أوامر توليد مفتاح الرفع

على أي جهاز فيه JDK (ومش على المستودع):

```bash
# ١) توليد المفتاح (هيسألك كلمة سر الـkeystore ثم كلمة سر المفتاح — اختار كلمتين قويتين مختلفتين)
keytool -genkeypair -v \
  -keystore upload-keystore.jks \
  -alias upload \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -storetype JKS \
  -dname "CN=Mutaalim Upload, O=Mutaalim, C=EG"

# ٢) البصمات (سجّلها — دي اللي هتتضاف في Firebase بعد أول رفع)
keytool -list -v -keystore upload-keystore.jks -alias upload | grep -E "SHA1|SHA256"

# ٣) تحويله base64 لسطر واحد
base64 -w0 upload-keystore.jks > upload-keystore.b64
```

**الأسرار الأربعة في GitHub (Settings ← Secrets and variables ← Actions ← New repository secret):**

| اسم السر | القيمة |
|---|---|
| `UPLOAD_KEYSTORE_BASE64` | محتوى ملف `upload-keystore.b64` (سطر واحد طويل) |
| `UPLOAD_STORE_PASSWORD` | كلمة سر الـkeystore |
| `UPLOAD_KEY_ALIAS` | `upload` |
| `UPLOAD_KEY_PASSWORD` | كلمة سر المفتاح |

أو من الطرفية بـ`gh` (لو الـtoken عنده صلاحية إدارة الأسرار):

```bash
gh secret set UPLOAD_KEYSTORE_BASE64 --repo bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app < upload-keystore.b64
gh secret set UPLOAD_STORE_PASSWORD --repo bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app
gh secret set UPLOAD_KEY_ALIAS      --repo bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app --body upload
gh secret set UPLOAD_KEY_PASSWORD   --repo bdalrhmnsfwtmbrwkabrhymta-stack/rafeeq-altalibv-app
```

**بعد رفع الأسرار:** امسح النسخ المحلية (`shred -u upload-keystore.jks upload-keystore.b64`)،
وسلّم نسخة من الـkeystore + كلمات السر للمالك في مكان آمن خارج الجهاز (مدير كلمات سر أو نسخة مطبوعة
في مكان مقفول). **ملاحظة:** مع Play App Signing، ضياع مفتاح الرفع مش كارثة — جوجل بتسمح بطلب
إعادة تعيين مفتاح الرفع من Play Console.

---

## ١٣) GitHub Pages (رابط سياسة الخصوصية)

الرابط **مش شغّال دلوقتي** (اتأكدت: `…github.io/rafeeq-altalibv-app/` بيرجّع 404، وGitHub API بيقول
مفيش Pages site). لازم يتفعّل مرة واحدة:

1. المستودع ← **Settings** ← **Pages**.
2. **Source:** `Deploy from a branch`.
3. **Branch:** `main` و**Folder:** `/docs` ← **Save**.
4. استنى دقيقة، وبعدين اتأكد إن الأربعة دول بيفتحوا:
   - `/` (صفحة البداية)
   - `/privacy-policy.html`
   - `/terms-of-use.html`
   - `/delete-account.html`
5. لو المستودع على `main` مش فيه مجلد `docs` لسه، ادفع الملفات الأول وبعدين فعّل Pages.

محتاج صلاحية **admin** على المستودع. لو مش متاحة، البديل إن المالك يعملها بنفسه في ٣ كليكات.

---

## ١٤) الصوتيات والصور والنص القرآني (بعد جرد التراخيص)

الجرد الكامل في `store/CONTENT-LICENSES.md`. اللي لازم يتنفذ في الكود:

### أ) الأذان — استبدال المحتوى بنفس أسماء الملفات (بدون أي تغيير في الكود)

الملفات التالية محتواها غير مرخّص، ونستبدل **محتواها** بتسجيل CC BY 3.0 من
<https://archive.org/details/17thAug2010MaghribAzan> (نفس اسم الملف، فمفيش تعديل كود):

```
app/src/main/res/raw/adhan_makkah_hq.mp3
app/src/main/res/raw/adhan_madinah_hq.mp3
app/src/main/res/raw/adhan_egypt_mbc_hq.mp3
```

### ب) صوتيات تتشال خالص + مراجع الكود

| الملفات | السبب | مراجع الكود اللي تتشال |
|---|---|---|
| `athkar_sabah.mp3` | محتوى إسلام ويب (حقوق نشر داخل الملف) | `AutoAdhkarScreen` (`R.raw.athkar_sabah`)، `AzkarAudioService` |
| `azkar_sabah.mp3`, `azkar_massa.mp3` | مصدر مجهول (`ezsoftmagic.com`) + نسخة مكررة | `AutoAdhkarScreen` (`R.raw.azkar_sabah`/`azkar_massa`)، `AzkarAudioService` |
| `juz_01, juz_08, juz_09, juz_29, juz_30.mp3` | بدون مصدر، وأربعة منهم نفس الملف | `QuranRepository` (`JuzAudio` list) |
| `salawat_voice_3..6.mp3`, `salli_ala_muhammad.mp3`, `salawat_reminder.mp3` | Ashefaa / مجهول | `SalawatAudioData`، `SalawatPlaybackService` |

**البديل في الواجهة:** التلاوات تفضل **بث** من AlQuran Cloud (المسار الموجود أصلًا)، والأذكار
تشتغل نص + صوت الجهاز (TTS)، وقائمة الصلاة على النبي تتعرض نص بس. أي شاشة بتفتح صوت مش موجود
لازم تعرض رسالة «الصوت مش متاح» بدل كراش.

### ج) نص القرآن — استبدال بالنسخة الرسمية

النص الحالي فيه علامات وقف مضافة (تعديل)، ورخصة تنزيل بتمنع التعديل. الخطوات:

1. نزّل النسخة الرسمية: `https://tanzil.net/pub/download/index.php?quranType=uthmani&outType=txt-2&agree=true`
2. استبدل `app/src/main/assets/quran_simple.txt` بيها **زي ما هي** (٦٢٣٦ سطر، صيغة `surah|ayah|text`).
3. أعد توليد `quran.json` منها بنفس المخطط الحالي (`surah`, `name`, `ayahs[]`).
4. سجّل الإصدار والهاش في `NOTICE.md` (`sha256` للملف).
5. اتأكد إن `QuranRepository` بتقرا نفس الصيغة (بتدور على `quran.json` و`quran_simple.txt` — تمام).

### د) أصوات الإنجليزية (Google TTS)

٩٤٢ ملف في `assets/english/` مولّدة عبر نقطة Google Translate غير الرسمية. الخيارات بالترتيب:

1. **الأبسط:** نشيل المجلد ونخلي `EnglishAudioPlayer` يستخدم `TextToSpeech` بتاع الجهاز (المسار موجود في المشروع).
2. أو أصوات من ويكيميديا كومنز (CC BY-SA) للنطق — تحتاج تجميع وربط بالنص.
3. أو مزوّد TTS بترخيص يسمح بالتضمين.

### هـ) خلفيات المساجد

`bg_mosque_*.jpg` (٦ صور) مصدرها غير موثّق (Picasa/Google 2016). تتستبدل بصور مولّدة بنفس الأبعاد
وأسماء الملفات نفسها — صفر تغيير في الكود.

### و) تصحيح نصوص الأذكار (٧ بنود)

البلوك الجاهز للاستبدال في `store/AZKAR-FIX.md`: النص الكامل، والتخريج الحقيقي، وإضافة آية الكرسي والمعوذات
للصباح والمساء، وإكمال سيد الاستغفار وذكر «اللهم عافني في بدني». التفاصيل في `store/CONTENT-LICENSES.md` القسم ٢.

---

## ١٥) إسناد المصادر جوه التطبيق (مش في NOTICE بس)

جوجل بتراجع إن المحتوى من طرف تالت مصدره واضح للمستخدم. عملت ملف جاهز:

**`app/src/main/java/com/example/ui/components/SourceAttribution.kt`** — فيه ٣ كدايالوج جاهزة:
`MushafAttributionDialog`، `RecitationAttributionDialog`، `PrayerTimesAttributionDialog`، وكل واحد
بيعرض المصدر والترخيص والرابط، والرابط بيتفتح بالضغط.

**التركيب — ٣ مواضع، كل واحد سطرين:**

١) **شاشة المصحف** `ui/screens/quran/MushafPageViewerScreen.kt`
   - ضيف في أول الكومبوزابل: `var showMushafSource by remember { mutableStateOf(false) }`
   - في صف الأزرار العلوي (حوالي سطر ١٧٤–٢٥٢) ضيف أيقونة معلومات:
```kotlin
IconButton(onClick = { showMushafSource = true }) {
    Icon(Icons.Outlined.Info, contentDescription = "مصدر النص وترخيصه")
}
```
   - وقبل قفل الكومبوزابل:
```kotlin
if (showMushafSource) MushafAttributionDialog { showMushafSource = false }
```

٢) **شاشة التلاوات** `ui/screens/quran/QuranAudioScreen.kt` — نفس النمط بـ`RecitationAttributionDialog`.
٣) **شاشة الصلاة** `ui/screens/PrayerScreen.kt` — نفس النمط بـ`PrayerTimesAttributionDialog`.

**كمان:** شاشة «التراخيص مفتوحة المصدر» بقت بتعرض **٥٥ بند** (٣٣ مكتبة + ٢٢ محتوى وخدمة) مقسّمين
١٠ تصنيفات: أساسيات أندرويد، جوجل وفايربيز، شبكة وبيانات، صور ووسائط، مستندات وOCR، صوت ومكالمات،
إسلاميات وحساب المواقيت، محتوى ومكتبات مدمجة، **الصور والرسومات والأصوات**، **خدمات وبنية تحتية**.

**التحقق:** لقطة لشاشة المصحف فيها أيقونة المعلومات، ولقطة للكدايالوج مفتوح، ولقطة لشاشة التراخيص
وفيها التصنيفات الجديدة.

---

## ١٥) واجهة أذونات الأذان والإفصاحات (جاهزة للتركيب)

ملف جاهز: **`app/src/main/java/com/example/ui/components/AlarmPermissionCards.kt`**

| الكومبوزابل | فين يتحط | بيعمل إيه |
|---|---|---|
| `AdhanReliabilitySection()` | شاشة المواقيت (`PrayerScreen`) | ٣ صفوف بحالة حقيقية من النظام: الإشعارات، المنبّهات الدقيقة، شاشة الأذان الكاملة — وكل صف فيه زر «اسمح» بيفتح شاشة الإذن الصح |
| `MicrophoneDisclosureDialog` | قبل أول طلب `RECORD_AUDIO` (الرسايل الصوتية/المحاضرات) | إفصاح واضح + موافقة صريحة |
| `AccessibilityDisclosureDialog` | قبل فتح إعدادات إمكانية الوصول في الوضع الصارم | شرط سياسة جوجل: إفصاح بارز + موافقة |

**التركيب:** `AdhanReliabilitySection()` سطر واحد في شاشة المواقيت. والدايالوجين بيتفتحوا بمتغير
حالة قبل استدعاء طلب الإذن/فتح الإعدادات.

**لي الحاجات دي مهمة:** استمارة `USE_FULL_SCREEN_INTENT` واستمارة `AccessibilityService` بيسألوا
«إزاي المستخدم بيوافق؟». وجود الدايالوج ده هو الإجابة، ولازم تظهر في لقطات المراجعة.

---

## ١٥) قايمة تحقق نهائية قبل الرفع

- [ ] `gradle :app:bundleStore` بيعدي، والـAAB موقّع بمفتاح الرفع.
- [ ] الأذونات الأربعة والـreceiver مش موجودين في المانيفست النهائي.
- [ ] مفيش أي أثر لـAdMob في الكود.
- [ ] تسجيل الدخول بجوجل شغّال على نسخة موقّعة بمفتاح الرفع (مش الديبج).
- [ ] حذف الحساب شغّال من داخل التطبيق.
- [ ] الإبلاغ والحظر شغّالين.
- [ ] دايالوج إفصاح إمكانية الوصول بيظهر قبل التفعيل.
- [ ] التطبيق بيفتح ويعمل على جهاز/محاكي نظيف من غير سيرفر.
- [ ] `NOTICE.md` وشاشة التراخيص محدّثين.
- [ ] سياسة الخصوصية وشروط الاستخدام منشورين على GitHub Pages وبيفتحوا (٤ روابط).
- [ ] `assets/curriculum` مش موجود في الـAAB، وشاشات المنهج مابتكسرش.
- [ ] الأذان في نسخة المتجر من مصدر CC BY 3.0، وتسجيلات «الصلاة على النبي» مش موجودة.
- [ ] مفيش أي ملف صوتي في `res/raw` بدون ترخيص موثّق (راجع `CONTENT-LICENSES.md`).
- [ ] نص القرآن هو نسخة تنزيل الرسمية حرفيًا (هاش مسجّل في NOTICE).
- [ ] أصوات الإنجليزية مش مولّدة بـGoogle TTS.
- [ ] خلفيات المساجد مستبدلة بصور مولّدة.
- [ ] نصوص الأذكار متصححة (٧ بنود).
- [ ] كدايالوج الإسناد موجود في شاشة المصحف والتلاوات والصلاة وبيشتغل.
- [ ] شاشة التراخيص بتعرض ٥٥ بند بكل التصنيفات.
- [ ] `AdhanReliabilitySection` ظاهر في شاشة المواقيت والتلات صفوف بيعرضوا الحالة الصح.
- [ ] دايالوج الميكروفون ودايالوج إمكانية الوصول بيظهروا قبل الطلب.
