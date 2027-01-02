import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.roborazzi)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.rafiqaltalib.app.tlzqbp"
    minSdk = 26
    targetSdk = 36
    // مصدر الرقم الوحيد هو الـCI: بيحسبه ويبعته في MUTAALIM_VERSION_CODE.
    // الاحتياطي ده **حزام أمان مش المصدر**: حد أدنى ثابت بدل رقم الرن.
    // رقم الرن مالوش أي علاقة بالـversionCode وكان بيدي ٩٦٠ وهو أقل من آخر
    // نسخة اتسلّمت — Google Play بيرفض أي رقم أقل من آخر نسخة على المسار.
    // ⚠️ لازم يتحدّث لما عدّاد النسخ يعدّي ١٠٥٠.
    // ١ يناير: الأرضية كانت ١٠٠٢ وآخر نسخة اتسلّمت للطالب ١٠٠٤ — يعني لو الـCI
    // مبعتش الرقم، الـAPK بيطلع برقم أقل من اللي على الجهاز وأندرويد بيرفض تثبيته
    // فوقه. الأرضية بقت ١٠٠٥ عشان تفضل فوق آخر تسليم.
    versionCode = System.getenv("MUTAALIM_VERSION_CODE")?.toIntOrNull()
      ?: run {
        println("WARNING: MUTAALIM_VERSION_CODE not set, using floor 1005")
        1005
      }
    // الاسم الظاهر للطالب في «عن التطبيق». الـCI بيبعت 3.10.5، والاحتياطي كان "2.1"
    // — رقم قديم من أول نسخة، فبناء محلي أو بناء لقطات كان بيوري الطالب 2.1.
    // الاحتياطي بقى نفس آخر نسخة متسلّمة، وبيتحدّث مع الـCI.
    versionName = System.getenv("MUTAALIM_VERSION_NAME") ?: run {
        println("WARNING: MUTAALIM_VERSION_NAME not set, using fallback 3.10.5")
        "3.10.5"
    }

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    // وضع اللقطات: بيفتح المسارات التشخيصية (قعدة محلية + مشغل) في بناء اللقطات
    // بس. الفلاج بيتحسب من `-Pscreenshots=true`، والـjob الوحيد اللي بيبعته هو job
    // اللقطات — بناء الـbundle والـAPK اللي بيروح للمستخدم والـqa مابيبعتوش أي فلاج،
    // فالشرط في نسخة المتجر مستحيل يتحقق.
    val screenshotsMode = (project.findProperty("screenshots") as String?)?.toBoolean() ?: false
    buildConfigField("boolean", "SCREENSHOT_MODE", screenshotsMode.toString())

    val serverStorageEnabled = (project.findProperty("serverStorageEnabled") as String?)?.toBoolean()
      ?: System.getenv("MUTAALIM_SERVER_STORAGE_ENABLED")?.toBoolean()
      ?: true
    val serverBaseUrl = ((project.findProperty("serverBaseUrl") as String?)
      ?: System.getenv("MUTAALIM_SERVER_BASE_URL")
      ?: "https://2009.tail8bfb3b.ts.net").replace("\\", "\\\\").replace("\"", "\\\"")
    val serverToken = ((project.findProperty("serverToken") as String?)
      ?: System.getenv("MUTAALIM_SERVER_TOKEN")
      ?: "").replace("\\", "\\\\").replace("\"", "\\\"")
    buildConfigField("boolean", "SERVER_STORAGE_ENABLED", serverStorageEnabled.toString())
    buildConfigField("String", "SERVER_BASE_URL", "\"$serverBaseUrl\"")
    buildConfigField("String", "SERVER_TOKEN", "\"$serverToken\"")

    // مصدر بيانات الدفعات: firestore (الحالي) أو server (سيرفر اللابتوب).
    // الافتراضي firestore، فأي بناء من غير المتغير ده بيفضل زي ما هو بالحرف.
    val batchBackend = ((project.findProperty("batchBackend") as String?)
      ?: System.getenv("MUTAALIM_BATCH_BACKEND")
      ?: "firestore").replace("\\", "\\\\").replace("\"", "\\\"")
    buildConfigField("String", "BATCH_BACKEND", "\"$batchBackend\"")
    // نسخة المتجر (Google Play): بتختلف في الأذونات والإعلانات والمناهج.
    buildConfigField("boolean", "STORE_BUILD", "false")

    ndk {
      // إثبات الجسر فقط: محاكي الـCI على x86_64، ومكتبة زاجِل بتتبني للاتنين.
      abiFilters += listOf("arm64-v8a", "x86_64")
    }
  }

  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = rootProject.file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = System.getenv("KEY_ALIAS") ?: "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    // مفتاح الديبج: لو `debug.keystore` مش موجود في الريبو (اتشال عن قصد في
    // كوميت «امسح debug.keystore من الريبو»)، ماينفعش نفضل مربوطين بمسار مش
    // موجود — Gradle بيرمي "Keystore file not found" وبيفشل كل بناء ديبج
    // (assembleDebug / assembleDebugAndroidTest) في ٥ workflows. بنسجّل
    // الإعداد بس لو الملف موجود، والـdebug buildType بيقع على مفتاح AGP
    // الافتراضي (~/.android/debug.keystore) لو مش موجود.
    if (file("${rootDir}/debug.keystore").exists()) {
      create("debugConfig") {
        storeFile = file("${rootDir}/debug.keystore")
        storePassword = "android"
        keyAlias = "androiddebugkey"
        keyPassword = "android"
      }
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      // مفيش تصغير ولا حذف في نسخة المستخدم: الاستقرار أهم من الحجم (طلب المستخدم 21 ديسمبر).
      // كان R8 بيشيل حاجات الكود بيعتمد عليها بالـreflection (كراش مركز الألعاب).
      isMinifyEnabled = false
      isShrinkResources = false
      signingConfig = signingConfigs.getByName("release")
    }
    // نسخة المتجر: نفس نسخة الإصدار، بس بمكوّنات وأذونات مسموحة على Google Play.
    // STORE_BUILD=true دايمًا، إلا لو الفلاج `-PstoreBuild=false` اتبعت صريح —
    // وده مابيعملهوش غير job اللقطات، عشان المسارات التشخيصية تشتغل في نفس نوع
    // البناء. بناء المتجر الحقيقي (bundle + APK + qa) مابيبعتش الفلاج ده خالص.
    val storeBuildFlag = (project.findProperty("storeBuild") as String?)?.toBoolean() ?: true
    create("store") {
      initWith(getByName("release"))
      buildConfigField("boolean", "STORE_BUILD", storeBuildFlag.toString())
      matchingFallbacks += listOf("release")
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      isMinifyEnabled = false
      isShrinkResources = false
      proguardFiles(
        getDefaultProguardFile("proguard-android-optimize.txt"),
        "proguard-rules.pro",
        "proguard-debug.pro"
      )
      // مفتاح الريبو لو موجود، وإلا مفتاح AGP الافتراضي (بيتولّد تلقائيًا).
      signingConfig = if (file("${rootDir}/debug.keystore").exists()) {
        signingConfigs.getByName("debugConfig")
      } else {
        // مفتاح AGP الافتراضي لو مسجّل، وإلا null ⇒ AGP بيستخدم
        // ~/.android/debug.keystore اللي بيتولّد تلقائيًا.
        runCatching { signingConfigs.getByName("debug") }.getOrNull()
      }
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
  androidResources {
    localeFilters += listOf("ar", "en")
    // محرك الاستخلاص بيتقرأ ويتنفذ من الـAPK، فمش عايزينه مضغوط.
    noCompress += listOf("yt-dlp")
  }
  packaging {
    jniLibs {
      useLegacyPackaging = true
      keepDebugSymbols += setOf(
        "**/*.zip.so",
        "**/libpython*.so",
        "**/libffprobe*.so"
      )
      // الاستثناء ده بيوفّر حجم في النسخة اللي بتوصل للمستخدم، بس ثمنه إن
      // محاكي الـCI (x86_64) بيبقى من غير libffmpeg.so/libffprobe.so، فأي دمج
      // عليه بيفشل برسالة FFmpeg مش لأن الكود غلط. الاختبارات بتبني بـ
      // -PwithX86_64 عشان المكتبات تبقى موجودة على نفس معمارية المحاكي.
      excludes += setOf(
        "**/armeabi-v7a/**",
        "**/x86/**",
        "**/mips/**",
        "**/mips64/**"
      )
      if (!project.hasProperty("withX86_64")) {
        excludes += "**/x86_64/**"
      }
    }
    resources {
      excludes += setOf(
        "/META-INF/{AL2.0,LGPL2.1}",
        "META-INF/DEPENDENCIES",
        "META-INF/LICENSE",
        "META-INF/LICENSE.txt",
        "META-INF/LICENSE*",
        "META-INF/NOTICE",
        "META-INF/NOTICE.txt",
        "META-INF/NOTICE*",
        "META-INF/*.kotlin_module",
        "**/*.kotlin_module",
        "META-INF/INDEX.LIST",
        "META-INF/io.netty.versions.properties",
        "**/*.proto",
        "org/bouncycastle/pqc/**/*.properties",
        "org/bouncycastle/x509/*_de.properties",
        "DebugProbesKt.bin",
        "META-INF/com.android.tools/**",
        ".git/**",
        "**/.git/**"
      )
    }
  }
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // تشفير بيانات الأدمن على الجهاز (EncryptedSharedPreferences) — توكن الأدمن
  // مايتخزنش في SharedPreferences عادية عشان نسخة احتياطية للجهاز ماتاخدش وصول أدمن.
  implementation("androidx.security:security-crypto:1.0.0")
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.1")
  // implementation("com.google.mlkit:text-recognition:16.0.1")
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation("androidx.biometric:biometric:1.1.0")
  implementation("androidx.work:work-runtime-ktx:2.9.1")
  implementation("com.tom-roush:pdfbox-android:2.0.27.0")
  implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")
  implementation(libs.converter.moshi)
  implementation("com.batoulapps.adhan:adhan:1.2.1")
  implementation(libs.firebase.ai)
  // Uncomment to use Firestore:
  implementation(libs.firebase.firestore)
  implementation("com.google.firebase:firebase-messaging")

  // Uncomment ALL FOUR of the following dependencies together to use Firebase Auth and Google
  // Sign-In via Credential Manager:
  implementation(libs.firebase.auth)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  implementation(libs.firebase.appcheck.recaptcha)
  implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  implementation(libs.retrofit)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.ui)
  implementation(libs.zxing.core)
  implementation("io.github.webrtc-sdk:android:125.6422.07")
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  testImplementation(libs.roborazzi)
  testImplementation(libs.roborazzi.compose)
  testImplementation(libs.roborazzi.junit.rule)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  // debugImplementation(libs.androidx.compose.ui.test.manifest)
  // debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  "ksp"(libs.moshi.kotlin.codegen)
}

// محتوى المناهج مستخرج من كتب الوزارة (حقوق نشر) وتسجيلات «الصلاة على النبي»
// بدون ترخيص — الاتنين بيتشالوا من مخرجات نسخة المتجر بس. نسخة التوزيع المباشر
// (`release`) مابتتلمسش خالص.
tasks.matching { it.name == "mergeStoreAssets" }.configureEach {
  doLast {
    outputs.files.files.forEach { dir ->
      File(dir, "curriculum").takeIf { it.exists() }?.deleteRecursively()
      // ٩٤٢ ملف نطق إنجليزي مولّدين بـGoogle translate_tts (استخدام غير رسمي للخدمة).
      // نسخة المتجر بتنطق بصوت الجهاز بدلهم (EnglishBundledVoice.play بيرجع false).
      File(dir, "english").takeIf { it.exists() }?.deleteRecursively()
    }
  }
}
tasks.matching { it.name == "mergeStoreResources" }.configureEach {
  doLast {
    outputs.files.files.forEach { dir ->
      val raw = File(dir, "raw")
      raw.listFiles()?.forEach { f ->
        val n = f.name.lowercase()
        // تسجيلات بدون ترخيص أو بمصدر مجهول (جرد المحتوى، البند ١٤-ب).
        val unlicensed = n.contains("salli") || n.contains("salawat") ||
          n.contains("athkar_sabah") || n.contains("azkar_sabah") || n.contains("azkar_massa") ||
          n.startsWith("juz_")
        if (unlicensed) f.delete()
      }
    }
  }
}
