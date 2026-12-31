
## أصول غير مستخدمة — مرشحة للحذف (قرار المالك)

فحص آلي لكل ملف في `res/drawable-nodpi` و`res/drawable`: أي ملف صفر مراجع له في `app/src` (كود + XML + `@drawable/`). اتحقق كمان من `getIdentifier`: بيبني `video_mosque_*` من `raw`، مش `img_mosque_*`.

| الملف | الحجم | ملاحظة |
|---|---|---|
| `splash_spark.png` | 300KB | السبلاش بيستخدم `splash_mutaalim` |
| `splash_wordmark.png` | 110KB | صفر مراجع |
| `img_mosque_fajr.jpg` · `img_mosque_asr.jpg` · `img_mosque_maghrib.jpg` · `img_mosque_sunrise.jpg` | 248KB | المستخدم فعلًا `bg_mosque_*` (`RealisticAnimatedMosqueBackground.kt:49-54`) |
| **الإجمالي** | **658KB** | **متشالش** — مسجّل هنا كمرشح |

## البانر الرئيسي (study_hero_banner)

الهيرو = **قص من الصورة الأصلية**، المنطقة `x=380..1376 y=0..265`، مفيش نص.
الأصل كان فيه نص إنجليزي محروق على كعوب الكتب وشاشة لابتوب وهمية («Learning Resources»، «Quick Links»، «Modern Design») وكلمة «Islam & Goddess» على كعب كتاب. الترقيع بفلتر متوسط طلّع بقعة مموّهة باينة، فالقص هو الحل الوحيد.
المقاس 1376×366 (نسبة ٣٫٧:١)، الحجم 1,044KB → 139KB.

## المستودعات

- **`/workspace/app/repo3` = نسخة العمل الحالية** (clone نضيف من `audit-15day`، `git fsck --full` نضيف، HEAD `caa9cca0`).
- **`/workspace/app/repo2` = للقراءة فقط.** كان بيطلّع `inflate: data stream error` (أوبجكتس تالفة)، و`git gc` كان حل مؤقت.
- **`/workspace/app/repo` = تالف، متستخدمش.**
- كل الباتشات `BATCH-01..05` اتحققت بسلسلة `git am` على worktree نضيف من `352974d7` → **٢٩ كوميت**.
