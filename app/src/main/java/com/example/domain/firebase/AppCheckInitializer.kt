package com.example.domain.firebase

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"

/**
 * لا يوجد رمز App Check مكتوب داخل الكود بعد الآن.
 * أي رمز مكتوب في المصدر أو داخل الـ APK يعتبر مكشوفاً: أي حد يقدر يستخرجه ويستخدمه.
 * لذلك نسخ التطوير تاخد الرمز من الـ intent عند التشغيل:
 *   adb shell am start -n <package>/<activity> --es FIREBASE_APPCHECK_DEBUG_TOKEN <token>
 * ولو مفيش رمز، الـ SDK بيولّد رمزاً خاصاً بكل جهاز ويطبعه في اللوج لتسجيله في Firebase Console.
 */

/**
 * Configures Firebase App Check before any Compose UI, ViewModel, or Firebase AI call runs.
 * Must be called from MainActivity.onCreate() with the launch intent.
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        if (FirebaseApp.getApps(context).isEmpty()) {
            Log.w(TAG, "FirebaseApp is not configured yet; skipping AppCheck setup safely.")
            return
        }

        val app = FirebaseApp.getInstance()
        // قراءة مباشرة للمورد (مش بالاسم في وقت التشغيل): القراءة بالاسم بتخلي تصغير الموارد
        // في نسخة الـ release يشيل recaptcha_site_key، فيبقى المفتاح فاضي ومايتثبتش مزوّد App Check.
        val siteKey = try {
            context.getString(com.example.R.string.recaptcha_site_key).trim()
        } catch (t: Throwable) {
            Log.e(TAG, "recaptcha_site_key string resource is unavailable", t)
            ""
        }

        // نسخ الـ APK التي يثبّتها المستخدم تُبنى بـ assembleDebug وتُوقَّع بمفتاح debug،
        // فلا تستطيع اجتياز Play Integrity ولا ينجح معها مزوّد Fraud Defense (reCAPTCHA) في كثير من الأجهزة.
        // لذلك نستخدم في نسخ التطوير رمز App Check تجريبي ثابت مسجَّل في Firebase Console،
        // وهو المسار الذي وثّقته Google للنسخ التجريبية. النسخ النهائية (release) تبقى على المزوّد الحقيقي.
        if (BuildConfig.DEBUG) {
            val intentToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)?.trim()
            if (!intentToken.isNullOrEmpty()) {
                val persistenceKey = app.persistenceKey
                val prefs = context.applicationContext.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                // Synchronous commit() is required before installing DebugAppCheckProviderFactory.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, intentToken)
                    .commit()
            }
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            Log.d(
                TAG,
                "Debug App Check provider installed for project=${app.options.projectId}, appId=${app.options.applicationId}; token supplied at launch=${!intentToken.isNullOrEmpty()}"
            )
        } else if (siteKey.isNotBlank()) {
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                RecaptchaAppCheckProviderFactory.getInstance()
            )
            Log.d(
                TAG,
                "Fraud Defense (reCAPTCHA Enterprise) App Check provider installed for project=${app.options.projectId}, appId=${app.options.applicationId}"
            )
        } else {
            Log.e(TAG, "recaptcha_site_key string resource is missing or blank; App Check provider not installed.")
        }

        logAppCheckToken()
    } catch (t: Throwable) {
        Log.e(TAG, "Failed to initialize Firebase App Check", t)
    }
}

/**
 * Fetches an App Check token once and logs the outcome.
 * A successful fetch means App Check exchanged the token with the backend and accepted it,
 * which is the exact check that fails when the assistant returns HTTP 403.
 */
private fun logAppCheckToken() {
    try {
        FirebaseAppCheck.getInstance().getAppCheckToken(false)
            .addOnSuccessListener { result ->
                val token = result.token
                Log.i(TAG, "App Check token acquired successfully (length=${token.length}, prefix=${token.take(12)}...)")
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "App Check token acquisition FAILED: ${e.javaClass.simpleName}: ${e.message}", e)
            }
    } catch (t: Throwable) {
        Log.e(TAG, "App Check token request could not be started", t)
    }
}
