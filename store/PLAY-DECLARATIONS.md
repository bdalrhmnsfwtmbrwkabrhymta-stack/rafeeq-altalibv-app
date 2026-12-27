# تصريحات Play Console — الأذان والإشعارات والخدمات الأمامية وأمان البيانات

آخر تحديث: ٢٥ ديسمبر ٢٠٢٦ · الفرع `antigravity-dofaati-fix @ e46580b`

الملف ده فيه **نص جاهز للصق** في كل استمارة، والسبب، والمخاطرة، والبديل لو جوجل رفضت.
كل حاجة هنا مطابقة للي التطبيق بيعمله فعلًا في الكود — مش نوايا.

**قرار المستخدم:** مفيش `SYSTEM_ALERT_WINDOW` في نسخة المتجر. إشعار الأذان بيفتح شاشة كاملة
عن طريق `USE_FULL_SCREEN_INTENT`، والوضع الصارم بيستخدم **طبقة إمكانية الوصول**
(`TYPE_ACCESSIBILITY_OVERLAY`) بدل إذن الظهور فوق التطبيقات — والكود بيعمل كده فعلًا
(`PomodoroOverlayShieldManager` بيختار الطبقة حسب الإذن المتاح).

---

## ١) USE_FULL_SCREEN_INTENT — الظهور بشاشة كاملة

### الحقيقة الحالية
- التطبيق بيستخدمه في: `AzanNotificationHelper` (٣ مواضع) لفتح `AdhanFullScreenActivity` وقت الأذان،
  و`IncomingCallService` للمكالمات الصوتية بين الطلبة.
- **الكود بيتعامل مع الرفض أصلًا**: `NotificationReliabilityManager.canUseFullScreenIntent()`،
  وبيفتح `Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT`، وفيه دايالوج
  (`UniversalNotificationPermissionDialog`) بيعرض الحالة ويطلب الإذن.
- يعني لو جوجل مامنحتش الإذن تلقائيًا، التطبيق مش هيكسر — هيطلب من المستخدم.

### سياسة جوجل (متحقَّق منها من Play Console Help)
- من ٣١ مايو ٢٠٢٤: **التصريح إلزامي** في Play Console (App content).
- من ٢٢ يناير ٢٠٢٥: لتطبيقات targetSdk 34+، الإذن بيتفعّل تلقائيًا **بس** للتطبيقات اللي وظيفتها
  الأساسية **منبّه (alarm) أو استقبال مكالمات**. غير كده لازم إذن من المستخدم.
- التطبيقات اللي ماتعملش التصريح أو ماتقبلتش: لازم تطلب الإذن من المستخدم وتتعامل مع الرفض بلطف.

### الاختيار والنتيجة
| الخيار | المعنى | النتيجة | التوصية |
|---|---|---|---|
| **أ) تصريح إن وظيفة المنبّه أساسية** | «الأذان منبّه بوقت محدد» | لو اتقبل: الإذن بيتفعّل تلقائيًا | مقبول لو الصياغة صادقة، لكن فيه مخاطرة رفض لأن التطبيق في جوهره تطبيق مذاكرة |
| **ب) عدم التصريح** | الاعتماد على إذن المستخدم | المستخدم بيدوس «اسمح» مرة واحدة | **الأأمن من ناحية السياسة**، والتطبيق بيدعمه فعلًا |

**اللي أوصي بيه:** اختار (أ) **بالصياغة الصادقة** تحت، وفي نفس الوقت التطبيق لازم يفضل يدعم (ب).
كده لو اتقبل، المستخدم مش هيتعب؛ ولو اترفض، التطبيق شغّال.

### نص جاهز للصق (App content ← Full-screen intent)

> **Does your app require the USE_FULL_SCREEN_INTENT permission for its core functionality?**
> Yes.
>
> **Which core functionality?**
> Alarm / time-based alerts (prayer times).
>
> **Justification:**
> Mutaalim is a study app for Arabic-speaking students. Its prayer-times feature is a
> time-based alarm: the app calculates the five daily prayer times for the user's location
> and, at the exact minute, plays the adhan and shows a full-screen adhan screen with a
> stop button, exactly like an alarm clock app. Without the full-screen intent the adhan
> would be a silent notification on locked screens, which defeats the feature's purpose
> for users who rely on it to wake for Fajr.
>
> The permission is used only for (1) the adhan at the five prayer times and (2) incoming
> voice calls between students in a study group. It is not used for marketing, promotions,
> or any other notification. The app also checks
> `NotificationManager.canUseFullScreenIntent()` and, if the permission is not granted,
> asks the user to enable it in system settings and falls back to a high-priority
> heads-up notification with the adhan sound.

### لو اترفض
مفيش مشكلة وظيفية: التطبيق بيطلب الإذن من المستخدم، والبديل المسموح هو
`IMPORTANCE_HIGH` + صوت + `setCategory(CATEGORY_ALARM)` — وهو موجود فعلًا كمسار احتياطي.
**ممنوع** نستخدم `SYSTEM_ALERT_WINDOW` كبديل — ده هيدخل في مراجعة تانية أصعب.

---

## ٢) USE_EXACT_ALARM / SCHEDULE_EXACT_ALARM — المنبّه الدقيق

### سياسة جوجل (متحقَّق منها)
`USE_EXACT_ALARM` **مقيّد**: مسموح بس لتطبيقات «المنبّه، المؤقت، أو التقويم» اللي دي وظيفتها الأساسية.
التطبيقات اللي مش مطابقة **بترفض من النشر**.

### القرار
- **مش بنعلن `USE_EXACT_ALARM`** في نسخة المتجر (اتشال بالمانيفست overlay).
- بنعتمد على **`SCHEDULE_EXACT_ALARM`** — إذن عادي بيوافق عليه المستخدم من شاشة «المنبّهات والتذكيرات»،
  **ومش محتاج أي تصريح في Play Console**.
- الكود بيعمل ده فعلًا: `canScheduleExactAlarms()` قبل كل جدولة، و`openExactAlarmSettings()`
  بتفتح `Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM` لو الإذن مقفول
  (`PrayerAlarmScheduler`, `AzkarScheduler`, `HabitAlarmScheduler`, `NotificationReliabilityManager`).

### المطلوب من الواجهة (مهم)
شاشة المواقيت لازم تعرض للمستخدم **صف واضح**: «المنبّهات الدقيقة مقفولة — اضغط للسماح»
لو `canScheduleExactAlarms() == false`، لأن من غيره الأذان بيتأخر دقايق.
(`NotificationReliabilityManager` بيرجّع `RESTRICTED` في الحالة دي، فالبيانات موجودة.)

**مفيش استمارة في Play Console للبند ده.** أي حد يقول غير كده بيضيّع وقت.

---

## ٣) POST_NOTIFICATIONS — إشعارات الأذان

- إذن وقت التشغيل (Android 13+)، **مش محتاج تصريح**.
- المطلوب: يطلب في التوقيت الصح مع تبرير، والتطبيق عنده
  `UniversalNotificationPermissionDialog` بيعمل كده.
- **مهم للسياسة:** ممنوع تستخدم الإشعارات للإعلان أو الترويج. إشعارات التطبيق كلها:
  أذان، أذكار، مهام، مذاكرة، رسايل دفعات، مكالمات — كلها وظيفية.
- لو المستخدم رفض، التطبيق لازم يفضل شغّال (الشاشة بتشرح الحالة) — وده موجود.

---

## ٤) الخدمات الأمامية (Foreground services)

### اللي التطبيق بيستخدمه فعلًا

| الخدمة | النوع | الغرض الحقيقي | تصريح مطلوب؟ |
|---|---|---|---|
| `PrayerForegroundService` | `specialUse` | عدّاد الصلاة القادمة + ضمان دقة جدولة المنبّهات | **نعم** — استمارة specialUse |
| `PomodoroService` | `specialUse` | مؤقت المذاكرة + قفل التطبيقات المشتتة | **نعم** — استمارة specialUse |
| `AdhanPlaybackService` | `mediaPlayback` | تشغيل صوت الأذان | لا |
| `AzkarAudioService` | `mediaPlayback` | تشغيل صوت الأذكار | لا |
| `SalawatPlaybackService` | `mediaPlayback` | تشغيل الصلاة على النبي | لا (وبيتشال من نسخة المتجر) |
| `StudyTimerForegroundService` | `dataSync` | مؤقت المذاكرة (حفظ الحالة) | لا، **بس** فيه حد نظام |
| `IncomingCallService` | `dataSync` | إشعار مكالمة واردة | لا، **بس** فيه حد نظام |

### نص استمارة specialUse — `PrayerForegroundService`

> **Foreground service type:** specialUse
> **Subtype (already in the manifest):** Prayer countdown, persistent next prayer indicator,
> and accurate exact alarm scheduling.
>
> **Description:** Mutaalim shows a persistent, low-priority notification with the time
> remaining until the next prayer and the current prayer status. It runs only while the
> user has enabled prayer times, keeps the countdown accurate across reboots and timezone
> changes, and re-schedules the prayer alarms. It does not access the network or location
> while running, and the user can stop it from the notification.

### نص استمارة specialUse — `PomodoroService`

> **Foreground service type:** specialUse
> **Subtype (already in the manifest):** Strict Pomodoro study timer countdown and
> real-time focus app blocker protection.
>
> **Description:** When a student starts a study session, the app runs a countdown and
> blocks the distracting apps the student selected for the duration of the session, showing
> a full-screen block screen. Android offers no foreground service type for a focus timer,
> so specialUse is used. The service runs only during a session the user started, and the
> user can stop it at any time from the notification or the app.

### `dataSync` — الحد اللي لازم تعرفه

Android 15 بيحدد `dataSync` بـ**٦ ساعات في اليوم**. التطبيق:
- `StudyTimerForegroundService`: جلسة مذاكرة عادية أقل من ٦ ساعات → تمام.
- `IncomingCallService`: مكالمة بين طالبين → تمام.
- **ممنوع** نخلي أي خدمة `dataSync` شغالة ٢٤ ساعة (زي عدّاد الصلاة) — العدّاد على `specialUse` صح.

**بديل لو جوجل اعترضت على specialUse:** مفيش بديل مباشر؛ لازم إما نشيل الإشعار المستمر
(العدّاد يشتغل بدون خدمة أمامية)، أو نحوّل العدّاد لـ`mediaPlayback` (مش صادق). الأفضل نضبط
التبرير، وهو صادق أصلًا.

---

## ٥) أمان البيانات (Data safety) — النسخة النهائية

الفرق عن النسخة الأولى في `listing-ar.md`: توضيح الميكروفون والمكالمات والملفات.

| النوع | تُجمع؟ | تُشارك؟ | الغرض | اختياري؟ | ملاحظات للمراجعة |
|---|---|---|---|---|---|
| الاسم | نعم | لا | إدارة الحساب | لا | من حساب جوجل |
| البريد الإلكتروني | نعم | لا | إدارة الحساب | لا | — |
| رقم الهاتف | نعم | لا | إدارة الحساب، الدفعات | لا | يكتبه المستخدم |
| الموقع التقريبي/الدقيق | نعم | **نعم** — AlAdhan | وظائف التطبيق (المواقيت والقبلة) | **نعم** | لو رفض الإذن بيكتب المدينة |
| رسايل داخل التطبيق | نعم | لا | وظائف التطبيق | لا | دفعات + أفكار متعلم |
| **تسجيلات صوتية** | نعم | لا | وظائف التطبيق | نعم | رسايل صوتية + تسجيل محاضرات |
| **الصوت في المكالمات** | **لا** | لا | — | — | مكالمات WebRTC مباشرة بين الطالبين، **مش بتتسجل ولا بتتخزن عندنا** |
| صور | نعم | لا | وظائف التطبيق | نعم | صور الدفعات والمسح الضوئي |
| ملفات ومستندات | نعم | لا | وظائف التطبيق | نعم | PDF وواجبات |
| نشاط داخل التطبيق | نعم | لا | وظائف التطبيق | لا | التقدّم والخطط والنتائج |
| معرّفات الجهاز | نعم | لا | إشعارات | لا | رمز FCM |
| تشخيصات الأعطال | لا | لا | — | — | مفيش Crashlytics |

**الممارسات:** تشفير أثناء النقل ✔ · المستخدم يقدر يطلب الحذف ✔ (من التطبيق + رابط) ·
بدون استخدام إعلاني ✔ · بدون بيع بيانات ✔.

**تحذير مطابقة:** أي إضافة SDK تحليلات أو إعلانات بعد كده لازم تتحدّث هنا **قبل** الرفع،
وإلا الاستمارة تبقى مخالفة (وده سبب رفض متكرر).

---

## ٥ب) ميزات الذكاء الاصطناعي (Gemini) — بند كان ناقص في جدول أمان البيانات

**المشكلة:** جدول البند ٥ بيعلن مشاركة طرف ثالث واحدة بس (الموقع ← AlAdhan). التطبيق فيه مسار ذكاء اصطناعي حقيقي بيبعت نص المستخدم لجوجل، فالجداول اللي فوق مش كاملة.

### اللي بيخرج من الجهاز فعلًا (متحقَّق من الكود، مش استنتاج)

| اللي بيتبعت | فين في الكود | لمين |
|---|---|---|
| نص السؤال أو الرسالة اللي الطالب كتبها، زي ما هي | `FahimGeminiClient` (REST مباشر على `generativelanguage.googleapis.com/v1beta`) و`FirebaseAiLogicClient` (Firebase AI Logic) | Google — Gemini |
| نص مستخرج من صفحة كتاب أو ملف PDF مرفوع، **ومعاه اسم الملف** | `OpenMaicPdfBoardEngine` (بيضيف «المصدر المرفوع: <اسم الملف>») و`GeminiAiRepository` (برومبت المعالجة) | Google — Gemini |

**اسم الطالب ولا مرحلته ولا صفه ولا رقم موبايله مش داخلين في أي برومبت.** راجعت كل ملفات
`app/src/main/java/com/example/domain/ai/` (٢٠ ملف): مفيش أي استخدام لاسم المستخدم (`displayName` بمعنى البروفايل)
ولا `gradeYear` ولا `educationalStage` ولا `studentAge` ولا `tutorPersona` ولا `studyGoal` ولا `phone`.
اللي بيتبعت بالظبط: نص الطالب، ونص الصفحة/الملف، واسم الملف المرفوع. (الـ`displayName` اللي ظاهر في
`OpenMaicPdfBoardEngine` هو اسم ملف PDF، مش اسم المستخدم.)

**الصوت مش بيتبعت لجوجل من الجهاز:** `EdgeNeuralTtsClient` بيمر على سيرفر المستخدم `/tts`، والكود نفسه
بيقول صريح إن مفيش أي نداء مباشر لجوجل من الجهاز للصوت.

### الصفوف المطلوبة في استمارة Data safety

| النوع | تُجمع؟ | تُشارك؟ | الطرف | الغرض | اختياري؟ |
|---|---|---|---|---|---|
| نشاط داخل التطبيق — نص يكتبه المستخدم (أسئلة، محادثة فهيم) | نعم | **نعم** | Google (Gemini) | وظائف التطبيق | نعم — لو ميزات AI مقفولة مفيش إرسال |
| ملفات ومستندات — نص PDF أو صفحة كتاب مرفوعة للشرح | نعم | **نعم** | Google (Gemini) | وظائف التطبيق | نعم |

> بنعلنها **«مشاركة» مش «معالجة نيابة عني»**. الإعلان الزيادة آمن في Play؛ النقص هو المخالفة.

### فقرة سياسة الخصوصية (نص جاهز)

> «متعلم» بيستخدم خدمات الذكاء الاصطناعي من Google (Gemini) لتوليد الشرح والتلخيص. لما تستخدم ميزات
> فهيم، النص اللي بتكتبه، والنص اللي بنستخرجه من صفحة كتاب أو ملف PDF بترفعه (ومعاه اسم الملف)،
> بيتبعتوا لـGoogle لتوليد الرد. مش بنبعت اسمك ولا صفك ولا رقم موبايلك ولا أي بيانات من ملفك الشخصي.
> الردود بترجع وتتخزن في حسابك. معالجة جوجل للبيانات محكومة بشروط Gemini API
> (https://ai.google.dev/gemini-api/terms) وسياسة خصوصية جوجل.

### نقطة لازم تتحسم قبل الرفع (فلوس وخصوصية)

شروط Gemini API بتفرّق بين المدفوع والمجاني: في **المدفوع** جوجل مش بتستخدم البرومبتات ولا الردود
لتحسين منتجاتها؛ وفي **المجاني** ممكن تستخدمها. يعني بيانات طلبة على مسار مجاني معناها إن نصوصهم
ممكن تدخل في تحسين الموديل — ولازم تتكتب في سياسة الخصوصية لو فضل مجاني. الأفضل: مفتاح Gemini على
حساب فيه Billing مفعّل لمسار التطبيق.

### لو المستخدم اختار «١٨+ ونكمّل AI»

الصفوف والفقرة فوق زي ما هي، وزوّد في المتجر: تصنيف المحتوى ١٨+، وإجابة «هل التطبيق فيه محتوى
مولَّد بالذكاء الاصطناعي؟» = **نعم**، وآلية إبلاغ عن رد مسيء من جوه التطبيق (شرط سياسة
AI-Generated Content عند جوجل).

### لو المستخدم اختار «١٣+ ونوقف AI»

تشيل الصفين اللي فوق من الاستمارة والفقرة من سياسة الخصوصية، ويبقى مفيش مشاركة مع جوجل خالص.
بس ساعتها **الصوت كمان لازم يتحوّل لموديل محلي**، لأن صوت `achird` هو نفسه Gemini
(`gemini-2.5-flash-preview-tts`) — يعني إيقاف AI بيشيل الصوت مع فهيم، مش فهيم بس.

---

## ٦) جدول القرار النهائي

| البند | الحالة | تصريح؟ | مخاطرة |
|---|---|---|---|
| `USE_FULL_SCREEN_INTENT` | مستخدم للأذان والمكالمات | **استمارة إلزامية** | متوسطة: ممكن يترفض التفعيل التلقائي، والتطبيق بيدعم الإذن اليدوي |
| `USE_EXACT_ALARM` | **مش موجود** في نسخة المتجر | لا | كان هيبقى رفض مؤكد لو اتساب |
| `SCHEDULE_EXACT_ALARM` | مستخدم | لا | لا شيء، لازم واجهة تطلب الإذن |
| `POST_NOTIFICATIONS` | مستخدم | لا | لا شيء |
| `SYSTEM_ALERT_WINDOW` | **مش موجود** | لا | لا شيء (الوضع الصارم بيستخدم accessibility overlay) |
| `PACKAGE_USAGE_STATS` | **مش موجود** | لا | لا شيء |
| `FOREGROUND_SERVICE_SPECIAL_USE` ×٢ | مستخدم | **استمارة** | منخفضة لو التبرير واضح |
| `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | مستخدم | لا | لا شيء |
| `FOREGROUND_SERVICE_DATA_SYNC` | مستخدم | لا | حد ٦ ساعات/يوم في Android 15 |
| `RECORD_AUDIO` | مستخدم | لا | لازم إفصاح داخل التطبيق وقت الطلب |
| AccessibilityService | مستخدم للوضع الصارم | **استمارة + فيديو** | متوسطة (نص الإجابة في `BUILD-CHANGES.md` بند ٨) |

---

## ٧) اللي لازم يتعمل في الكود قبل الرفع

1. **واجهة إذن المنبّهات الدقيقة:** صف في شاشة المواقيت يظهر لو `canScheduleExactAlarms() == false`
   ويفتح `ACTION_REQUEST_SCHEDULE_EXACT_ALARM`. (الدالة موجودة، محتاجة زر.)
2. **واجهة إذن الشاشة الكاملة:** موجودة في `UniversalNotificationPermissionDialog` — تأكد إنها
   بتظهر بعد أول أذان أو من شاشة المواقيت.
3. **إفصاح الميكروفون:** نص واضح قبل أول طلب إذن: «عشان تسجل رسالة صوتية أو محاضرة، متعلم محتاج
   الميكروفون. التسجيل بيتخزن في حسابك وبس.»
4. **تأكيد عدم تسجيل المكالمات:** راجع `CallSignalingClient`/WebRTC إن مفيش أي تسجيل أو رفع للصوت
   لأي سيرفر — الكلام ده لازم يبقى صحيح فعلًا عشان الاستمارة تبقى صادقة.

## ٨) فحص 16 KB page size — متحقَّق ومقفول

جوجل بترفض أو بتوقّف أي تطبيق بيستهدف Android 15+ من غير دعم مقاس صفحة 16 كيلوبايت (كل مكتبة أصلية
`.so` لازم تكون محاذاة 16KB). متعلم بيستهدف `targetSdk = 36`، فالشرط ساري عليه.

**النتيجة: مطابق.** فحصت الـAPK الحقيقي (debug build 347، ‏212,529,204 بايت) بقراءة الـzip المركزي
وقراءة ELF program headers لكل مكتبة `.so` على arm64: كل صفوف `LOAD` عندها `p_align = 0x4000` (16KB) —
`libandroidx.graphics.path` · `libaria2c` · `libdatastore_shared_counter` · `libffmpeg` · `libffprobe` ·
`libimage_processing_util_jni` · `libjpeg` · `libleptonica` · `libpngx` · `libpython` · `libqjs` ·
`libsurface_util_jni` · `libtesseract`. الثلاثة الكبيرة (`libffmpeg.zip.so`، `libaria2c.zip.so`،
`libpython.zip.so`) أرشيفات مش مكتبات محمّلة، فمش داخلة في الفحص.

**الطريقة لو حد احتاج يعيدها:** نزّل الـAPK، اقرا EOCD ثم الـcentral directory، لكل `.so` اقرا أول ٤ بايت
(لازم `\x7fELF`)، وبعدين `e_phoff` و`e_phnum` من الـELF header، واطبع `p_align` لكل `p_type == PT_LOAD`.
أي قيمة أقل من `0x4000` = فشل.
