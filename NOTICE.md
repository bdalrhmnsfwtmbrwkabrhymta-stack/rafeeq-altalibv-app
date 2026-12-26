# NOTICE — إشعارات الطرف الثالث في تطبيق متعلم

تطبيق **متعلم** (Mutaalim) — `com.aistudio.rafiqaltalib.app.tlzqbp`

هذا الملف يسرد كل مكتبة ومكوّن ومحتوى من طرف ثالث داخل التطبيق، وترخيص كل واحد منها.
نفس البيانات موجودة داخل التطبيق في شاشة **«التراخيص مفتوحة المصدر»** (من `assets/licenses/third_party.json`)،
ونصوص التراخيص الكاملة في `licenses/` داخل المستودع و`app/src/main/assets/licenses/` داخل الحزمة.

## نطاق هذا الإشعار

- القائمة مبنية على الاعتماديات المعلنة فعليًا في `app/build.gradle.kts` و`gradle/libs.versions.toml`، مضافًا إليها المحتوى المرفق في `assets/` و`res/`.
- مكتبات أندرويد (AndroidX) وFirebase تُنشر تحت Apache-2.0، وهي الغالبية العظمى من الاعتماديات غير المباشرة أيضًا.
- مكتبات الاختبار فقط (JUnit، Robolectric، Roborazzi، AndroidX Test) لا تُشحن داخل التطبيق ولا تظهر للمستخدم.
- **نسخة المتجر** تختلف عن نسخة التوزيع المباشر في أربع نقاط: مكتبة إعلانات AdMob تُزال، خدمة Device Admin تُزال، وتسجيلات «الصلاة على النبي» غير المرخّصة تُستبعد، ووحدات المناهج المستخرجة من كتب الوزارة تُستبعد. النسختان تستخدمان نفس ملف NOTICE مع بيان الفرق.

## ١) المكتبات والمكوّنات البرمجية

### أساسيات أندرويد والواجهة

| المكوّن | الإصدار | الترخيص | حقوق النشر | الرابط |
|---|---|---|---|---|
| AndroidX Core (core-ktx) | 1.18.0 | Apache-2.0 | Copyright © The Android Open Source Project | https://developer.android.com/jetpack/androidx/releases/core |
| AndroidX Activity Compose | 1.10.1 | Apache-2.0 | Copyright © The Android Open Source Project | https://developer.android.com/jetpack/androidx/releases/activity |
| Jetpack Compose + Material 3 + أيقونات Material | BOM 2024.09.00 | Apache-2.0 | Copyright © The Android Open Source Project | https://developer.android.com/jetpack/compose |
| AndroidX Lifecycle | 2.8.7 | Apache-2.0 | Copyright © The Android Open Source Project | https://developer.android.com/jetpack/androidx/releases/lifecycle |
| Navigation Compose | 2.8.9 | Apache-2.0 | Copyright © The Android Open Source Project | https://developer.android.com/jetpack/androidx/releases/navigation |
| Room (runtime + compiler) | 2.7.0 | Apache-2.0 | Copyright © The Android Open Source Project | https://developer.android.com/jetpack/androidx/releases/room |
| DataStore Preferences | 1.1.7 | Apache-2.0 | Copyright © The Android Open Source Project | https://developer.android.com/jetpack/androidx/releases/datastore |
| CameraX (camera2, core, lifecycle, view) | 1.5.0 | Apache-2.0 | Copyright © The Android Open Source Project | https://developer.android.com/jetpack/androidx/releases/camera |
| AndroidX Security Crypto | 1.0.0 | Apache-2.0 | Copyright © The Android Open Source Project | https://developer.android.com/jetpack/androidx/releases/security |
| AndroidX Biometric | 1.1.0 | Apache-2.0 | Copyright © The Android Open Source Project | https://developer.android.com/jetpack/androidx/releases/biometric |
| WorkManager | 2.9.1 | Apache-2.0 | Copyright © The Android Open Source Project | https://developer.android.com/jetpack/androidx/releases/work |
| Media3 ExoPlayer + Media3 UI | 1.5.1 | Apache-2.0 | Copyright © The Android Open Source Project | https://developer.android.com/jetpack/androidx/releases/media3 |
| AndroidX Credentials + Google ID | 1.5.0 / 1.1.1 | Apache-2.0 | Copyright © The Android Open Source Project | https://developer.android.com/jetpack/androidx/releases/credentials |
| Kotlin Standard Library | 2.2.10 | Apache-2.0 | Copyright © JetBrains s.r.o. and Kotlin contributors | https://kotlinlang.org/ |

### جوجل وفايربيز

| المكوّن | الإصدار | الترخيص | حقوق النشر | الرابط |
|---|---|---|---|---|
| Firebase Android SDK (Auth, Firestore, Messaging, AI, App Check) | BoM 34.15.0 | Apache-2.0 | Copyright © Google LLC | https://firebase.google.com/docs/android/setup |
| Google ID (Credential Manager) | 1.1.1 | Apache-2.0 | Copyright © Google LLC | https://developers.google.com/identity |
| Google ML Kit — Text Recognition (on-device) | 19.0.1 | Google APIs Terms | Copyright © Google LLC | https://developers.google.com/ml-kit/terms |
| Google Mobile Ads (AdMob) SDK | 23.6.0 | Google APIs Terms | Copyright © Google LLC | https://developers.google.com/admob/android/quick-start |

### شبكة وبيانات

| المكوّن | الإصدار | الترخيص | حقوق النشر | الرابط |
|---|---|---|---|---|
| OkHttp + Logging Interceptor | 4.10.0 | Apache-2.0 | Copyright © Square, Inc. | https://square.github.io/okhttp/ |
| Retrofit + Moshi Converter | 2.12.0 | Apache-2.0 | Copyright © Square, Inc. | https://square.github.io/retrofit/ |
| Moshi | 1.15.2 | Apache-2.0 | Copyright © Square, Inc. | https://github.com/square/moshi |
| Kotlin Coroutines | 1.10.2 | Apache-2.0 | Copyright © JetBrains s.r.o. | https://github.com/Kotlin/kotlinx.coroutines |

### صور ووسائط وباركود

| المكوّن | الإصدار | الترخيص | حقوق النشر | الرابط |
|---|---|---|---|---|
| Coil (compose) | 2.7.0 | Apache-2.0 | Copyright © Coil Contributors | https://coil-kt.github.io/coil/ |
| ZXing Core | 3.5.3 | Apache-2.0 | Copyright © ZXing Authors | https://github.com/zxing/zxing |

### مستندات و OCR

| المكوّن | الإصدار | الترخيص | حقوق النشر | الرابط |
|---|---|---|---|---|
| PdfBox-Android | 2.0.27.0 | Apache-2.0 | Copyright © Tom Roush and Apache PDFBox contributors | https://github.com/TomRoush/PdfBox-Android |
| Tesseract4Android | 4.9.0 | Apache-2.0 | Copyright © Adaptech s.r.o. | https://github.com/adaptech-cz/Tesseract4Android |
| Tesseract OCR engine + traineddata | 4.x | Apache-2.0 | Copyright © Tesseract OCR contributors | https://github.com/tesseract-ocr/tesseract |

### صوت ومكالمات

| المكوّن | الإصدار | الترخيص | حقوق النشر | الرابط |
|---|---|---|---|---|
| WebRTC SDK for Android | 125.6422.07 | BSD-3-Clause | Copyright © WebRTC project authors | https://github.com/webrtc-sdk/webrtc |

### إسلاميات وحساب المواقيت

| المكوّن | الإصدار | الترخيص | حقوق النشر | الرابط |
|---|---|---|---|---|
| Batoulapps Adhan | 1.2.1 | MIT | Copyright © Batoul Apps | https://github.com/batoulapps/adhan-kotlin |

### محتوى ومكتبات مدمجة

| المكوّن | الإصدار | الترخيص | حقوق النشر | الرابط |
|---|---|---|---|---|
| math.js | 14.x | Apache-2.0 | Copyright © Math.js contributors | https://mathjs.org/ |
| Nerdamer (core + Algebra + Calculus + Solve) | 1.1.x | MIT | Copyright © Martin Donk | https://github.com/jiggzson/nerdamer |
| خط Alexandria | — | OFL-1.1 | Copyright © The Alexandria Project Authors | https://fonts.google.com/specimen/Alexandria |
| خط Amiri Quran (نص المصحف) | Amiri Quran (Google Fonts) | OFL-1.1 | Copyright © The Amiri Quran Project Authors | https://github.com/aliftype/amiri |
| Compact Dictionaries (بيانات JSON) | — | MIT | Copyright © tdulcet and dictionary contributors | https://github.com/tdulcet/compact-dictionaries |

## ٢) المحتوى الديني والمحتوى المرفق

### نص القرآن الكريم

- **الترخيص/الحالة:** CC BY 3.0 (Tanzil Quran Text)
- **المصدر:** https://tanzil.net/docs/text_license
- **حقوق النشر:** Tanzil Quran Text — Copyright (C) 2007-2021 Tanzil Project — License: Creative Commons Attribution 3.0 — https://tanzil.net
- نص المصحف العثماني كما هو من مشروع تنزيل (نسخة 1.1، فبراير 2021)، ملف uthmani الرسمي بدون أي تعديل. sha256 لملف النص: a0d9cd3755df1570c14a3a2c226b401ede4e4d12df44655f5873c0e1924bdd38. منشور تحت رخصة Creative Commons Attribution 3.0: يسمح بالنسخ والتوزيع الحرفي والاستخدام في أي تطبيق (تجاريًا أو غير تجاري) بشرط ذكر المصدر والرابط وإدراج إشعار حقوق النشر، ومنع تغيير النص. النص في التطبيق لم يُغيَّر.

### تلاوات القرآن (AlQuran Cloud و EveryAyah)

- **الترخيص/الحالة:** شروط AlQuran Cloud: بث التلاوات للاستخدام الشخصي والتعليمي
- **المصدر:** https://alquran.cloud/terms-and-conditions
- **حقوق النشر:** التلاوات: مشاري راشد العفاسي، محمد صديق المنشاوي
- التلاوات تُبث من cdn.islamic.network و everyayah.com (مشاري العفاسي، محمد صديق المنشاوي). شروط AlQuran Cloud (نسخة ١٣ نوفمبر ٢٠٢٦) بتسمح بالبث والدمج والتحميل للتلاوات للاستخدام الشخصي والتعليمي، وبتحمّل مسؤولية ذكر أسماء القراء، وبتنبّه إن القراء ممكن يطلبوا إزالة تلاواتهم لو التطبيق بقى منتجًا تجاريًا. متعلم مجاني وبدون إعلانات ومحتواه تعليمي، فده يقع داخل نطاق الشروط.

### تسجيل الأذان المدمج (أوف لاين)

- **الملف:** `res/raw/adhan_makkah_2011.mp3` — أذان المغرب بالحرم المكي
- **الترخيص/الحالة:** CC0 1.0 (ملك عام)
- **المصدر:** https://archive.org/details/2ndFeb2011MakkahMaghribAzan
- **حقوق النشر:** forrecordings — CC0 1.0 via Internet Archive
- الملف الأصلي على archive.org اتحوّل إلى MP3 بجودة 192 kbps (44.1 kHz، ستيريو) قبل الضم. CC0 مابيلزمش ذكر المؤلف، والمعلومة دي مكتوبة للتوثيق وللشفافية.
- **قبل كده** كانت الحزمة فيها تلات ملفات أذان بأسماء تلات مؤذنين، وكلها كانت **نفس التسجيل بالبايت** (نفس sha256) ومكتوب عليها 320 kbps وهي 96 kbps. اتشالوا كلهم.

### مكتبة أصوات الأذان (١٨ صوت — تنزيل اختياري)

- كل صوت في المكتبة معروض في التطبيق بمؤلفه ورخصته ورابط ترخيصه ورابط مصدره، ومن شيت «الترخيص والمصدر» تحت كل صوت — قبل التنزيل.
- التراخيص: CC0 1.0 · Public Domain Mark 1.0 · CC BY 3.0 · CC BY 4.0 · CC BY-SA 4.0 — التفاصيل الكاملة لكل صوت في `store/CONTENT-LICENSES.md` وفي الكتالوج نفسه.
- الملفات الأصلية كانت WAV/FLAC/OGG واتحوّلت إلى MP3 192 kbps، وده مذكور في شيت الكريدت لكل صوت فيه تحويل.
- الأصوات مستضافة كـassets على GitHub Releases في الريبو ده (tag: `adhan-library-v1`).

### الصلاة على النبي (تسجيلات صوتية)

- **الترخيص/الحالة:** غير مرخّصة — تُزال من نسخة المتجر
- **المصدر:** https://archive.org/
- **حقوق النشر:** —
- التسجيلات الأربعة الحالية مأخوذة من نسخ مرفوعة على archive.org وأحدها مُعاد تحريره من mp3cut.net، وكلها بدون ترخيص. تُستبعد من نسخة المتجر، والميزة تفضل في نسخة التوزيع المباشر أو لو صوّرها المستخدم بنفسه.

### محتوى المناهج الدراسية

- **الترخيص/الحالة:** محتوى كتب وزارة التربية والتعليم — مستبعد من نسخة المتجر
- **المصدر:** https://moe.gov.eg/
- **حقوق النشر:** وزارة التربية والتعليم المصرية
- وحدات المنهج (assets/curriculum) مستخرجة من كتب الوزارة المصرية. الكتب محمية بحقوق نشر، فالقرار: تُستبعد من نسخة المتجر نهائيًا وتفضل في نسخة التوزيع المباشر بس.

### نصوص أذكار الصباح والمساء والأدعية والأذكار المأثورة

- **الترخيص/الحالة:** نصوص مأثورة (ملك عام) — لا تخضع لترخيص
- **المصدر:** https://sunnah.com/
- **حقوق النشر:** نصوص مأثورة — لا حقوق نشر
- نصوص الأذكار والأدعية المذكورة في التطبيق نصوص شرعية مأثورة من القرآن والسنة، وملكيتها العامة لا تتطلب ترخيصًا. المطلوب فقط دقة النقل، وقد راجعنا النصوص وحدّدنا المواضع الناقصة.

### أسماء الله الحسنى (٩٩ اسمًا) وشرحها

- **الترخيص/الحالة:** محتوى ديني عام (ملك عام)
- **المصدر:** https://quran.com/
- **حقوق النشر:** محتوى ديني عام — لا حقوق نشر
- قائمة الأسماء التسعة والتسعين مع شرح مختصر وآية لكل اسم. القائمة والنصوص الشرعية ملك عام، والآيات من نص القرآن المذكور أعلاه.

### مواقيت الصلاة والقبلة (AlAdhan API)

- **الترخيص/الحالة:** شروط Islamic Network — استخدام مجاني مع الإسناد
- **المصدر:** https://aladhan.com/prayer-times-api
- **حقوق النشر:** Islamic Network — https://aladhan.com
- المواقيت بتتحسب محليًا بمكتبة Adhan، وأحيانًا بتُطلب من واجهة api.aladhan.com (ضمن Islamic Network). الشروط: الخدمة مجانية بدون مفتاح، مع الإسناد واحترام حدود الطلبات. الإسناد مذكور هنا وفي شاشة التراخيص.

### أصوات نطق الإنجليزية (٩٤٢ ملفًا)

- **الترخيص/الحالة:** مولّدة عبر Google Translate TTS — غير مسموح
- **المصدر:** https://github.com/
- **حقوق النشر:** Google Translate TTS — غير مرخّص للتضمين
- ملفات النطق في assets/english مولّدة بسكربت tools/gen_english_audio.py عبر نقطة translate.google.com/translate_tts، وده استخدام غير رسمي لخدمة جوجل خارج شروطها. مطلوب استبدالها قبل النشر: صوت الجهاز (Android TTS)، أو أصوات من ويكيميديا (CC BY-SA)، أو مزوّد TTS بترخيص.

### شعار متعلم والأيقونة (app_icon_logo، ic_launcher_art، ic_student_logo، splash_*)

- **الترخيص/الحالة:** إنتاج داخلي / مولَّد
- **المصدر:** —
- **حقوق النشر:** عبد الرحمن صفوت
- شعار التطبيق وصور السبلاش والوورد-مارك، منتجة للمشروع ولا تحمل حقوق طرف ثالث.

### الشخصيات الكرتونية (img_char_front_* و img_char_back_* — ١٢ صورة)

- **الترخيص/الحالة:** إنتاج داخلي / مولَّد
- **المصدر:** —
- **حقوق النشر:** عبد الرحمن صفوت
- شخصيات القعدة بوضعياتها الأمامية والخلفية، مولّدة للمشروع.

### كروت الواجهة وشاشات الترحيب (img_card_* و img_onboard_* و notebook_mascot و daily_letter_heart)

- **الترخيص/الحالة:** إنتاج داخلي / مولَّد
- **المصدر:** —
- **حقوق النشر:** عبد الرحمن صفوت
- صور الكروت والشاشات التعريفية، مولّدة للمشروع.

### خلفيات الألعاب (img_stage01..20، img_extra_*، games_art/*، img_obs_*_3d، img_coin_gold_3d)

- **الترخيص/الحالة:** إنتاج داخلي / مولَّد
- **المصدر:** —
- **حقوق النشر:** عبد الرحمن صفوت
- ٣٥ صورة لمراحل الألعاب والبيئات، مولّدة للمشروع.

### قطع الشطرنج (assets/chess — ١٢ صورة)

- **الترخيص/الحالة:** CC BY-SA 3.0
- **المصدر:** مجموعة قطع الشطرنج «Cburnett» — ويكيميديا كومنز: <https://commons.wikimedia.org/wiki/Category:SVG_chess_pieces>
- **حقوق النشر:** Cburnett (2005)، مساهمو ويكيميديا كومنز
- ١٢ صورة PNG (٦ قطع أبيض و٦ أسود) مأخوذة من ملفات SVG الأصلية للمجموعة ومحوّلة إلى PNG بمقاس ٥١٢×٥١٢ بدون أي تعديل في الرسم نفسه. الأسماء `light_*.png` و`dark_*.png` زي ما هي عشان الكود مايتغيّرش.
- **نص الرخصة:** <https://creativecommons.org/licenses/by-sa/3.0/> — الإسناد مطلوب، وأي عمل مشتق من الرسم يتوزّع بنفس الرخصة.
- **ملاحظة:** الصورة `board_surface.jpg` اللي كانت في نفس المجلد اتشالت لأنها مش مستخدمة في الكود ومصدرها غير موثّق.

### خلفيات المساجد (bg_mosque_* و img_mosque_*)

- **الترخيص/الحالة:** إنتاج داخلي / مولَّد
- **المصدر:** —
- **حقوق النشر:** عبد الرحمن صفوت
- عشر صور مساجد (`bg_mosque_*` ستة و`img_mosque_*` أربعة) مرسومة برمجيًا (PIL) بنفس أبعاد الملفات القديمة بالظبط، عشان تتشال أي صورة مصدرها غير موثّق (كانت فيها صور بختم Picasa وبيانات Google 2016). مفيش أي صورة من الويب في المجموعة.

### Firebase (Auth، Firestore، Cloud Messaging، AI Logic، App Check)

- **الترخيص/الحالة:** Firebase / Google APIs Terms of Service
- **المصدر:** https://firebase.google.com/terms
- **حقوق النشر:** Google LLC
- بنية التطبيق السحابية: تسجيل الدخول، قاعدة البيانات، الإشعارات، والذكاء الاصطناعي. الخدمة من جوجل والبيانات على خوادمها.

### Google Gemini (عبر Firebase AI Logic)

- **الترخيص/الحالة:** Google APIs Terms of Service + شروط Gemini API
- **المصدر:** https://ai.google.dev/gemini-api/terms
- **حقوق النشر:** Google LLC
- مزوّد الذكاء الاصطناعي وراء «فهيم» وتفريغ المحاضرات. نص سؤال المستخدم بيتحول للموديل لتوليد الرد، والاستخدام يخضع لشروط Gemini API الإضافية.

### Google Play services و ML Kit

- **الترخيص/الحالة:** Google APIs Terms of Service
- **المصدر:** https://developers.google.com/android/guides/overview
- **حقوق النشر:** Google LLC
- خدمات جوجل على الجهاز: قراءة النصوص من الصور (ML Kit) ومكوّنات المنصة.

### AlQuran Cloud / Islamic Network (تلاوات وواجهات)

- **الترخيص/الحالة:** شروط Islamic Network — استخدام مجاني مع الإسناد
- **المصدر:** https://alquran.cloud/terms-and-conditions
- **حقوق النشر:** Islamic Network
- بث التلاوات وواجهات القرآن. الشروط: مجاني بدون مفتاح، مع ذكر المصدر وأسماء القراء، وبث للاستخدام الشخصي والتعليمي.

### AlAdhan (مواقيت الصلاة)

- **الترخيص/الحالة:** شروط Islamic Network — استخدام مجاني مع الإسناد
- **المصدر:** https://aladhan.com/prayer-times-api
- **حقوق النشر:** Islamic Network
- واجهة حساب مواقيت الصلاة من إحداثيات الموقع.

### Tailscale (شبكة الوصول لخادم المالك)

- **الترخيص/الحالة:** BSD-3-Clause (العميل) + شروط خدمة Tailscale
- **المصدر:** https://tailscale.com/
- **حقوق النشر:** Tailscale Inc.
- يُستخدم للوصول لخادم التطبيق الخاص بالمالك في نسخة التوزيع المباشر. نسخة المتجر لا تعتمد عليه: التخزين بيعمل على Firebase ومتغيرات البناء بتقفل مسار السيرفر.

### الصور والرسومات والأصوات المدمجة

- **الترخيص/الحالة:** إنتاج داخلي / مولَّد بالذكاء الاصطناعي
- **المصدر:** —
- **حقوق النشر:** عبد الرحمن صفوت
- صور الشخصيات (qaada_*)، خلفيات المساجد، صور الكروت، وأصوات الأزكار — كلها منتجة للمشروع أو مولّدة، ماعدا التسجيلات الصوتية المذكورة أعلاه.

## ٣) نصوص التراخيص الكاملة

| الترخيص | الملف |
|---|---|
| Apache License 2.0 | [`licenses/Apache-2.0.txt`](licenses/Apache-2.0.txt) |
| MIT License | [`licenses/MIT.txt`](licenses/MIT.txt) |
| BSD 3-Clause | [`licenses/BSD-3-Clause.txt`](licenses/BSD-3-Clause.txt) |
| SIL Open Font License 1.1 | [`licenses/OFL-1.1.txt`](licenses/OFL-1.1.txt) |

## ٤) إشعارات مطلوبة نصًا

**Apache License 2.0** — المكوّنات المرخّصة بهذا الترخيص تُستخدم وفق شروط الترخيص، ونصّه الكامل في `licenses/Apache-2.0.txt`. لا يوجد في التطبيق أي تعديل على ملفات تلك المكتبات، ولا إعادة توزيع لأسماء علاماتها التجارية.

**SIL Open Font License 1.1** — خط Alexandria مضمّن كملفات خط دون تعديل، ويجوز تضمينه ودمجه في تطبيق طالما لم يُبع الخط منفردًا. نص الترخيص في `licenses/OFL-1.1.txt`.

**SIL Open Font License 1.1 — Amiri Quran** — ملف `res/font/amiri_quran.ttf` (AmiriQuran-Regular.ttf) مضمّن كما هو بدون تعديل، وهو الخط اللي بيترسم بيه نص المصحف. الرخصة OFL 1.1 تسمح بالتضمين في تطبيق مع الإسناد وعدم بيع الخط منفردًا. نص الترخيص في `assets/licenses/OFL-1.1.txt`.

**Creative Commons BY 3.0** — تسجيل الأذان المستخدم في نسخة المتجر منشور تحت CC BY 3.0، والإسناد مذكور أعلاه وفي شاشة التراخيص داخل التطبيق.

**Tanzil Quran Text (CC BY 3.0)** — النص القرآني في التطبيق من مشروع تنزيل، منشور تحت رخصة المشاع الإبداعي Attribution 3.0.
شروط الرخصة كما نشرها المشروع: النسخ والتوزيع الحرفي مسموح، والاستخدام في أي موقع أو تطبيق مسموح (تجاريًا أو غير تجاري) بشرط ذكر المصدر
ورابط tanzil.net، وإدراج إشعار حقوق النشر في كل نسخة وفي أي ملف مشتق، و**تغيير النص ممنوع**.
إشعار حقوق النشر الكامل:

```
Tanzil Quran Text
Copyright (C) 2007-2021 Tanzil Project
License: Creative Commons Attribution 3.0

This copy of the Quran text is carefully produced, highly verified and
continuously monitored by a group of specialists in Tanzil Project.
```

المصدر: https://tanzil.net — نسخة النص 1.1 (فبراير 2021).

## ٥) تحديث هذا الملف

أي إضافة مكتبة أو محتوى جديد لازم يقابلها سطر هنا وفي `third_party.json`. الشاشة داخل التطبيق تقرأ نفس الملف، فالتحديث في مكان واحد يكفي.
