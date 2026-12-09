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
 * رمز App Check الثابت لنسخ التطوير (debug):
 * كانت النسخة تستخدم رمزاً عشوائياً لكل تثبيت، والرمز غير المسجَّل في Firebase Console
 * يرفضه App Check بالخطأ 403 فتمنع كل نداءات فهيم (Firebase AI Logic).
 * هذا الرمز مسجَّل في قائمة رموز التطوير المسموح بها، فيعمل فهيم في نسخ الـ APK التجريبية.
 */
private const val FIXED_DEBUG_TOKEN = "3f2a9c1e-8b7d-4c6f-9a2e-1d5b8c4f7a90"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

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
        val siteKeyResId = context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", context.packageName)
        val siteKey = if (siteKeyResId != 0) context.getString(siteKeyResId).trim() else ""

        // المشروع مسجَّل في App Check بمزوّد «Fraud Defense» (reCAPTCHA Enterprise) فقط.
        // نسخة الـ APK التجريبية كانت تُثبّت مزوّد التطوير (DebugAppCheckProviderFactory) برمز غير مسجَّل،
        // فيرفض App Check كل الطلبات بالخطأ 403 ويمنع فهيم. لذلك نستخدم المزوّد الحقيقي المسجَّل في كل النسخ،
        // ونبقي مزوّد التطوير كخطة احتياطية فقط عند غياب مفتاح الموقع.
        if (siteKey.isNotBlank()) {
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                RecaptchaAppCheckProviderFactory.getInstance()
            )
            Log.d(
                TAG,
                "Fraud Defense (reCAPTCHA Enterprise) App Check provider installed for project=${app.options.projectId}, appId=${app.options.applicationId}"
            )
        } else if (BuildConfig.DEBUG) {
            val intentToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)?.trim()
            val debugToken = if (!intentToken.isNullOrEmpty()) intentToken else FIXED_DEBUG_TOKEN
            val persistenceKey = app.persistenceKey
            val prefs = context.applicationContext.getSharedPreferences(
                "$DEBUG_STORE_PREFIX$persistenceKey",
                Context.MODE_PRIVATE
            )
            // Synchronous commit() is required before installing DebugAppCheckProviderFactory.
            prefs.edit()
                .putString(DEBUG_SECRET_KEY, debugToken)
                .commit()
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            Log.w(
                TAG,
                "No recaptcha_site_key found; debug App Check provider installed with token $debugToken"
            )
        } else {
            Log.e(TAG, "recaptcha_site_key string resource is missing or blank; App Check provider not installed.")
        }
    } catch (t: Throwable) {
        Log.e(TAG, "Failed to initialize Firebase App Check", t)
    }
}
