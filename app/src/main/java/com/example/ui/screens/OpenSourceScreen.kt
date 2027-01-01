package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.automirrored.filled.ArrowBack

/**
 * شاشة التراخيص مفتوحة المصدر.
 *
 * المحتوى مكتوب هنا كبيانات، ومطابق لملف `assets/licenses/third_party.json`
 * وملف `NOTICE.md` في المستودع. نصوص التراخيص الكاملة تُقرأ من `assets/licenses/`.
 */
data class OpenSourceResource(
    val title: String,
    val category: String,
    val version: String,
    val description: String,
    val url: String,
    val license: String,
    val licenseFile: String,
    val copyright: String
)

private val OPEN_SOURCE_RESOURCES = listOf(
    OpenSourceResource(
        title = "AndroidX Core (core-ktx)",
        category = "أساسيات أندرويد والواجهة",
        version = "1.18.0",
        description = "أساسيات متوافقة مع إصدارات أندرويد المختلفة.",
        url = "https://developer.android.com/jetpack/androidx/releases/core",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © The Android Open Source Project"
    ),
    OpenSourceResource(
        title = "AndroidX Activity Compose",
        category = "أساسيات أندرويد والواجهة",
        version = "1.10.1",
        description = "ربط واجهات Compose بدورة حياة الشاشة.",
        url = "https://developer.android.com/jetpack/androidx/releases/activity",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © The Android Open Source Project"
    ),
    OpenSourceResource(
        title = "Jetpack Compose + Material 3 + أيقونات Material",
        category = "أساسيات أندرويد والواجهة",
        version = "BOM 2024.09.00",
        description = "كل واجهات التطبيق مبنية بـCompose ومكتبة Material 3 وأيقونات Material.",
        url = "https://developer.android.com/jetpack/compose",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © The Android Open Source Project"
    ),
    OpenSourceResource(
        title = "AndroidX Lifecycle",
        category = "أساسيات أندرويد والواجهة",
        version = "2.8.7",
        description = "إدارة حالة الشاشات ودورة حياتها.",
        url = "https://developer.android.com/jetpack/androidx/releases/lifecycle",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © The Android Open Source Project"
    ),
    OpenSourceResource(
        title = "Navigation Compose",
        category = "أساسيات أندرويد والواجهة",
        version = "2.8.9",
        description = "التنقل بين شاشات التطبيق.",
        url = "https://developer.android.com/jetpack/androidx/releases/navigation",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © The Android Open Source Project"
    ),
    OpenSourceResource(
        title = "Room (runtime + compiler)",
        category = "أساسيات أندرويد والواجهة",
        version = "2.7.0",
        description = "قاعدة بيانات محلية للبيانات المخزّنة على الجهاز.",
        url = "https://developer.android.com/jetpack/androidx/releases/room",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © The Android Open Source Project"
    ),
    OpenSourceResource(
        title = "DataStore Preferences",
        category = "أساسيات أندرويد والواجهة",
        version = "1.1.7",
        description = "حفظ إعدادات المستخدم على الجهاز.",
        url = "https://developer.android.com/jetpack/androidx/releases/datastore",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © The Android Open Source Project"
    ),
    OpenSourceResource(
        title = "CameraX (camera2, core, lifecycle, view)",
        category = "أساسيات أندرويد والواجهة",
        version = "1.5.0",
        description = "الكاميرا لمسح الأوراق والباركود.",
        url = "https://developer.android.com/jetpack/androidx/releases/camera",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © The Android Open Source Project"
    ),
    OpenSourceResource(
        title = "AndroidX Security Crypto",
        category = "أساسيات أندرويد والواجهة",
        version = "1.0.0",
        description = "تشفير بيانات الدخول المحفوظة على الجهاز.",
        url = "https://developer.android.com/jetpack/androidx/releases/security",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © The Android Open Source Project"
    ),
    OpenSourceResource(
        title = "AndroidX Biometric",
        category = "أساسيات أندرويد والواجهة",
        version = "1.1.0",
        description = "فتح التطبيق بالبصمة أو قفل الشاشة.",
        url = "https://developer.android.com/jetpack/androidx/releases/biometric",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © The Android Open Source Project"
    ),
    OpenSourceResource(
        title = "WorkManager",
        category = "أساسيات أندرويد والواجهة",
        version = "2.9.1",
        description = "مهام الخلفية المجدولة.",
        url = "https://developer.android.com/jetpack/androidx/releases/work",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © The Android Open Source Project"
    ),
    OpenSourceResource(
        title = "Media3 ExoPlayer + Media3 UI",
        category = "أساسيات أندرويد والواجهة",
        version = "1.5.1",
        description = "تشغيل الصوت والفيديو داخل التطبيق.",
        url = "https://developer.android.com/jetpack/androidx/releases/media3",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © The Android Open Source Project"
    ),
    OpenSourceResource(
        title = "AndroidX Credentials + Google ID",
        category = "أساسيات أندرويد والواجهة",
        version = "1.5.0 / 1.1.1",
        description = "تسجيل الدخول بحساب جوجل.",
        url = "https://developer.android.com/jetpack/androidx/releases/credentials",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © The Android Open Source Project"
    ),
    OpenSourceResource(
        title = "Kotlin Standard Library",
        category = "أساسيات أندرويد والواجهة",
        version = "2.2.10",
        description = "لغة كتابة التطبيق ومكتبتها القياسية.",
        url = "https://kotlinlang.org/",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © JetBrains s.r.o. and Kotlin contributors"
    ),
    OpenSourceResource(
        title = "Firebase Android SDK (Auth, Firestore, Messaging, AI, App Check)",
        category = "جوجل وفايربيز",
        version = "BoM 34.15.0",
        description = "تسجيل الدخول، قاعدة البيانات السحابية، الإشعارات، وخدمات الذكاء الاصطناعي.",
        url = "https://firebase.google.com/docs/android/setup",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © Google LLC"
    ),
    OpenSourceResource(
        title = "Google ID (Credential Manager)",
        category = "جوجل وفايربيز",
        version = "1.1.1",
        description = "زر تسجيل الدخول بحساب جوجل.",
        url = "https://developers.google.com/identity",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © Google LLC"
    ),
    OpenSourceResource(
        title = "Google ML Kit — Text Recognition (on-device)",
        category = "جوجل وفايربيز",
        version = "19.0.1",
        description = "قراءة النصوص من الصور على الجهاز نفسه. مكوّن من جوجل ومش مفتوح المصدر، ويخضع لشروط جوجل.",
        url = "https://developers.google.com/ml-kit/terms",
        license = "Google APIs Terms",
        licenseFile = "",
        copyright = "Copyright © Google LLC"
    ),
    OpenSourceResource(
        title = "Google Mobile Ads (AdMob) SDK",
        category = "جوجل وفايربيز",
        version = "23.6.0",
        description = "مكتبة إعلانات جوجل. موجودة في كود التوزيع المباشر ومقفولة، وتُزال بالكامل من نسخة المتجر.",
        url = "https://developers.google.com/admob/android/quick-start",
        license = "Google APIs Terms",
        licenseFile = "",
        copyright = "Copyright © Google LLC"
    ),
    OpenSourceResource(
        title = "OkHttp + Logging Interceptor",
        category = "شبكة وبيانات",
        version = "4.10.0",
        description = "عميل HTTP للتطبيق.",
        url = "https://square.github.io/okhttp/",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © Square, Inc."
    ),
    OpenSourceResource(
        title = "Retrofit + Moshi Converter",
        category = "شبكة وبيانات",
        version = "2.12.0",
        description = "نداءات الشبكة.",
        url = "https://square.github.io/retrofit/",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © Square, Inc."
    ),
    OpenSourceResource(
        title = "Moshi",
        category = "شبكة وبيانات",
        version = "1.15.2",
        description = "تحويل JSON لكائنات.",
        url = "https://github.com/square/moshi",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © Square, Inc."
    ),
    OpenSourceResource(
        title = "Kotlin Coroutines",
        category = "شبكة وبيانات",
        version = "1.10.2",
        description = "العمليات غير المتزامنة.",
        url = "https://github.com/Kotlin/kotlinx.coroutines",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © JetBrains s.r.o."
    ),
    OpenSourceResource(
        title = "Coil (compose)",
        category = "صور ووسائط وباركود",
        version = "2.7.0",
        description = "تحميل وعرض الصور.",
        url = "https://coil-kt.github.io/coil/",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © Coil Contributors"
    ),
    OpenSourceResource(
        title = "ZXing Core",
        category = "صور ووسائط وباركود",
        version = "3.5.3",
        description = "توليد وقراءة الباركود وQR.",
        url = "https://github.com/zxing/zxing",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © ZXing Authors"
    ),
    OpenSourceResource(
        title = "PdfBox-Android",
        category = "مستندات و OCR",
        version = "2.0.27.0",
        description = "قراءة وتعديل ملفات PDF داخل التطبيق.",
        url = "https://github.com/TomRoush/PdfBox-Android",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © Tom Roush and Apache PDFBox contributors"
    ),
    OpenSourceResource(
        title = "Tesseract4Android",
        category = "مستندات و OCR",
        version = "4.9.0",
        description = "تشغيل OCR على الجهاز (Tesseract).",
        url = "https://github.com/adaptech-cz/Tesseract4Android",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © Adaptech s.r.o."
    ),
    OpenSourceResource(
        title = "Tesseract OCR engine + traineddata",
        category = "مستندات و OCR",
        version = "4.x",
        description = "محرك OCR وملفات اللغة العربية والإنجليزية.",
        url = "https://github.com/tesseract-ocr/tesseract",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © Tesseract OCR contributors"
    ),
    OpenSourceResource(
        title = "WebRTC SDK for Android",
        category = "صوت ومكالمات",
        version = "125.6422.07",
        description = "المكالمات الصوتية بين الطلبة داخل الدفعة.",
        url = "https://github.com/webrtc-sdk/webrtc",
        license = "BSD-3-Clause",
        licenseFile = "BSD-3-Clause.txt",
        copyright = "Copyright © WebRTC project authors"
    ),
    OpenSourceResource(
        title = "Batoulapps Adhan",
        category = "إسلاميات وحساب المواقيت",
        version = "1.2.1",
        description = "حساب مواقيت الصلاة واتجاه القبلة.",
        url = "https://github.com/batoulapps/adhan-kotlin",
        license = "MIT",
        licenseFile = "MIT.txt",
        copyright = "Copyright © Batoul Apps"
    ),
    OpenSourceResource(
        title = "math.js",
        category = "محتوى ومكتبات مدمجة",
        version = "14.x",
        description = "محرك الرياضيات في الحاسبة وأدوات الحل.",
        url = "https://mathjs.org/",
        license = "Apache-2.0",
        licenseFile = "Apache-2.0.txt",
        copyright = "Copyright © Math.js contributors"
    ),
    OpenSourceResource(
        title = "Nerdamer (core + Algebra + Calculus + Solve)",
        category = "محتوى ومكتبات مدمجة",
        version = "1.1.x",
        description = "حل المعادلات والتفاضل والتكامل.",
        url = "https://github.com/jiggzson/nerdamer",
        license = "MIT",
        licenseFile = "MIT.txt",
        copyright = "Copyright © Martin Donk"
    ),
    OpenSourceResource(
        title = "خط Alexandria",
        category = "محتوى ومكتبات مدمجة",
        version = "—",
        description = "خط التطبيق الأساسي (عربي ولاتيني).",
        url = "https://fonts.google.com/specimen/Alexandria",
        license = "OFL-1.1",
        licenseFile = "OFL-1.1.txt",
        copyright = "Copyright © The Alexandria Project Authors"
    ),
    OpenSourceResource(
        title = "خط Amiri Quran (نص المصحف)",
        category = "محتوى ومكتبات مدمجة",
        version = "Amiri Quran (Google Fonts)",
        description = "خط المصحف المستخدم في رسم النص القرآني (res/font/amiri_quran.ttf)، مضمّن كما هو بدون تعديل.",
        url = "https://github.com/aliftype/amiri",
        license = "OFL-1.1",
        licenseFile = "OFL-1.1.txt",
        copyright = "Copyright © The Amiri Quran Project Authors"
    ),
    OpenSourceResource(
        title = "Compact Dictionaries (بيانات JSON)",
        category = "محتوى ومكتبات مدمجة",
        version = "—",
        description = "قواميس إنجليزي-عربي مدمجة تعمل بدون إنترنت.",
        url = "https://github.com/tdulcet/compact-dictionaries",
        license = "MIT",
        licenseFile = "MIT.txt",
        copyright = "Copyright © tdulcet and dictionary contributors"
    ),
    OpenSourceResource(
        title = "نص القرآن الكريم",
        category = "إسلاميات وحساب المواقيت",
        version = "1.1 (فبراير 2021)",
        description = "نص المصحف العثماني كما هو من مشروع تنزيل (نسخة 1.1، فبراير 2021)، ملف uthmani الرسمي بدون أي تعديل. sha256 لملف النص: a0d9cd3755df1570c14a3a2c226b401ede4e4d12df44655f5873c0e1924bdd38. منشور تحت رخصة Creative Commons Attribution 3.0: يسمح بالنسخ والتوزيع الحرفي والاستخدام في أي تطبيق (تجاريًا أو غير تجاري) بشرط ذكر المصدر والرابط وإدراج إشعار حقوق النشر، ومنع تغيير النص. النص في التطبيق لم يُغيَّر.",
        url = "https://tanzil.net/docs/text_license",
        license = "CC BY 3.0 (Tanzil Quran Text) — النص العثماني القياسي",
        licenseFile = "",
        copyright = "Tanzil Quran Text — Copyright (C) 2007-2021 Tanzil Project — License: Creative Commons Attribution 3.0 — https://tanzil.net · " +
            "مرجع بصري منفصل: نسخة مجمع الملك فهد الرقمية (٦٠٤ صفحة، رواية حفص) — SHA-256: C2FA8D93A7C4F689B58EB32756E1AE56CD1B7CE4826F63E09723BE8B092224FB — النص في التطبيق ليس مستخرجًا منها"
    ),
    OpenSourceResource(
        title = "تلاوات القرآن (AlQuran Cloud و EveryAyah)",
        category = "إسلاميات وحساب المواقيت",
        version = "—",
        description = "التلاوات بتتبث مباشرة من everyayah.com و cdn.islamic.network (تلاوات مشاري العفاسي ومحمد صديق المنشاوي). مفيش هنا أي ادعاء بترخيص بيغطي التسجيلات نفسها: كل تسجيل ملك قارئه، والتطبيق بيعرض اسم القارئ وبيبث من مصدره العام. لو قارئ طلب إزالة تلاوته بتتشال من التطبيق.",
        url = "https://everyayah.com/",
        license = "بث من المصدر الأصلي — بدون ترخيص على التسجيلات",
        licenseFile = "",
        copyright = "التلاوات: مشاري راشد العفاسي، محمد صديق المنشاوي"
    ),
    OpenSourceResource(
        title = "تسجيل الأذان",
        category = "إسلاميات وحساب المواقيت",
        version = "—",
        description = "تسجيل أذان المغرب بصوت الشيخ Hudrawi، منشور بترخيص Creative Commons Attribution 3.0 — يسمح بالاستخدام التجاري مع ذكر المصدر. (هذا هو المصدر المعتمد في نسخة المتجر بدل الملفات القديمة غير المرخّصة.)",
        url = "https://archive.org/details/17thAug2010MaghribAzan",
        license = "CC BY 3.0",
        licenseFile = "",
        copyright = "Recording by Sheikh Hadrawi — CC BY 3.0 via Internet Archive"
    ),
    OpenSourceResource(
        title = "الصلاة على النبي (تسجيلات صوتية)",
        category = "إسلاميات وحساب المواقيت",
        version = "—",
        description = "التسجيلات الأربعة الحالية مأخوذة من نسخ مرفوعة على archive.org وأحدها مُعاد تحريره من mp3cut.net، وكلها بدون ترخيص. تُستبعد من نسخة المتجر، والميزة تفضل في نسخة التوزيع المباشر أو لو صوّرها المستخدم بنفسه.",
        url = "https://archive.org/",
        license = "غير مرخّصة — تُزال من نسخة المتجر",
        licenseFile = "",
        copyright = "—"
    ),
    OpenSourceResource(
        title = "محتوى المناهج الدراسية",
        category = "محتوى ومكتبات مدمجة",
        version = "—",
        description = "وحدات المنهج (assets/curriculum) مستخرجة من كتب الوزارة المصرية. الكتب محمية بحقوق نشر، فالقرار: تُستبعد من نسخة المتجر نهائيًا وتفضل في نسخة التوزيع المباشر بس.",
        url = "https://moe.gov.eg/",
        license = "محتوى كتب وزارة التربية والتعليم — مستبعد من نسخة المتجر",
        licenseFile = "",
        copyright = "وزارة التربية والتعليم المصرية"
    ),
    OpenSourceResource(
        title = "نصوص أذكار الصباح والمساء والأدعية والأذكار المأثورة",
        category = "إسلاميات وحساب المواقيت",
        version = "—",
        description = "نصوص الأذكار والأدعية المذكورة في التطبيق نصوص شرعية مأثورة من القرآن والسنة، وملكيتها العامة لا تتطلب ترخيصًا. المطلوب فقط دقة النقل، وقد راجعنا النصوص وحدّدنا المواضع الناقصة.",
        url = "https://sunnah.com/",
        license = "نصوص مأثورة (ملك عام) — لا تخضع لترخيص",
        licenseFile = "",
        copyright = "نصوص مأثورة — لا حقوق نشر"
    ),
    OpenSourceResource(
        title = "أسماء الله الحسنى (٩٩ اسمًا) وشرحها",
        category = "إسلاميات وحساب المواقيت",
        version = "—",
        description = "قائمة الأسماء التسعة والتسعين مع شرح مختصر وآية لكل اسم. القائمة والنصوص الشرعية ملك عام، والآيات من نص القرآن المذكور أعلاه.",
        url = "https://quran.com/",
        license = "محتوى ديني عام (ملك عام)",
        licenseFile = "",
        copyright = "محتوى ديني عام — لا حقوق نشر"
    ),
    OpenSourceResource(
        title = "مواقيت الصلاة والقبلة (AlAdhan API)",
        category = "إسلاميات وحساب المواقيت",
        version = "—",
        description = "المواقيت بتتحسب محليًا بمكتبة Adhan، وأحيانًا بتُطلب من واجهة api.aladhan.com (ضمن Islamic Network). الشروط: الخدمة مجانية بدون مفتاح، مع الإسناد واحترام حدود الطلبات. الإسناد مذكور هنا وفي شاشة التراخيص.",
        url = "https://aladhan.com/prayer-times-api",
        license = "شروط Islamic Network — استخدام مجاني مع الإسناد",
        licenseFile = "",
        copyright = "Islamic Network — https://aladhan.com"
    ),
    OpenSourceResource(
        title = "أصوات نطق الإنجليزية (٩٤٢ ملفًا)",
        category = "محتوى ومكتبات مدمجة",
        version = "—",
        description = "ملفات النطق في assets/english مولّدة بسكربت tools/gen_english_audio.py عبر نقطة translate.google.com/translate_tts، وده استخدام غير رسمي لخدمة جوجل خارج شروطها. مطلوب استبدالها قبل النشر: صوت الجهاز (Android TTS)، أو أصوات من ويكيميديا (CC BY-SA)، أو مزوّد TTS بترخيص.",
        url = "https://github.com/",
        license = "مولّدة عبر Google Translate TTS — غير مسموح",
        licenseFile = "",
        copyright = "Google Translate TTS — غير مرخّص للتضمين"
    ),
    OpenSourceResource(
        title = "شعار متعلم والأيقونة (app_icon_logo، ic_launcher_art، splash_*)",
        category = "الصور والرسومات والأصوات",
        version = "—",
        description = "شعار التطبيق وصور السبلاش والوورد-مارك، منتجة للمشروع ولا تحمل حقوق طرف ثالث.",
        url = "",
        license = "إنتاج داخلي / مولَّد",
        licenseFile = "",
        copyright = "عبد الرحمن صفوت"
    ),
    OpenSourceResource(
        title = "الشخصيات الكرتونية (img_char_front_* و img_char_back_* — ١٢ صورة)",
        category = "الصور والرسومات والأصوات",
        version = "—",
        description = "شخصيات القعدة بوضعياتها الأمامية والخلفية، مولّدة للمشروع.",
        url = "",
        license = "إنتاج داخلي / مولَّد",
        licenseFile = "",
        copyright = "عبد الرحمن صفوت"
    ),
    OpenSourceResource(
        title = "كروت الواجهة وشاشات الترحيب (img_card_* و img_onboard_* و notebook_mascot و daily_letter_heart)",
        category = "الصور والرسومات والأصوات",
        version = "—",
        description = "صور الكروت والشاشات التعريفية، مولّدة للمشروع.",
        url = "",
        license = "إنتاج داخلي / مولَّد",
        licenseFile = "",
        copyright = "عبد الرحمن صفوت"
    ),
    OpenSourceResource(
        title = "خلفيات الألعاب (img_stage01..20، img_extra_*، games_art/*، img_obs_*_3d، img_coin_gold_3d)",
        category = "الصور والرسومات والأصوات",
        version = "—",
        description = "٣٥ صورة لمراحل الألعاب والبيئات، مولّدة للمشروع.",
        url = "",
        license = "إنتاج داخلي / مولَّد",
        licenseFile = "",
        copyright = "عبد الرحمن صفوت"
    ),
    OpenSourceResource(
        title = "قطع الشطرنج (assets/chess — ١٢ صورة)",
        category = "الصور والرسومات والأصوات",
        version = "Cburnett (2005)",
        description = "١٢ قطعة شطرنج (٦ أبيض و٦ أسود) من مجموعة Cburnett على ويكيميديا كومنز، محوّلة من SVG إلى PNG بمقاس ٥١٢×٥١٢ بدون تغيير في الرسم. الإسناد مطلوب، وأي عمل مشتق يتوزّع بنفس الرخصة.",
        url = "https://commons.wikimedia.org/wiki/Category:SVG_chess_pieces",
        license = "CC BY-SA 3.0",
        licenseFile = "",
        copyright = "Cburnett (2005)، مساهمو ويكيميديا كومنز"
    ),
    OpenSourceResource(
        title = "خلفيات المساجد (bg_mosque_* و img_mosque_*)",
        category = "محتوى ومكتبات مدمجة",
        version = "—",
        description = "عشر صور مساجد مرسومة برمجيًا (PIL) بنفس أبعاد الملفات القديمة، بدل صور مصدرها غير موثّق. مفيش أي صورة من الويب في المجموعة.",
        url = "",
        license = "إنتاج داخلي / مولَّد",
        licenseFile = "",
        copyright = "عبد الرحمن صفوت"
    ),
    OpenSourceResource(
        title = "Firebase (Auth، Firestore، Cloud Messaging، AI Logic، App Check)",
        category = "خدمات وبنية تحتية",
        version = "—",
        description = "بنية التطبيق السحابية: تسجيل الدخول، قاعدة البيانات، الإشعارات، والذكاء الاصطناعي. الخدمة من جوجل والبيانات على خوادمها.",
        url = "https://firebase.google.com/terms",
        license = "Firebase / Google APIs Terms of Service",
        licenseFile = "",
        copyright = "Google LLC"
    ),
    OpenSourceResource(
        title = "Google Gemini (عبر Firebase AI Logic)",
        category = "خدمات وبنية تحتية",
        version = "—",
        description = "مزوّد الذكاء الاصطناعي وراء «فهيم» وتفريغ المحاضرات. نص سؤال المستخدم بيتحول للموديل لتوليد الرد، والاستخدام يخضع لشروط Gemini API الإضافية.",
        url = "https://ai.google.dev/gemini-api/terms",
        license = "Google APIs Terms of Service + شروط Gemini API",
        licenseFile = "",
        copyright = "Google LLC"
    ),
    OpenSourceResource(
        title = "Google Play services و ML Kit",
        category = "خدمات وبنية تحتية",
        version = "—",
        description = "خدمات جوجل على الجهاز: قراءة النصوص من الصور (ML Kit) ومكوّنات المنصة.",
        url = "https://developers.google.com/android/guides/overview",
        license = "Google APIs Terms of Service",
        licenseFile = "",
        copyright = "Google LLC"
    ),
    OpenSourceResource(
        title = "AlQuran Cloud / Islamic Network (تلاوات وواجهات)",
        category = "خدمات وبنية تحتية",
        version = "—",
        description = "بث التلاوات وواجهات القرآن. الشروط: مجاني بدون مفتاح، مع ذكر المصدر وأسماء القراء، وبث للاستخدام الشخصي والتعليمي.",
        url = "https://alquran.cloud/terms-and-conditions",
        license = "شروط Islamic Network — استخدام مجاني مع الإسناد",
        licenseFile = "",
        copyright = "Islamic Network"
    ),
    OpenSourceResource(
        title = "AlAdhan (مواقيت الصلاة)",
        category = "خدمات وبنية تحتية",
        version = "—",
        description = "واجهة حساب مواقيت الصلاة من إحداثيات الموقع.",
        url = "https://aladhan.com/prayer-times-api",
        license = "شروط Islamic Network — استخدام مجاني مع الإسناد",
        licenseFile = "",
        copyright = "Islamic Network"
    ),
    OpenSourceResource(
        title = "Tailscale (شبكة الوصول لخادم المالك)",
        category = "خدمات وبنية تحتية",
        version = "—",
        description = "يُستخدم للوصول لخادم التطبيق الخاص بالمالك في نسخة التوزيع المباشر. نسخة المتجر لا تعتمد عليه: التخزين بيعمل على Firebase ومتغيرات البناء بتقفل مسار السيرفر.",
        url = "https://tailscale.com/",
        license = "BSD-3-Clause (العميل) + شروط خدمة Tailscale",
        licenseFile = "BSD-3-Clause.txt",
        copyright = "Tailscale Inc."
    ),
    OpenSourceResource(
        title = "الصور والرسومات والأصوات المدمجة",
        category = "محتوى ومكتبات مدمجة",
        version = "—",
        description = "صور الشخصيات (qaada_*)، خلفيات المساجد، صور الكروت، وأصوات الأزكار — كلها منتجة للمشروع أو مولّدة، ماعدا التسجيلات الصوتية المذكورة أعلاه.",
        url = "",
        license = "إنتاج داخلي / مولَّد بالذكاء الاصطناعي",
        licenseFile = "",
        copyright = "عبد الرحمن صفوت"
    ),
)

private fun readLicenseText(context: Context, fileName: String): String {
    if (fileName.isBlank()) return "نص الترخيص الكامل غير مرفق مع هذا المكوّن."
    return runCatching {
        context.assets.open("licenses/" + fileName).bufferedReader().use { it.readText() }
    }.getOrElse { "تعذّر قراءة نص الترخيص من الحزمة." }
}

@Composable
fun OpenSourceScreen(onBack: () -> Unit = {}) {
    val context = LocalContext.current
    var shown by remember { mutableStateOf<OpenSourceResource?>(null) }
    val grouped = OPEN_SOURCE_RESOURCES.groupBy { it.category }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "رجوع",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                Text(
                    text = "التراخيص مفتوحة المصدر",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "متعلم مبني على مكتبات ومحتوى من مشروعات مفتوحة المصدر، ونص المصحف من مشروع تنزيل بترخيص CC BY 3.0. اضغط على أي مكوّن لقراءة ترخيصه كاملًا، وكل المصادر والخدمات مذكورة تحت.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)
        ) {
            grouped.forEach { (category, items) ->
                item(key = "header_" + category) {
                    Text(
                        text = category,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 14.dp, bottom = 8.dp)
                    )
                }
                items(items, key = { it.title + it.version }) { res ->
                    OpenSourceCard(res) { shown = res }
                }
            }
        }
    }

    val current = shown
    if (current != null) {
        val licenseBody = remember(current.title) { readLicenseText(context, current.licenseFile) }
        AlertDialog(
            onDismissRequest = { shown = null },
            confirmButton = {
                TextButton(onClick = { shown = null }) { Text("تمام") }
            },
            title = {
                Column {
                    Text(current.title, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(current.license, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                }
            },
            text = {
                Text(
                    text = licenseBody,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                )
            }
        )
    }
}

@Composable
private fun OpenSourceCard(res: OpenSourceResource, onClick: () -> Unit) {
    val context = LocalContext.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = res.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Verified,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = res.license,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
            if (res.version.isNotBlank() && res.version != "—") {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "الإصدار " + res.version,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.outline
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = res.description,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (res.copyright.isNotBlank() && res.copyright != "—") {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = res.copyright,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.outline
                )
            }
            if (res.url.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(res.url)))
                            }
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = res.url,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Start
                    )
                    Icon(
                        Icons.Default.OpenInNew,
                        contentDescription = "فتح الرابط",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}
