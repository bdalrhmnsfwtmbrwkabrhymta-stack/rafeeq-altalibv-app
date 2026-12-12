# ARCHITECTURE — مُتعلِّم

## نظرة عامة

تطبيق أندرويد واحد (Kotlin + Jetpack Compose)، بلا خادم خاص: Firebase للدفعات والشات، وWorkManager
للعمل في الخلفية، ومحرك تحميل داخلي يعتمد على yt-dlp وffmpeg وQuickJS مدمجين في `assets/`.

```
app/src/main/java/
  com/hawas/study/rafid/
    ui/            الشاشات (Compose) والتصميم: theme/Color.kt, theme/Type.kt, screens/
    data/          قاعدة البيانات (Room): rafid_downloads, الدفعات, الإعدادات
    worker/        WorkManager: RafidDownloadWorker, RafidDownloadExecutor, DownloadQueueManager
    engine/        حفظ الملفات في MediaStore (RafidMediaStoreSaver)
  com/example/download/
    core/resolver/ استخلاص الروابط: YouTube, NewPipe, بوابات اجتماعية, UnifiedMediaResolver
    core/downloader/ SegmentedDownloadEngine (HTTP متعدد الاتصالات)
    core/updater/  تحديث محرك الاستخلاص (yt-dlp) وتثبيت النسخة المدمجة
    core/media/    MediaMergeEngine (دمج الصورة والصوت بـMediaMuxer)
    SmartDownloadManager.kt
```

## مسار التحميل (الحالة الراهنة)

1. `RafidDownloadWorker` يلتقط صفًّا من الطابور ويستدعي `RafidDownloadExecutor`.
2. `AndroidYtDlpGateway.ensureInitialized()` يهيّئ `youtubedl-android` ثم يثبّت نسخة yt-dlp المدمجة،
   ويهيّئ ffmpeg وQuickJS. فشل هذه الخطوة = رسالة `ENGINE_UPDATE_FAILED`.
3. الاستخلاص: `UnifiedMediaResolver` يجرّب البوابات بالترتيب. يوتيوب عبر yt-dlp (تمريرة صورة، ثم
   تمريرة صوت، ثم دمج داخلي بـMediaMuxer بلا إعادة ترميز).
4. `YtDlpStallWatch` يراقب تقدّم البايتات: نافذة ٣٠ ثانية بعد أول بايت، و٢٤٠ ثانية قبل أول بايت،
   ويقتل عملية yt-dlp عند التوقف ليقرر المسار: إعادة محاولة، ثم خطأ واضح.
5. الحفظ في `Download/رسالة` عبر MediaStore، ثم إشعار مكتمل.

## التصميم

`ui/theme/Color.kt` و`Type.kt` هما المصدر الوحيد للألوان والخطوط. لكل قسم لوحته. الصور المولَّدة
في `assets/` (`games_art/`, `chess/`) هي المعيار البصري.

## البناء والنشر

- GitHub Actions (`.github/workflows/build-apk.yml`): بناء debug على كل دفعة، release بدفعة `[release]`
  أو من الجدول، ومشي على المحاكي بدفعة `[walk]`.
- التوقيع بـ`debug.keystore` في الجذر (بصمته مسجَّلة في Firebase).
- `versionCode` من رقم تشغيل الـCI.

## نقاط الضعف المعروفة

- مسار يوتيوب يعتمد على yt-dlp على الجهاز: بطيء في أول استخلاص، ومعرّض لرد يوتيوب، والتحديث الذاتي
  كان على المسار الحرج للتحميل (انظر ADR-0002).
- المحاكي x86_64 لا يستطيع تشغيل ffmpeg المدمج (ARM64)، فبعض مسارات التحميل لا تُختبر إلا على جهاز.
