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
