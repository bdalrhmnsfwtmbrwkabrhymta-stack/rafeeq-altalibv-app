# فحص أذونات التطبيق — نسخة المتجر

آخر تحديث: ٢٦ ديسمبر ٢٠٢٦ · الفرع `play-store` · الحزمة المفحوصة: `app-store.aab` (versionCode 956)
مصدر الأذونات: **مانيفست الحزمة نفسها** (فُكّ الـAAB واتقرأ `base/manifest/AndroidManifest.xml` بمحلّل
بروتوباف، مش من `strings` ومش من الذاكرة). مصدر طلبات وقت التشغيل: كود `app/src/main/java`.

الملف ده بيقابل `PERMISSIONS-MAP.md`: كل إذن في المانيفست، وكل إذن بيتطلب من المستخدم أثناء
الاستخدام، والفرق بين الاتنين.

---

## ١) الأذونات اللي فعلاً في مانيفست الحزمة (٢٥ بند)

| # | الإذن | النوع | ليه موجود | تصريح Play | في `PERMISSIONS-MAP.md`؟ |
|---|---|---|---|---|---|
| ١ | `INTERNET` | عادي | فايربيز، فهيم، الإشعارات | — | ✅ |
| ٢ | `ACCESS_NETWORK_STATE` | عادي | حالة الشبكة | — | ✅ |
| ٣ | `CAMERA` | وقت تشغيل | مسح أوراق/باركود، تصوير صفحة كتاب | أمان البيانات (صور) + **إفصاح جوه التطبيق** | ✅ (كان مكتوب «محتاج تبرير» — اتعمل، بند ٣ تحت) |
| ٤ | `RECORD_AUDIO` | وقت تشغيل | رسايل صوتية، تسجيل محاضرة، كلام مع فهيم | أمان البيانات (تسجيلات) + **إفصاح** | ✅ (اتعمل، بند ٣) |
| ٥ | `POST_NOTIFICATIONS` | وقت تشغيل | الأذان والمهام والرسايل | — | ✅ |
| ٦ | `ACCESS_FINE_LOCATION` | وقت تشغيل | المواقيت والقبلة | أمان البيانات (الموقع بيتبعت لـAlAdhan) | ✅ |
| ٧ | `ACCESS_COARSE_LOCATION` | وقت تشغيل | نفس الغرض بدقة أقل | — | ✅ |
| ٨ | `SCHEDULE_EXACT_ALARM` | وصول خاص | منبّه الأذان في الوقت بالثانية | مفيش تصريح | ✅ |
| ٩ | `USE_FULL_SCREEN_INTENT` | وصول خاص | شاشة الأذان الكاملة + المكالمة الواردة | **استمارة إلزامية** | ✅ |
| ١٠ | `ACCESS_NOTIFICATION_POLICY` | وصول خاص | كتم الإشعارات في الوضع الصارم | تبرير جاهز لو سألوا | ✅ |
| ١١ | `RECEIVE_BOOT_COMPLETED` | عادي | إعادة جدولة المنبّهات بعد التشغيل | — | ✅ |
| ١٢ | `WAKE_LOCK` | عادي | تنبيه الأذان بيصحّي الجهاز | — | ✅ |
| ١٣ | `VIBRATE` | عادي | اهتزاز مع الأذان والأذكار | — | ✅ |
| ١٤ | `MODIFY_AUDIO_SETTINGS` | عادي | مسار الصوت | — | ✅ |
| ١٥ | `FOREGROUND_SERVICE` | عادي | أساس أي خدمة أمامية | — | ✅ |
| ١٦ | `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | عادي | تشغيل الأذان والأذكار | — | ✅ |
| ١٧ | `FOREGROUND_SERVICE_DATA_SYNC` | عادي | مؤقت المذاكرة + مكالمة واردة | — | ✅ |
| ١٨ | `FOREGROUND_SERVICE_SPECIAL_USE` | عادي | عدّاد الصلاة | **استمارة specialUse** | ✅ |
| ١٩ | `USE_BIOMETRIC` | عادي | قفل التطبيق بالبصمة | — | ✅ |
| ٢٠ | `USE_FINGERPRINT` | عادي | توافق قديم — بتضيفها مكتبة البصمة نفسها | — | ❌ **مش في الخريطة** (بند ٤) |
| ٢١ | `WRITE_EXTERNAL_STORAGE` (maxSdk 28) | عادي | حفظ الملفات على أندرويد قديم | — | ✅ |
| ٢٢ | `KILL_BACKGROUND_PROCESSES` | عادي | الوضع الصارم | — | ✅ (بتوصية بشيله، بند ٤) |
| ٢٣ | `com.google.android.c2dm.permission.RECEIVE` | من Firebase | استقبال رسايل FCM | — | ✅ |
| ٢٤ | `com.google.android.providers.gsf.permission.READ_GSERVICES` | من GMS | قراءة إعدادات جوجل | — | ❌ **مش في الخريطة** |
| ٢٥ | `com.aistudio.rafiqaltalib.app.tlzqbp.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | إذن التطبيق نفسه | بتضيفه `androidx.core` لاستقبالات داخلية | — | ❌ **مش في الخريطة** (عادي ومش بيظهر للمستخدم) |

**اللي مش موجود (ومتأكد من الحزمة):** `USE_EXACT_ALARM` · `SYSTEM_ALERT_WINDOW` · `PACKAGE_USAGE_STATS` ·
`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` · `QUERY_ALL_PACKAGES` · `AD_ID` · `DeviceAdminReceiver`.
كلهم اتشالوا فعلاً من الحزمة، مش من الكود بس.

---

## ٢) الأذونات اللي المستخدم بيشوفها أثناء الاستخدام (٥ أذونات + ٤ وصول خاص)

| الإذن | فين بيتطلب | عدد المداخل | إفصاح قبل الطلب |
|---|---|---|---|
| `CAMERA` | AiScreen، OcrSummarizerScreen، BarcodeReaderTool (٣ مداخل)، StudyScannerToolScreen، AnkiScreens، FlashcardsScreen، QuickReviewFlashcardsScreen (٢)، NewPostScreen، BookTrainerScreen، ShantatyScreen، DofaatiJoinBatchScreen (كان بيطلب أوتوماتيك أول ما الديالوج يفتح) | ١٤ مدخل في ١١ ملف | ✅ **اتعمل النهاردة** في كلهم ما عدا `ShantatyScreen` (بيتقفل بنفس الديالوج) |
| `RECORD_AUDIO` | AiScreen، FahimSmartWhiteboardScreen، AudioTranscriptSummaryScreen (٤ مداخل)، BatchChatScreen (٣ مداخل: مكالمة ×٢ + رسالة صوتية)، SubjectResourcesScreen، ShantatyPocketViews، DofaatiCloudCohortChatPanel، EnglishSpeechRecognizer (٢) | ١٤ مدخل في ٩ ملفات | ✅ في ٢٥ مدخل، ⚠️ فاضل `EnglishSpeechRecognizer` (٢) و`DofaatiCloudCohortChatPanel` (عنده ديالوج خاص بيه أصلاً) |
| `POST_NOTIFICATIONS` | MainActivity (أول تشغيل)، UniversalNotificationPermissionDialog، PomodoroScreen، SettingsScreen، RafeeqSetupFlowScreen | ٦ | ✅ كلهم ورا ديالوج شرح |
| `ACCESS_FINE/COARSE_LOCATION` | FirstLaunchLocationSheet (شيت «تحديد الموقع» — اللقطة 001)، PrayerScreen، QiblaCompassScreen، DailyPrayerTimesSection، UserLocationProvider | ٥ | ✅ الشيت نفسه بيشرح قبل الطلب |
| `SCHEDULE_EXACT_ALARM` | بانر «اسمح بالمنبهات الدقيقة» في شاشة المواقيت + NotificationReliabilityManager | ٢ | ✅ البانر بيشرح |
| `USE_FULL_SCREEN_INTENT` | نفس البانر + إعدادات التطبيق | ٢ | ✅ |
| `ACCESS_NOTIFICATION_POLICY` | AppFocusManager (الوضع الصارم) | ١ | ✅ بيشرح قبل فتح الإعدادات |
| `AccessibilityService` | AppFocusManager + AccessibilityDisclosure | ١ | ✅ ديالوج إفصاح موجود |

---

## ٣) اللي اتعمل النهاردة

- **دايالوج إفصاح واحد مشترك**: `app/src/main/java/com/example/ui/components/PermissionDisclosure.kt`.
  بيشرح الإذن مرة واحدة لكل جهاز، وبعد الموافقة بينادي الـlauncher الأصلي — يعني مفيش تغيير في
  منطق النتيجة، بس شرح قبل الطلب زي ما سياسة جوجل بتطلب.
- **اتركّب على ٢٧ مدخل** في ١٨ ملف (كاميرا + ميكروفون). استبدال ميكانيكي:
  `launcher.launch(Manifest.permission.X)` ← `askX()`. المدخل الوحيد اللي لسه بيدوّر
  الإذن بنفسه هو `DofaatiCloudCohortChatPanel` لأنه أصلاً عنده دايالوج إفصاح خاص بيه.
- أهم مدخل اتصلّح: `DofaatiJoinBatchScreen` — كان بيطلب الكاميرا **أول ما الديالوج يفتح** من غير أي
  كلمة للمستخدم.

## ٤) اللي لسه

1. `KILL_BACKGROUND_PROCESSES` — توصية الخريطة نفسها: يتشال من المانيفست والكود. من أندرويد ١٤
   مابيقتلش عمليات فعليًا، وبيدّي إحساس زائف بالتحكم. **مش اتعمل** لأن الكود بيعتمد عليه في
   `AppFocusManager` ومحتاج تعديل مشترك.
2. `USE_FINGERPRINT` و`READ_GSERVICES` و`DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` — تتضاف لجدول
   `PERMISSIONS-MAP.md` (توثيق بس، مفيش كود).

## ٥) ملاحظة من جهاز الـQA

على إيمولاتور الـQA ظهر في شاشة App info: «Permissions: No permissions granted» — يعني التطبيق
فتح واشتغل من غير أي إذن وقت تشغيل. ده مطمّن (مش بيكسر)، بس معناه إن شاشات المواقيت والأذان
هتفضل تطلب الموقع والمنبهات أول ما المستخدم يدخلها.

## ٦) ملاحظة على الحساب

`PERMISSIONS-MAP.md` بيقول إن حساب المتصفح `bdalrhmnsfwtta@gmail.com` وإن إيميل التطبيق
`bdalrhmnsfwtmbrwkabrhymta@gmail.com`، ولازم المستخدم يحدد مين هيملك حساب المطوّر. لسه مفتوح.
